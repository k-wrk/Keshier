package com.keshier.ingest

import com.keshier.catalog.CatalogRepository
import com.keshier.common.KeshierProperties
import com.keshier.providers.EventKind
import com.keshier.providers.ProviderRegistry
import com.keshier.subscriptions.SubscriptionSyncService
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import kotlin.math.min

@Component
class WebhookWorker(
    private val webhookEventRepository: WebhookEventRepository,
    private val catalogRepository: CatalogRepository,
    private val providerRegistry: ProviderRegistry,
    private val subscriptionSyncService: SubscriptionSyncService,
    private val transactionTemplate: TransactionTemplate,
    private val properties: KeshierProperties,
    private val meterRegistry: MeterRegistry,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    init {
        Gauge.builder("keshier.webhooks.queue.pending") {
            runCatching { webhookEventRepository.countByStatus("received").toDouble() }.getOrDefault(0.0)
        }.register(meterRegistry)

        Gauge.builder("keshier.webhooks.queue.failed") {
            runCatching { webhookEventRepository.countByStatus("failed").toDouble() }.getOrDefault(0.0)
        }.register(meterRegistry)
    }

    @Scheduled(fixedDelayString = "\${keshier.worker.poll-delay-ms:2000}")
    fun poll() {
        if (!properties.worker.enabled) return
        processBatch(properties.worker.batchSize)
    }

    /**
     * Processes up to [maxEvents] pending webhook events. Each event runs in its own transaction
     * holding a `FOR UPDATE SKIP LOCKED` row lock until committed.
     */
    fun processBatch(maxEvents: Int = properties.worker.batchSize): Int {
        var processedCount = 0
        repeat(maxEvents) {
            val handled = processNext()
            if (!handled) return processedCount
            processedCount++
        }
        return processedCount
    }

    fun processNext(): Boolean =
        transactionTemplate.execute {
            val event = webhookEventRepository.lockNextPending() ?: return@execute false
            handleEvent(event)
            true
        }

    private fun handleEvent(event: WebhookEventRow) {
        if (event.kind == EventKind.IGNORED || event.resourceRef.isNullOrBlank()) {
            webhookEventRepository.markIgnored(event.id, "Event kind ${event.kind} requires no sync")
            return
        }

        val account = catalogRepository.findProviderAccountById(event.providerAccountId)
        if (account == null || !account.active) {
            webhookEventRepository.markIgnored(event.id, "Provider account inactive or missing")
            return
        }

        try {
            val provider = providerRegistry.get(account.provider)
            val snapshot = provider.fetchSubscription(account, event.resourceRef)
            subscriptionSyncService.syncSnapshot(account, snapshot, event.providerCreatedAt)
            webhookEventRepository.markProcessed(event.id)
            meterRegistry.counter(
                "keshier.webhooks.processed",
                "provider", account.provider,
                "kind", event.kind.name,
            ).increment()
            log.info(
                "Webhook processed: webhookEventId={} provider={} account={} resourceRef={}",
                event.id,
                account.provider,
                account.key,
                event.resourceRef,
            )
        } catch (ex: Exception) {
            val nextAttempt = event.attempts + 1
            val errorMsg = "${ex.javaClass.simpleName}: ${ex.message}"
            if (nextAttempt >= properties.worker.maxAttempts) {
                webhookEventRepository.markFailed(event.id, nextAttempt, errorMsg)
                meterRegistry.counter("keshier.webhooks.failed", "provider", account.provider).increment()
                log.error(
                    "Webhook permanently failed: webhookEventId={} attempts={} error={}",
                    event.id,
                    nextAttempt,
                    errorMsg,
                    ex,
                )
            } else {
                val delaySeconds = min(5L shl (nextAttempt - 1).coerceAtMost(10), 3600L)
                val nextAt = Instant.now().plusSeconds(delaySeconds)
                webhookEventRepository.scheduleRetry(event.id, nextAttempt, nextAt, errorMsg)
                log.warn(
                    "Webhook retry scheduled: webhookEventId={} attempts={} nextAttemptAt={} error={}",
                    event.id,
                    nextAttempt,
                    nextAt,
                    errorMsg,
                )
            }
        }
    }
}
