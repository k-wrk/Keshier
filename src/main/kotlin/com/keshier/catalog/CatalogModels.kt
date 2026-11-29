package com.keshier.catalog

import java.time.Instant
import java.util.UUID

enum class Segment { B2C, B2B }

enum class BillingModel(val dbValue: String) {
    FLAT("flat"),
    PER_SEAT("per_seat");

    companion object {
        fun fromDb(value: String): BillingModel =
            entries.firstOrNull { it.dbValue == value }
                ?: throw IllegalArgumentException("Unknown billing_model: $value")
    }
}

enum class BillingInterval(val dbValue: String) {
    DAY("day"),
    WEEK("week"),
    MONTH("month"),
    YEAR("year");

    companion object {
        fun fromDb(value: String): BillingInterval =
            entries.firstOrNull { it.dbValue == value }
                ?: throw IllegalArgumentException("Unknown interval: $value")
    }
}

enum class MergeStrategy {
    sum, max, min
}

data class FeatureLimit(
    val value: Long,
    val merge: MergeStrategy = MergeStrategy.max,
)

data class PlanFeatures(
    val flags: Map<String, Boolean> = emptyMap(),
    val limits: Map<String, FeatureLimit> = emptyMap(),
)

data class Product(
    val id: UUID,
    val key: String,
    val name: String,
    val active: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class ProviderAccount(
    val id: UUID,
    val provider: String,
    val key: String,
    val displayName: String,
    val country: String?,
    val secretRef: String,
    val active: Boolean,
)

data class Plan(
    val id: UUID,
    val productId: UUID,
    val key: String,
    val name: String,
    val segment: Segment,
    val billingModel: BillingModel,
    val groupKey: String?,
    val features: PlanFeatures,
    val pastDueGraceDays: Int,
    val active: Boolean,
)

data class PlanPrice(
    val id: UUID,
    val planId: UUID,
    val providerAccountId: UUID,
    val provider: String,
    val providerPriceId: String,
    val currency: String,
    val interval: BillingInterval,
    val intervalCount: Int,
    val amountMinor: Long,
    val active: Boolean,
)
