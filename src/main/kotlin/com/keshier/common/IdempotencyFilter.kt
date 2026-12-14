package com.keshier.common

import com.keshier.security.ApiKeyAuthenticationToken
import com.keshier.security.ApiKeyHasher
import jakarta.servlet.FilterChain
import jakarta.servlet.ReadListener
import jakarta.servlet.ServletInputStream
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component
import org.springframework.stereotype.Repository
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.util.ContentCachingResponseWrapper
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

data class IdempotencyRecord(
    val productId: UUID,
    val key: String,
    val method: String,
    val path: String,
    val requestHash: String,
    val responseStatus: Int,
    val responseBody: String,
    val expiresAt: Instant,
)

@Repository
class IdempotencyRepository(private val jdbc: JdbcClient) {

    fun findActive(productId: UUID, key: String, now: Instant = Instant.now()): IdempotencyRecord? =
        jdbc.sql(
            """
            SELECT product_id, key, method, path, request_hash, response_status, response_body, expires_at
            FROM idempotency_key
            WHERE product_id = :productId
              AND key = :key
              AND expires_at > :now
            """.trimIndent()
        )
            .param("productId", productId)
            .param("key", key)
            .param("now", Timestamp.from(now))
            .query { rs, _ ->
                IdempotencyRecord(
                    productId = rs.getObject("product_id", UUID::class.java),
                    key = rs.getString("key"),
                    method = rs.getString("method"),
                    path = rs.getString("path"),
                    requestHash = rs.getString("request_hash"),
                    responseStatus = rs.getInt("response_status"),
                    responseBody = rs.getString("response_body"),
                    expiresAt = rs.getTimestamp("expires_at").toInstant(),
                )
            }
            .optional()
            .orElse(null)

    fun save(record: IdempotencyRecord) {
        jdbc.sql(
            """
            INSERT INTO idempotency_key (
                product_id, key, method, path, request_hash, response_status, response_body, expires_at
            ) VALUES (
                :productId, :key, :method, :path, :requestHash, :responseStatus, :responseBody, :expiresAt
            )
            ON CONFLICT (product_id, key) DO UPDATE
            SET method = EXCLUDED.method,
                path = EXCLUDED.path,
                request_hash = EXCLUDED.request_hash,
                response_status = EXCLUDED.response_status,
                response_body = EXCLUDED.response_body,
                expires_at = EXCLUDED.expires_at
            WHERE idempotency_key.expires_at <= now()
            """.trimIndent()
        )
            .param("productId", record.productId)
            .param("key", record.key)
            .param("method", record.method)
            .param("path", record.path)
            .param("requestHash", record.requestHash)
            .param("responseStatus", record.responseStatus)
            .param("responseBody", record.responseBody)
            .param("expiresAt", Timestamp.from(record.expiresAt))
            .update()
    }

    fun deleteExpired(now: Instant = Instant.now()): Int =
        jdbc.sql("DELETE FROM idempotency_key WHERE expires_at <= :now")
            .param("now", Timestamp.from(now))
            .update()
}

/**
 * Supports optional `Idempotency-Key` header on mutating `/v1` product requests
 * (`POST`, `PATCH`). Replays cached 2xx responses when retried with the same payload,
 * and returns `409 Conflict` if the same key is reused with a different request.
 */
@Component
class IdempotencyFilter(
    private val idempotencyRepository: IdempotencyRepository,
    private val properties: KeshierProperties,
) : OncePerRequestFilter() {

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val idempotencyKey = request.getHeader("Idempotency-Key")?.trim()
        val isMutation = request.method.equals("POST", ignoreCase = true) ||
            request.method.equals("PATCH", ignoreCase = true)
        val path = request.requestURI
        val isProductApi = path.startsWith("/v1/") && !path.startsWith("/v1/admin/")

        if (idempotencyKey.isNullOrEmpty() || !isMutation || !isProductApi) {
            filterChain.doFilter(request, response)
            return
        }

        val auth = SecurityContextHolder.getContext().authentication as? ApiKeyAuthenticationToken
        if (auth == null) {
            filterChain.doFilter(request, response)
            return
        }

        val cachedRequest = CachedBodyHttpServletRequest(request)
        val requestHash = ApiKeyHasher.sha256Hex(
            "${request.method.uppercase()}:$path:${String(cachedRequest.cachedBody, Charsets.UTF_8)}"
        )

        val existing = idempotencyRepository.findActive(auth.client.productId, idempotencyKey)
        if (existing != null) {
            if (existing.requestHash != requestHash) {
                response.status = HttpServletResponse.SC_CONFLICT
                response.contentType = MediaType.APPLICATION_PROBLEM_JSON_VALUE
                response.writer.write(
                    """{"type":"urn:keshier:error:idempotency_key_reused","title":"Conflict","status":409,"detail":"Idempotency-Key was already used with a different request payload or endpoint","code":"idempotency_key_reused"}"""
                )
                return
            }
            response.status = existing.responseStatus
            response.contentType = MediaType.APPLICATION_JSON_VALUE
            response.setHeader("Idempotency-Replayed", "true")
            response.writer.write(existing.responseBody)
            return
        }

        val responseWrapper = ContentCachingResponseWrapper(response)
        filterChain.doFilter(cachedRequest, responseWrapper)

        val status = responseWrapper.status
        val bodyBytes = responseWrapper.contentAsByteArray
        if (status in 200..299) {
            idempotencyRepository.save(
                IdempotencyRecord(
                    productId = auth.client.productId,
                    key = idempotencyKey,
                    method = request.method.uppercase(),
                    path = path,
                    requestHash = requestHash,
                    responseStatus = status,
                    responseBody = String(bodyBytes, Charsets.UTF_8),
                    expiresAt = Instant.now().plus(properties.idempotency.ttlHours, ChronoUnit.HOURS),
                )
            )
        }
        responseWrapper.copyBodyToResponse()
    }
}

private class CachedBodyHttpServletRequest(request: HttpServletRequest) : HttpServletRequestWrapper(request) {
    val cachedBody: ByteArray = request.inputStream.readAllBytes()

    override fun getInputStream(): ServletInputStream {
        val bais = ByteArrayInputStream(cachedBody)
        return object : ServletInputStream() {
            override fun read(): Int = bais.read()
            override fun isFinished(): Boolean = bais.available() == 0
            override fun isReady(): Boolean = true
            override fun setReadListener(readListener: ReadListener?) {}
        }
    }

    override fun getReader(): BufferedReader =
        BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
}
