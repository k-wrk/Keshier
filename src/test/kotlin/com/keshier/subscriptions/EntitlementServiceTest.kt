package com.keshier.subscriptions

import com.keshier.catalog.BillingModel
import com.keshier.catalog.FeatureLimit
import com.keshier.catalog.MergeStrategy
import com.keshier.catalog.PlanFeatures
import com.keshier.providers.CollectionMethod
import com.keshier.providers.SubscriptionStatus
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EntitlementServiceTest {

    private val now = Instant.parse("2026-11-28T12:00:00Z")
    private val service = EntitlementService(
        subscriptionRepository = org.mockito.Mockito.mock(SubscriptionRepository::class.java),
        clock = Clock.fixed(now, ZoneOffset.UTC),
    )

    @Test
    fun `merges flags, limits (sum, max, min), seats, and validUntil across active subscriptions`() {
        val sub1 = makeSub(
            planKey = "b2b_team",
            billingModel = BillingModel.PER_SEAT,
            status = SubscriptionStatus.ACTIVE,
            quantity = 10,
            currentPeriodEnd = now.plus(30, ChronoUnit.DAYS),
            features = PlanFeatures(
                flags = mapOf("team_dashboard" to true, "export_hd" to false),
                limits = mapOf(
                    "extra_projects" to FeatureLimit(10, MergeStrategy.sum),
                    "max_resolution" to FeatureLimit(1080, MergeStrategy.max),
                    "rate_limit_ms" to FeatureLimit(200, MergeStrategy.min),
                ),
            ),
        )
        val sub2 = makeSub(
            planKey = "addon_pack",
            billingModel = BillingModel.FLAT,
            status = SubscriptionStatus.TRIALING,
            quantity = 1,
            currentPeriodEnd = now.plus(60, ChronoUnit.DAYS),
            features = PlanFeatures(
                flags = mapOf("export_hd" to true),
                limits = mapOf(
                    "extra_projects" to FeatureLimit(5, MergeStrategy.sum),
                    "max_resolution" to FeatureLimit(2160, MergeStrategy.max),
                    "rate_limit_ms" to FeatureLimit(100, MergeStrategy.min),
                ),
            ),
        )

        val result = service.aggregate("01J9ZQ3X8K4M2N7P5R6T0VWXYZ", listOf(sub1, sub2), now)

        assertTrue(result.hasAccess)
        assertEquals(now.plus(60, ChronoUnit.DAYS), result.validUntil)
        assertEquals(2, result.subscriptions.size)
        assertEquals(mapOf("export_hd" to true, "team_dashboard" to true), result.features.flags)
        assertEquals(
            mapOf(
                "extra_projects" to 15L,
                "max_resolution" to 2160L,
                "rate_limit_ms" to 100L,
                "seats" to 10L,
            ),
            result.features.limits,
        )
    }

    @Test
    fun `past_due grants access only within pastDueGraceDays`() {
        val withinGrace = makeSub(
            planKey = "pro",
            status = SubscriptionStatus.PAST_DUE,
            currentPeriodEnd = now.minus(2, ChronoUnit.DAYS),
            pastDueGraceDays = 5,
            features = PlanFeatures(flags = mapOf("pro_flag" to true)),
        )
        val expiredGrace = makeSub(
            planKey = "pro",
            status = SubscriptionStatus.PAST_DUE,
            currentPeriodEnd = now.minus(6, ChronoUnit.DAYS),
            pastDueGraceDays = 5,
            features = PlanFeatures(flags = mapOf("pro_flag" to true)),
        )

        assertTrue(service.aggregate("01J9ZQ3X8K4M2N7P5R6T0VWXYZ", listOf(withinGrace), now).hasAccess)
        assertFalse(service.aggregate("01J9ZQ3X8K4M2N7P5R6T0VWXYZ", listOf(expiredGrace), now).hasAccess)
    }

    @Test
    fun `paused, canceled, expired, and incomplete do not grant access`() {
        val nonGranting = listOf(
            SubscriptionStatus.PAUSED,
            SubscriptionStatus.CANCELED,
            SubscriptionStatus.EXPIRED,
            SubscriptionStatus.INCOMPLETE,
        ).map { status ->
            makeSub(planKey = "p_${status.dbValue}", status = status)
        }

        val result = service.aggregate("01J9ZQ3X8K4M2N7P5R6T0VWXYZ", nonGranting, now)
        assertFalse(result.hasAccess)
        assertNull(result.validUntil)
        assertTrue(result.subscriptions.isEmpty())
        assertTrue(result.features.flags.isEmpty())
        assertTrue(result.features.limits.isEmpty())
    }

    private fun makeSub(
        planKey: String,
        billingModel: BillingModel = BillingModel.FLAT,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        quantity: Int = 1,
        currentPeriodEnd: Instant? = now.plus(30, ChronoUnit.DAYS),
        pastDueGraceDays: Int = 0,
        features: PlanFeatures = PlanFeatures(),
    ): SubscriptionWithPlan = SubscriptionWithPlan(
        subscription = Subscription(
            id = UUID.randomUUID(),
            customerId = "01J9ZQ3X8K4M2N7P5R6T0VWXYZ",
            planId = UUID.randomUUID(),
            planPriceId = UUID.randomUUID(),
            providerAccountId = UUID.randomUUID(),
            providerRef = "sub_${UUID.randomUUID()}",
            status = status,
            quantity = quantity,
            collectionMethod = CollectionMethod.CHARGE_AUTOMATICALLY,
            currentPeriodStart = now.minus(1, ChronoUnit.DAYS),
            currentPeriodEnd = currentPeriodEnd,
            trialEnd = null,
            cancelAtPeriodEnd = false,
            canceledAt = null,
            endedAt = null,
            sourceEventAt = now,
            createdAt = now,
            updatedAt = now,
        ),
        productId = UUID.randomUUID(),
        planKey = planKey,
        billingModel = billingModel,
        features = features,
        pastDueGraceDays = pastDueGraceDays,
    )
}
