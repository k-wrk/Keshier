package com.keshier.ingest

import com.keshier.common.IdempotencyRepository
import com.keshier.common.KeshierProperties
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Exposes business-level Micrometer/Prometheus gauges for the webhook queue.
 */
@Component
class WebhookMetrics(
    private val webhookEventRepository: WebhookEventRepository,
    meterRegistry: MeterRegistry,
) {
    init {
        Gauge.builder("keshier.webhooks.pending") {
            runCatching { webhookEventRepository.countByStatus("received").toDouble() }.getOrDefault(0.0)
        }
            .description("Number of webhook_event rows waiting to be processed")
            .register(meterRegistry)

        Gauge.builder("keshier.webhooks.failed") {
            runCatching { webhookEventRepository.countByStatus("failed").toDouble() }.getOrDefault(0.0)
        }
            .description("Number of webhook_event rows in failed status")
            .register(meterRegistry)

        Gauge.builder("keshier.webhooks.oldest_pending_age_seconds") {
            runCatching { webhookEventRepository.oldestPendingAgeSeconds() }.getOrDefault(0.0)
        }
            .description("Age in seconds of the oldest pending webhook_event (0 if queue is empty)")
            .register(meterRegistry)
    }
}

data class RetentionReport(
    val purgedWebhookPayloads: Int,
    val purgedIdempotencyKeys: Int,
    val skippedDueToLock: Boolean = false,
)

/**
 * Scheduled LGPD/GDPR retention service that purges raw `webhook_event.payload` JSON
 * after the configured retention window (keeping audit metadata) and removes expired
 * idempotency keys.
 */
@Service
class WebhookRetentionService(
    private val webhookEventRepository: WebhookEventRepository,
    private val idempotencyRepository: IdempotencyRepository,
    private val jdbc: JdbcClient,
    private val properties: KeshierProperties,
    private val meterRegistry: MeterRegistry,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    companion object {
        private const val RETENTION_ADVISORY_LOCK_KEY = 7834912045123457L
    }

    @Scheduled(cron = "\${keshier.retention.cron:0 30 3 * * *}")
    fun scheduledPurge() {
        if (!properties.retention.enabled) return
        purgeExpired()
    }

    fun purgeExpired(now: Instant = Instant.now()): RetentionReport {
        val acquired = jdbc.sql("SELECT pg_try_advisory_lock(:key)")
            .param("key", RETENTION_ADVISORY_LOCK_KEY)
            .query(Boolean::class.java)
            .single()

        if (!acquired) {
            log.info("Retention purge skipped: another instance holds the advisory lock")
            return RetentionReport(0, 0, skippedDueToLock = true)
        }

        try {
            val cutoff = now.minus(properties.retention.webhookPayloadDays.toLong(), ChronoUnit.DAYS)
            val purgedPayloads = webhookEventRepository.purgePayloadsOlderThan(cutoff)
            val purgedKeys = idempotencyRepository.deleteExpired(now)

            if (purgedPayloads > 0) {
                meterRegistry.counter("keshier.retention.purged_payloads").increment(purgedPayloads.toDouble())
            }
            if (purgedKeys > 0) {
                meterRegistry.counter("keshier.retention.purged_idempotency_keys").increment(purgedKeys.toDouble())
            }

            log.info(
                "Retention purge completed: purgedWebhookPayloads={} purgedIdempotencyKeys={} cutoff={}",
                purgedPayloads,
                purgedKeys,
                cutoff,
            )

            return RetentionReport(
                purgedWebhookPayloads = purgedPayloads,
                purgedIdempotencyKeys = purgedKeys,
            )
        } finally {
            jdbc.sql("SELECT pg_advisory_unlock(:key)")
                .param("key", RETENTION_ADVISORY_LOCK_KEY)
                .query(Boolean::class.java)
                .single()
        }
    }
}
