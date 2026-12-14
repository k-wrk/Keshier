package com.keshier.subscriptions

import com.keshier.catalog.BillingModel
import com.keshier.catalog.PlanFeatures
import com.keshier.providers.CollectionMethod
import com.keshier.providers.SubscriptionStatus
import jakarta.validation.constraints.Min
import java.time.Instant
import java.util.UUID

data class Subscription(
    val id: UUID,
    val customerId: String,
    val planId: UUID,
    val planPriceId: UUID,
    val providerAccountId: UUID,
    val providerRef: String,
    val status: SubscriptionStatus,
    val quantity: Int,
    val collectionMethod: CollectionMethod,
    val currentPeriodStart: Instant?,
    val currentPeriodEnd: Instant?,
    val trialEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
    val canceledAt: Instant?,
    val endedAt: Instant?,
    val sourceEventAt: Instant,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class SubscriptionWithPlan(
    val subscription: Subscription,
    val productId: UUID,
    val planKey: String,
    val billingModel: BillingModel,
    val features: PlanFeatures,
    val pastDueGraceDays: Int,
)

data class CancelSubscriptionRequest(
    val atPeriodEnd: Boolean = true,
)

data class UpdateSubscriptionRequest(
    @field:Min(1)
    val quantity: Int,
)

data class SubscriptionDto(
    val id: UUID,
    val plan: String,
    val status: String,
    val quantity: Int,
    val collectionMethod: String,
    val currentPeriodStart: Instant?,
    val currentPeriodEnd: Instant?,
    val trialEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
    val canceledAt: Instant?,
    val endedAt: Instant?,
) {
    companion object {
        fun from(item: SubscriptionWithPlan): SubscriptionDto = SubscriptionDto(
            id = item.subscription.id,
            plan = item.planKey,
            status = item.subscription.status.dbValue,
            quantity = item.subscription.quantity,
            collectionMethod = item.subscription.collectionMethod.dbValue,
            currentPeriodStart = item.subscription.currentPeriodStart,
            currentPeriodEnd = item.subscription.currentPeriodEnd,
            trialEnd = item.subscription.trialEnd,
            cancelAtPeriodEnd = item.subscription.cancelAtPeriodEnd,
            canceledAt = item.subscription.canceledAt,
            endedAt = item.subscription.endedAt,
        )
    }
}

data class SubscriptionsResponse(
    val subscriptions: List<SubscriptionDto>,
)

data class EntitlementSubscriptionDto(
    val id: UUID,
    val plan: String,
    val status: String,
    val seats: Int?,
    val currentPeriodEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
)

data class EntitlementFeaturesDto(
    val flags: Map<String, Boolean>,
    val limits: Map<String, Long>,
)

data class EntitlementsResponse(
    val customerId: String,
    val hasAccess: Boolean,
    val validUntil: Instant?,
    val subscriptions: List<EntitlementSubscriptionDto>,
    val features: EntitlementFeaturesDto,
)
