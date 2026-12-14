package com.keshier.ingest

import com.keshier.providers.EventKind
import com.keshier.providers.IncomingEvent
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

data class WebhookEventRow(
    val id: Long,
    val providerAccountId: UUID,
    val eventId: String,
    val eventType: String,
    val kind: EventKind,
    val resourceRef: String?,
    val providerCreatedAt: Instant,
    val status: String,
    val attempts: Int,
)

@Repository
class WebhookEventRepository(private val jdbc: JdbcClient) {

    /**
     * Inserts a webhook event idempotently. Returns `true` if inserted, `false` if duplicate.
     */
    fun insertIfAbsent(providerAccountId: UUID, event: IncomingEvent): Boolean {
        val updated = jdbc.sql(
            """
            INSERT INTO webhook_event (
                provider_account_id, event_id, event_type, kind,
                resource_ref, payload, provider_created_at, status
            ) VALUES (
                :providerAccountId, :eventId, :eventType, :kind,
                :resourceRef, CAST(:payload AS jsonb), :providerCreatedAt, 'received'
            )
            ON CONFLICT (provider_account_id, event_id) DO NOTHING
            """.trimIndent()
        )
            .param("providerAccountId", providerAccountId)
            .param("eventId", event.eventId)
            .param("eventType", event.eventType)
            .param("kind", event.kind.name)
            .param("resourceRef", event.resourceRef)
            .param("payload", event.rawPayloadJson)
            .param("providerCreatedAt", Timestamp.from(event.providerCreatedAt))
            .update()

        return updated > 0
    }

    /**
     * Claims a single eligible event with `FOR UPDATE SKIP LOCKED`. Must be called inside a transaction.
     */
    fun lockNextPending(): WebhookEventRow? =
        jdbc.sql(
            """
            SELECT id, provider_account_id, event_id, event_type, kind,
                   resource_ref, provider_created_at, status, attempts
            FROM webhook_event
            WHERE status = 'received'
              AND next_attempt_at <= now()
            ORDER BY next_attempt_at, id
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """.trimIndent()
        )
            .query { rs, _ -> mapRow(rs) }
            .optional()
            .orElse(null)

    fun markProcessed(id: Long) {
        jdbc.sql(
            """
            UPDATE webhook_event
            SET status = 'processed',
                processed_at = now(),
                last_error = null
            WHERE id = :id
            """.trimIndent()
        )
            .param("id", id)
            .update()
    }

    fun markIgnored(id: Long, reason: String) {
        jdbc.sql(
            """
            UPDATE webhook_event
            SET status = 'ignored',
                processed_at = now(),
                last_error = :reason
            WHERE id = :id
            """.trimIndent()
        )
            .param("id", id)
            .param("reason", reason)
            .update()
    }

    fun scheduleRetry(id: Long, attempts: Int, nextAttemptAt: Instant, lastError: String) {
        jdbc.sql(
            """
            UPDATE webhook_event
            SET attempts = :attempts,
                next_attempt_at = :nextAttemptAt,
                last_error = :lastError
            WHERE id = :id
            """.trimIndent()
        )
            .param("id", id)
            .param("attempts", attempts)
            .param("nextAttemptAt", Timestamp.from(nextAttemptAt))
            .param("lastError", lastError.take(2000))
            .update()
    }

    fun markFailed(id: Long, attempts: Int, lastError: String) {
        jdbc.sql(
            """
            UPDATE webhook_event
            SET status = 'failed',
                attempts = :attempts,
                last_error = :lastError
            WHERE id = :id
            """.trimIndent()
        )
            .param("id", id)
            .param("attempts", attempts)
            .param("lastError", lastError.take(2000))
            .update()
    }

    fun countByStatus(status: String): Long =
        jdbc.sql("SELECT count(*) FROM webhook_event WHERE status = :status")
            .param("status", status)
            .query(Long::class.java)
            .single()

    fun oldestPendingAgeSeconds(): Double =
        jdbc.sql(
            """
            SELECT COALESCE(EXTRACT(EPOCH FROM (now() - min(received_at))), 0)
            FROM webhook_event
            WHERE status = 'received'
            """.trimIndent()
        )
            .query(Double::class.java)
            .single()

    fun purgePayloadsOlderThan(cutoff: Instant): Int =
        jdbc.sql(
            """
            UPDATE webhook_event
            SET payload = NULL
            WHERE status IN ('processed', 'ignored')
              AND payload IS NOT NULL
              AND processed_at < :cutoff
            """.trimIndent()
        )
            .param("cutoff", Timestamp.from(cutoff))
            .update()

    private fun mapRow(rs: ResultSet): WebhookEventRow =
        WebhookEventRow(
            id = rs.getLong("id"),
            providerAccountId = rs.getObject("provider_account_id", UUID::class.java),
            eventId = rs.getString("event_id"),
            eventType = rs.getString("event_type"),
            kind = EventKind.valueOf(rs.getString("kind")),
            resourceRef = rs.getString("resource_ref"),
            providerCreatedAt = rs.getTimestamp("provider_created_at").toInstant(),
            status = rs.getString("status"),
            attempts = rs.getInt("attempts"),
        )
}
