package com.keshier.subscriptions

import com.keshier.catalog.CatalogRepository
import com.keshier.catalog.ProviderAccount
import com.keshier.customers.CustomerRepository
import com.keshier.providers.SubscriptionSnapshot
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

@Service
class SubscriptionSyncService(
    private val subscriptionRepository: SubscriptionRepository,
    private val catalogRepository: CatalogRepository,
    private val customerRepository: CustomerRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /**
     * Applies a provider [SubscriptionSnapshot] to the local mirror inside a transaction.
     * Returns `true` if a subscription was created or updated, `false` if skipped (stale or unmapped).
     */
    @Transactional
    fun syncSnapshot(
        account: ProviderAccount,
        snapshot: SubscriptionSnapshot,
        sourceEventAt: Instant = snapshot.providerUpdatedAt,
    ): Boolean {
        val price = catalogRepository.findPriceByProviderRef(account.id, snapshot.providerPriceId)
        if (price == null) {
            log.warn(
                "Skipping snapshot for unknown price: provider={} account={} providerRef={} providerPriceId={}",
                account.provider,
                account.key,
                snapshot.providerRef,
                snapshot.providerPriceId,
            )
            return false
        }

        val customerId = resolveCustomerId(account, snapshot)
        if (customerId == null) {
            log.warn(
                "Skipping snapshot for unmapped customer: provider={} account={} providerRef={} providerCustomerId={}",
                account.provider,
                account.key,
                snapshot.providerRef,
                snapshot.providerCustomerId,
            )
            return false
        }

        val existing = subscriptionRepository.findByProviderRefForUpdate(account.id, snapshot.providerRef)
        if (existing == null) {
            val id = subscriptionRepository.insertFromSnapshot(
                customerId = customerId,
                planId = price.planId,
                planPriceId = price.id,
                providerAccountId = account.id,
                snapshot = snapshot,
                sourceEventAt = sourceEventAt,
            )
            log.info(
                "Created subscription mirror: subscriptionId={} customerId={} providerRef={} status={}",
                id,
                customerId,
                snapshot.providerRef,
                snapshot.status,
            )
            return true
        }

        if (sourceEventAt.isBefore(existing.sourceEventAt)) {
            log.info(
                "Ignoring stale snapshot: subscriptionId={} sourceEventAt={} existingSourceEventAt={}",
                existing.id,
                sourceEventAt,
                existing.sourceEventAt,
            )
            return false
        }

        val changed = hasDivergence(existing, price.planId, price.id, snapshot)
        subscriptionRepository.updateFromSnapshot(
            id = existing.id,
            planId = price.planId,
            planPriceId = price.id,
            snapshot = snapshot,
            sourceEventAt = sourceEventAt,
        )
        return changed
    }

    private fun resolveCustomerId(account: ProviderAccount, snapshot: SubscriptionSnapshot): String? {
        val mapped = customerRepository.findCustomerIdByProviderRef(account.id, snapshot.providerCustomerId)
        if (mapped != null) return mapped

        val ulid = snapshot.customerUlid ?: return null
        val customer = customerRepository.findById(ulid) ?: return null
        customerRepository.saveProviderRef(customer.id, account.id, snapshot.providerCustomerId)
        return customer.id
    }

    private fun hasDivergence(
        existing: Subscription,
        planId: java.util.UUID,
        planPriceId: java.util.UUID,
        snapshot: SubscriptionSnapshot,
    ): Boolean =
        existing.planId != planId ||
            existing.planPriceId != planPriceId ||
            existing.status != snapshot.status ||
            existing.quantity != snapshot.quantity ||
            existing.collectionMethod != snapshot.collectionMethod ||
            existing.currentPeriodStart != snapshot.currentPeriodStart ||
            existing.currentPeriodEnd != snapshot.currentPeriodEnd ||
            existing.trialEnd != snapshot.trialEnd ||
            existing.cancelAtPeriodEnd != snapshot.cancelAtPeriodEnd ||
            existing.canceledAt != snapshot.canceledAt ||
            existing.endedAt != snapshot.endedAt
}
