package com.keshier.security

import com.keshier.admin.auth.AdminAuthService
import com.keshier.common.ForbiddenException
import com.keshier.common.KeshierProperties
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component
import org.springframework.stereotype.Repository
import org.springframework.web.filter.OncePerRequestFilter
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.UUID

data class AuthenticatedClient(
    val clientId: UUID,
    val productId: UUID,
    val productKey: String,
    val name: String,
)

class ApiKeyAuthenticationToken(
    val client: AuthenticatedClient,
) : AbstractAuthenticationToken(listOf(SimpleGrantedAuthority("ROLE_PRODUCT"))) {
    init {
        isAuthenticated = true
    }

    override fun getCredentials(): Any = ""
    override fun getPrincipal(): AuthenticatedClient = client
}

class AdminAuthenticationToken(
    val email: String = "admin",
    val role: String = "SUPERADMIN",
    val authMethod: String = "api_key",
) : AbstractAuthenticationToken(listOf(SimpleGrantedAuthority("ROLE_ADMIN"))) {
    init {
        isAuthenticated = true
    }

    override fun getCredentials(): Any = ""
    override fun getPrincipal(): String = email
}

object ApiKeyHasher {
    fun sha256Hex(rawKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(rawKey.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

@Repository
class ApiClientRepository(private val jdbc: JdbcClient) {

    fun findActiveByKeyHash(keyHash: String): AuthenticatedClient? =
        jdbc.sql(
            """
            SELECT c.id, c.product_id, p.key AS product_key, c.name
            FROM api_client c
            JOIN product p ON p.id = c.product_id
            WHERE c.key_hash = :keyHash
              AND c.active = true
              AND p.active = true
            """.trimIndent()
        )
            .param("keyHash", keyHash)
            .query { rs, _ ->
                AuthenticatedClient(
                    clientId = rs.getObject("id", UUID::class.java),
                    productId = rs.getObject("product_id", UUID::class.java),
                    productKey = rs.getString("product_key"),
                    name = rs.getString("name"),
                )
            }
            .optional()
            .orElse(null)
}

@Component
class ApiKeyAuthFilter(
    private val apiClientRepository: ApiClientRepository,
    private val adminAuthService: AdminAuthService,
    private val props: KeshierProperties,
) : OncePerRequestFilter() {

    private val mutatingMethods = setOf("POST", "PUT", "PATCH", "DELETE")

    private val resolvedAdminKey: String? by lazy {
        val raw = props.adminApiKey?.trim()?.takeIf { it.isNotEmpty() } ?: return@lazy null
        if (raw.startsWith("file:")) {
            Files.readString(Path.of(raw.removePrefix("file:"))).trim().takeIf { it.isNotEmpty() }
        } else {
            raw
        }
    }

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val header = request.getHeader("Authorization")
        if (header != null && header.startsWith("Bearer ", ignoreCase = true)) {
            val rawKey = header.substring(7).trim()
            if (rawKey.isNotEmpty()) {
                val expectedAdmin = resolvedAdminKey
                if (expectedAdmin != null && constantTimeEquals(rawKey, expectedAdmin)) {
                    SecurityContextHolder.getContext().authentication = AdminAuthenticationToken(
                        email = "api-key-admin",
                        role = "SUPERADMIN",
                        authMethod = "api_key",
                    )
                } else {
                    val hash = ApiKeyHasher.sha256Hex(rawKey)
                    val client = apiClientRepository.findActiveByKeyHash(hash)
                    if (client != null) {
                        SecurityContextHolder.getContext().authentication = ApiKeyAuthenticationToken(client)
                    }
                }
            }
        } else if (request.requestURI.startsWith("/v1/admin/")) {
            val sessionCookie = request.cookies
                ?.firstOrNull { it.name == AdminAuthService.SESSION_COOKIE_NAME }
                ?.value
            if (!sessionCookie.isNullOrBlank()) {
                val admin = adminAuthService.authenticateSession(sessionCookie)
                if (admin != null) {
                    val isMutation = request.method.uppercase() in mutatingMethods
                    val isLoginOrLogout = request.requestURI == "/v1/admin/auth/login" ||
                        request.requestURI == "/v1/admin/auth/logout"
                    if (isMutation && !isLoginOrLogout) {
                        val csrfHeader = request.getHeader(AdminAuthService.CSRF_HEADER_NAME)
                        if (csrfHeader != AdminAuthService.CSRF_HEADER_VALUE) {
                            response.status = HttpServletResponse.SC_FORBIDDEN
                            response.contentType = MediaType.APPLICATION_PROBLEM_JSON_VALUE
                            response.writer.write(
                                """{"type":"urn:keshier:error:csrf_header_required","title":"Forbidden","status":403,"detail":"Missing or invalid X-Requested-With header for cookie-authenticated request","code":"csrf_header_required"}"""
                            )
                            return
                        }
                    }
                    SecurityContextHolder.getContext().authentication = AdminAuthenticationToken(
                        email = admin.email,
                        role = admin.role,
                        authMethod = "session",
                    )
                }
            }
        }
        filterChain.doFilter(request, response)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
}

@Component
class ProductAccessGuard {
    fun requireProductAccess(productKey: String): AuthenticatedClient {
        val auth = SecurityContextHolder.getContext().authentication as? ApiKeyAuthenticationToken
            ?: throw ForbiddenException("unauthenticated", "Authentication required")
        if (auth.client.productKey != productKey) {
            throw ForbiddenException(
                "product_access_denied",
                "API client for '${auth.client.productKey}' cannot access product '$productKey'",
            )
        }
        return auth.client
    }
}
