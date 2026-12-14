package com.keshier.subscriptions

import com.keshier.catalog.BillingModel
import com.keshier.catalog.MergeStrategy
import com.keshier.providers.SubscriptionStatus
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@Service
class EntitlementService(
    private val subscriptionRepository: SubscriptionRepository,
    private val clock: Clock = Clock.systemUTC(),
) {

    fun getEntitlements(productId: UUID, customerId: String): EntitlementsResponse {
        val items = subscriptionRepository.findWithPlanByProductAndCustomer(productId, customerId)
        return aggregate(customerId, items, Instant.now(clock))
    }

    internal fun aggregate(
        customerId: String,
        items: List<SubscriptionWithPlan>,
        now: Instant,
    ): EntitlementsResponse {
        val granting = items.filter { grantsAccess(it, now) }

        val flags = mutableMapOf<String, Boolean>()
        val limits = mutableMapOf<String, Long>()
        var totalSeats = 0L

        for (item in granting) {
            for ((key, enabled) in item.features.flags) {
                if (enabled) {
                    flags[key] = true
                }
            }

            for ((key, limit) in item.features.limits) {
                val current = limits[key]
                limits[key] = if (current == null) {
                    limit.value
                } else {
                    when (limit.merge) {
                        MergeStrategy.sum -> current + limit.value
                        MergeStrategy.max -> maxOf(current, limit.value)
                        MergeStrategy.min -> minOf(current, limit.value)
                    }
                }
            }

            if (item.billingModel == BillingModel.PER_SEAT) {
                totalSeats += item.subscription.quantity.toLong()
            }
        }

        if (totalSeats > 0) {
            limits["seats"] = (limits["seats"] ?: 0L) + totalSeats
        }

        val validUntil = granting
            .mapNotNull { it.subscription.currentPeriodEnd }
            .maxOrNull()

        val subsDto = granting.map { item ->
            EntitlementSubscriptionDto(
                id = item.subscription.id,
                plan = item.planKey,
                status = item.subscription.status.dbValue,
                seats = if (item.billingModel == BillingModel.PER_SEAT) item.subscription.quantity else null,
                currentPeriodEnd = item.subscription.currentPeriodEnd,
                cancelAtPeriodEnd = item.subscription.cancelAtPeriodEnd,
            )
        }

        return EntitlementsResponse(
            customerId = customerId,
            hasAccess = granting.isNotEmpty(),
            validUntil = validUntil,
            subscriptions = subsDto,
            features = EntitlementFeaturesDto(
                flags = flags.toSortedMap(),
                limits = limits.toSortedMap(),
            ),
        )
    }

    internal fun grantsAccess(item: SubscriptionWithPlan, now: Instant): Boolean =
        when (item.subscription.status) {
            SubscriptionStatus.ACTIVE, SubscriptionStatus.TRIALING -> true
            SubscriptionStatus.PAST_DUE -> {
                if (item.pastDueGraceDays <= 0) {
                    false
                } else {
                    val anchor = item.subscription.currentPeriodEnd ?: item.subscription.updatedAt
                    now.isBefore(anchor.plus(item.pastDueGraceDays.toLong(), ChronoUnit.DAYS))
                }
            }

            SubscriptionStatus.INCOMPLETE,
            SubscriptionStatus.PAUSED,
            SubscriptionStatus.CANCELED,
            SubscriptionStatus.EXPIRED,
            -> false
        }
}
