package com.keshier.reconcile

import com.keshier.catalog.CatalogRepository
import com.keshier.common.KeshierProperties
import com.keshier.providers.ProviderRegistry
import com.keshier.subscriptions.SubscriptionRepository
import com.keshier.subscriptions.SubscriptionSyncService
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

data class ReconcileReport(
    val accountsChecked: Int,
    val subscriptionsScanned: Int,
    val divergencesCorrected: Int,
    val localOrphansDetected: Int,
    val skippedDueToLock: Boolean = false,
)

@Service
class ReconcileService(
    private val catalogRepository: CatalogRepository,
    private val providerRegistry: ProviderRegistry,
    private val subscriptionRepository: SubscriptionRepository,
    private val subscriptionSyncService: SubscriptionSyncService,
    private val jdbc: JdbcClient,
    private val properties: KeshierProperties,
    private val meterRegistry: MeterRegistry,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    companion object {
        // Stable 64-bit PostgreSQL advisory lock key for Keshier reconciliation
        private const val RECONCILE_ADVISORY_LOCK_KEY = 7834912045123456L
    }

    @Scheduled(cron = "\${keshier.reconcile.cron:0 0 4 * * *}")
    fun scheduledReconcile() {
        if (!properties.reconcile.enabled) return
        reconcileAll()
    }

    fun reconcileAll(): ReconcileReport {
        val acquired = jdbc.sql("SELECT pg_try_advisory_lock(:key)")
            .param("key", RECONCILE_ADVISORY_LOCK_KEY)
            .query(Boolean::class.java)
            .single()

        if (!acquired) {
            log.info("Reconciliation skipped: another instance holds the advisory lock")
            return ReconcileReport(0, 0, 0, 0, skippedDueToLock = true)
        }

        try {
            val accounts = catalogRepository.findAllActiveProviderAccounts()
            var totalScanned = 0
            var totalDivergences = 0
            var totalOrphans = 0

            for (account in accounts) {
                val provider = providerRegistry.get(account.provider)
                val seenRefs = mutableSetOf<String>()
                var accountDivergences = 0

                provider.listSubscriptions(account, since = null).forEach { snapshot ->
                    totalScanned++
                    seenRefs.add(snapshot.providerRef)
                    val changed = subscriptionSyncService.syncSnapshot(account, snapshot)
                    if (changed) {
                        accountDivergences++
                        totalDivergences++
                    }
                }

                val localLiveRefs = subscriptionRepository.findLiveProviderRefsByAccount(account.id)
                val orphans = localLiveRefs - seenRefs
                if (orphans.isNotEmpty()) {
                    totalOrphans += orphans.size
                    log.warn(
                        "Reconciliation detected {} local live subscriptions unknown to provider {}/{}: {}",
                        orphans.size,
                        account.provider,
                        account.key,
                        orphans,
                    )
                }

                meterRegistry.counter(
                    "keshier.reconcile.divergences",
                    "provider", account.provider,
                    "account", account.key,
                ).increment(accountDivergences.toDouble())

                if (orphans.isNotEmpty()) {
                    meterRegistry.counter(
                        "keshier.reconcile.orphans",
                        "provider", account.provider,
                        "account", account.key,
                    ).increment(orphans.size.toDouble())
                }
            }

            log.info(
                "Reconciliation completed: accounts={} scanned={} divergences={} orphans={}",
                accounts.size,
                totalScanned,
                totalDivergences,
                totalOrphans,
            )

            return ReconcileReport(
                accountsChecked = accounts.size,
                subscriptionsScanned = totalScanned,
                divergencesCorrected = totalDivergences,
                localOrphansDetected = totalOrphans,
            )
        } finally {
            jdbc.sql("SELECT pg_advisory_unlock(:key)")
                .param("key", RECONCILE_ADVISORY_LOCK_KEY)
                .query(Boolean::class.java)
                .single()
        }
    }
}
