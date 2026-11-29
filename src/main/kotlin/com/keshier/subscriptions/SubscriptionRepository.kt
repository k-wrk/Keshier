package com.keshier.subscriptions

import com.keshier.catalog.BillingModel
import com.keshier.catalog.PlanFeatures
import com.keshier.providers.CollectionMethod
import com.keshier.providers.SubscriptionSnapshot
import com.keshier.providers.SubscriptionStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import tools.jackson.databind.ObjectMapper
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@Repository
class SubscriptionRepository(
    private val jdbc: JdbcClient,
    private val objectMapper: ObjectMapper,
) {

    fun findWithPlanByProductAndCustomer(
        productId: UUID,
        customerId: String,
        status: SubscriptionStatus? = null,
    ): List<SubscriptionWithPlan> {
        val sql = buildString {
            append(
                """
                SELECT s.id, s.customer_id, s.plan_id, s.plan_price_id, s.provider_account_id,
                       s.provider_ref, s.status, s.quantity, s.collection_method,
                       s.current_period_start, s.current_period_end, s.trial_end,
                       s.cancel_at_period_end, s.canceled_at, s.ended_at, s.source_event_at,
                       s.created_at, s.updated_at,
                       p.product_id, p.key AS plan_key, p.billing_model,
                       p.features::text AS features_json, p.past_due_grace_days
                FROM subscription s
                JOIN plan p ON p.id = s.plan_id
                WHERE p.product_id = :productId
                  AND s.customer_id = :customerId
                """.trimIndent()
            )
            if (status != null) append(" AND s.status = :status")
            append(" ORDER BY s.created_at DESC")
        }
        var spec = jdbc.sql(sql)
            .param("productId", productId)
            .param("customerId", customerId)
        if (status != null) spec = spec.param("status", status.dbValue)
        return spec.query { rs, _ -> mapSubscriptionWithPlan(rs) }.list()
    }

    fun findWithPlanById(id: UUID, productId: UUID, customerId: String): SubscriptionWithPlan? =
        jdbc.sql(
            """
            SELECT s.id, s.customer_id, s.plan_id, s.plan_price_id, s.provider_account_id,
                   s.provider_ref, s.status, s.quantity, s.collection_method,
                   s.current_period_start, s.current_period_end, s.trial_end,
                   s.cancel_at_period_end, s.canceled_at, s.ended_at, s.source_event_at,
                   s.created_at, s.updated_at,
                   p.product_id, p.key AS plan_key, p.billing_model,
                   p.features::text AS features_json, p.past_due_grace_days
            FROM subscription s
            JOIN plan p ON p.id = s.plan_id
            WHERE s.id = :id
              AND p.product_id = :productId
              AND s.customer_id = :customerId
            """.trimIndent()
        )
            .param("id", id)
            .param("productId", productId)
            .param("customerId", customerId)
            .query { rs, _ -> mapSubscriptionWithPlan(rs) }
            .optional()
            .orElse(null)

    fun findByProviderRefForUpdate(providerAccountId: UUID, providerRef: String): Subscription? =
        jdbc.sql(
            """
            SELECT id, customer_id, plan_id, plan_price_id, provider_account_id,
                   provider_ref, status, quantity, collection_method,
                   current_period_start, current_period_end, trial_end,
                   cancel_at_period_end, canceled_at, ended_at, source_event_at,
                   created_at, updated_at
            FROM subscription
            WHERE provider_account_id = :providerAccountId
              AND provider_ref = :providerRef
            FOR UPDATE
            """.trimIndent()
        )
            .param("providerAccountId", providerAccountId)
            .param("providerRef", providerRef)
            .query { rs, _ -> mapSubscription(rs) }
            .optional()
            .orElse(null)

    fun insertFromSnapshot(
        customerId: String,
        planId: UUID,
        planPriceId: UUID,
        providerAccountId: UUID,
        snapshot: SubscriptionSnapshot,
        sourceEventAt: Instant,
    ): UUID =
        jdbc.sql(
            """
            INSERT INTO subscription (
                customer_id, plan_id, plan_price_id, provider_account_id, provider_ref,
                status, quantity, collection_method,
                current_period_start, current_period_end, trial_end,
                cancel_at_period_end, canceled_at, ended_at, source_event_at
            ) VALUES (
                :customerId, :planId, :planPriceId, :providerAccountId, :providerRef,
                :status, :quantity, :collectionMethod,
                :currentPeriodStart, :currentPeriodEnd, :trialEnd,
                :cancelAtPeriodEnd, :canceledAt, :endedAt, :sourceEventAt
            )
            RETURNING id
            """.trimIndent()
        )
            .param("customerId", customerId)
            .param("planId", planId)
            .param("planPriceId", planPriceId)
            .param("providerAccountId", providerAccountId)
            .param("providerRef", snapshot.providerRef)
            .param("status", snapshot.status.dbValue)
            .param("quantity", snapshot.quantity)
            .param("collectionMethod", snapshot.collectionMethod.dbValue)
            .param("currentPeriodStart", snapshot.currentPeriodStart?.let { Timestamp.from(it) })
            .param("currentPeriodEnd", snapshot.currentPeriodEnd?.let { Timestamp.from(it) })
            .param("trialEnd", snapshot.trialEnd?.let { Timestamp.from(it) })
            .param("cancelAtPeriodEnd", snapshot.cancelAtPeriodEnd)
            .param("canceledAt", snapshot.canceledAt?.let { Timestamp.from(it) })
            .param("endedAt", snapshot.endedAt?.let { Timestamp.from(it) })
            .param("sourceEventAt", Timestamp.from(sourceEventAt))
            .query(UUID::class.java)
            .single()

    fun updateFromSnapshot(
        id: UUID,
        planId: UUID,
        planPriceId: UUID,
        snapshot: SubscriptionSnapshot,
        sourceEventAt: Instant,
    ) {
        jdbc.sql(
            """
            UPDATE subscription
            SET plan_id = :planId,
                plan_price_id = :planPriceId,
                status = :status,
                quantity = :quantity,
                collection_method = :collectionMethod,
                current_period_start = :currentPeriodStart,
                current_period_end = :currentPeriodEnd,
                trial_end = :trialEnd,
                cancel_at_period_end = :cancelAtPeriodEnd,
                canceled_at = :canceledAt,
                ended_at = :endedAt,
                source_event_at = :sourceEventAt,
                updated_at = now()
            WHERE id = :id
            """.trimIndent()
        )
            .param("id", id)
            .param("planId", planId)
            .param("planPriceId", planPriceId)
            .param("status", snapshot.status.dbValue)
            .param("quantity", snapshot.quantity)
            .param("collectionMethod", snapshot.collectionMethod.dbValue)
            .param("currentPeriodStart", snapshot.currentPeriodStart?.let { Timestamp.from(it) })
            .param("currentPeriodEnd", snapshot.currentPeriodEnd?.let { Timestamp.from(it) })
            .param("trialEnd", snapshot.trialEnd?.let { Timestamp.from(it) })
            .param("cancelAtPeriodEnd", snapshot.cancelAtPeriodEnd)
            .param("canceledAt", snapshot.canceledAt?.let { Timestamp.from(it) })
            .param("endedAt", snapshot.endedAt?.let { Timestamp.from(it) })
            .param("sourceEventAt", Timestamp.from(sourceEventAt))
            .update()
    }

    fun findLiveProviderRefsByAccount(providerAccountId: UUID): Set<String> =
        jdbc.sql(
            """
            SELECT provider_ref
            FROM subscription
            WHERE provider_account_id = :providerAccountId
              AND status IN ('active', 'trialing', 'past_due', 'paused')
            """.trimIndent()
        )
            .param("providerAccountId", providerAccountId)
            .query(String::class.java)
            .list()
            .filterNotNull()
            .toSet()

    private fun mapSubscription(rs: ResultSet): Subscription =
        Subscription(
            id = rs.getObject("id", UUID::class.java),
            customerId = rs.getString("customer_id"),
            planId = rs.getObject("plan_id", UUID::class.java),
            planPriceId = rs.getObject("plan_price_id", UUID::class.java),
            providerAccountId = rs.getObject("provider_account_id", UUID::class.java),
            providerRef = rs.getString("provider_ref"),
            status = SubscriptionStatus.fromDb(rs.getString("status")),
            quantity = rs.getInt("quantity"),
            collectionMethod = CollectionMethod.fromDb(rs.getString("collection_method")),
            currentPeriodStart = rs.getTimestamp("current_period_start")?.toInstant(),
            currentPeriodEnd = rs.getTimestamp("current_period_end")?.toInstant(),
            trialEnd = rs.getTimestamp("trial_end")?.toInstant(),
            cancelAtPeriodEnd = rs.getBoolean("cancel_at_period_end"),
            canceledAt = rs.getTimestamp("canceled_at")?.toInstant(),
            endedAt = rs.getTimestamp("ended_at")?.toInstant(),
            sourceEventAt = rs.getTimestamp("source_event_at").toInstant(),
            createdAt = rs.getTimestamp("created_at").toInstant(),
            updatedAt = rs.getTimestamp("updated_at").toInstant(),
        )

    private fun mapSubscriptionWithPlan(rs: ResultSet): SubscriptionWithPlan =
        SubscriptionWithPlan(
            subscription = mapSubscription(rs),
            productId = rs.getObject("product_id", UUID::class.java),
            planKey = rs.getString("plan_key"),
            billingModel = BillingModel.fromDb(rs.getString("billing_model")),
            features = objectMapper.readValue(rs.getString("features_json"), PlanFeatures::class.java),
            pastDueGraceDays = rs.getInt("past_due_grace_days"),
        )
}
