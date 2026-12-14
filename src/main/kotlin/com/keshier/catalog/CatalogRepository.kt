package com.keshier.catalog

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import tools.jackson.databind.ObjectMapper
import java.sql.ResultSet
import java.util.UUID

@Repository
class CatalogRepository(
    private val jdbc: JdbcClient,
    private val objectMapper: ObjectMapper,
) {

    fun findActivePlansByProduct(productId: UUID, segment: Segment? = null): List<Plan> {
        val sql = buildString {
            append(
                """
                SELECT id, product_id, key, name, segment, billing_model, group_key,
                       features::text AS features_json, past_due_grace_days, active
                FROM plan
                WHERE product_id = :productId AND active = true
                """.trimIndent()
            )
            if (segment != null) append(" AND segment = :segment")
            append(" ORDER BY key")
        }
        var spec = jdbc.sql(sql).param("productId", productId)
        if (segment != null) spec = spec.param("segment", segment.name)
        return spec.query { rs, _ -> mapPlan(rs) }.list()
    }

    fun findPlanByProductAndKey(productId: UUID, key: String): Plan? =
        jdbc.sql(
            """
            SELECT id, product_id, key, name, segment, billing_model, group_key,
                   features::text AS features_json, past_due_grace_days, active
            FROM plan
            WHERE product_id = :productId AND key = :key AND active = true
            """.trimIndent()
        )
            .param("productId", productId)
            .param("key", key)
            .query { rs, _ -> mapPlan(rs) }
            .optional()
            .orElse(null)

    fun findPlanById(planId: UUID): Plan? =
        jdbc.sql(
            """
            SELECT id, product_id, key, name, segment, billing_model, group_key,
                   features::text AS features_json, past_due_grace_days, active
            FROM plan
            WHERE id = :planId
            """.trimIndent()
        )
            .param("planId", planId)
            .query { rs, _ -> mapPlan(rs) }
            .optional()
            .orElse(null)

    fun findActivePricesForPlans(
        planIds: List<UUID>,
        currency: String? = null,
        interval: BillingInterval? = null,
        provider: String? = null,
    ): List<PlanPrice> {
        if (planIds.isEmpty()) return emptyList()
        val sql = buildString {
            append(
                """
                SELECT pp.id, pp.plan_id, pp.provider_account_id, pa.provider,
                       pp.provider_price_id, pp.currency, pp.interval, pp.interval_count,
                       pp.amount_minor, pp.active
                FROM plan_price pp
                JOIN provider_account pa ON pa.id = pp.provider_account_id
                WHERE pp.plan_id IN (:planIds)
                  AND pp.active = true
                  AND pa.active = true
                """.trimIndent()
            )
            if (currency != null) append(" AND pp.currency = :currency")
            if (interval != null) append(" AND pp.interval = :interval")
            if (provider != null) append(" AND pa.provider = :provider")
            append(" ORDER BY pp.currency, pp.interval, pp.amount_minor")
        }
        var spec = jdbc.sql(sql).param("planIds", planIds)
        if (currency != null) spec = spec.param("currency", currency.uppercase())
        if (interval != null) spec = spec.param("interval", interval.dbValue)
        if (provider != null) spec = spec.param("provider", provider.lowercase())
        return spec.query { rs, _ -> mapPlanPrice(rs) }.list()
    }

    fun findPriceByProviderRef(providerAccountId: UUID, providerPriceId: String): PlanPrice? =
        jdbc.sql(
            """
            SELECT pp.id, pp.plan_id, pp.provider_account_id, pa.provider,
                   pp.provider_price_id, pp.currency, pp.interval, pp.interval_count,
                   pp.amount_minor, pp.active
            FROM plan_price pp
            JOIN provider_account pa ON pa.id = pp.provider_account_id
            WHERE pp.provider_account_id = :providerAccountId
              AND pp.provider_price_id = :providerPriceId
            """.trimIndent()
        )
            .param("providerAccountId", providerAccountId)
            .param("providerPriceId", providerPriceId)
            .query { rs, _ -> mapPlanPrice(rs) }
            .optional()
            .orElse(null)

    fun findProviderAccountById(id: UUID): ProviderAccount? =
        jdbc.sql(
            """
            SELECT id, provider, key, display_name, country, secret_ref, active
            FROM provider_account
            WHERE id = :id
            """.trimIndent()
        )
            .param("id", id)
            .query { rs, _ -> mapProviderAccount(rs) }
            .optional()
            .orElse(null)

    fun findActiveProviderAccount(provider: String, key: String): ProviderAccount? =
        jdbc.sql(
            """
            SELECT id, provider, key, display_name, country, secret_ref, active
            FROM provider_account
            WHERE provider = :provider AND key = :key AND active = true
            """.trimIndent()
        )
            .param("provider", provider.lowercase())
            .param("key", key)
            .query { rs, _ -> mapProviderAccount(rs) }
            .optional()
            .orElse(null)

    fun findAllActiveProviderAccounts(): List<ProviderAccount> =
        jdbc.sql(
            """
            SELECT id, provider, key, display_name, country, secret_ref, active
            FROM provider_account
            WHERE active = true
            ORDER BY provider, key
            """.trimIndent()
        )
            .query { rs, _ -> mapProviderAccount(rs) }
            .list()

    private fun mapPlan(rs: ResultSet): Plan =
        Plan(
            id = rs.getObject("id", UUID::class.java),
            productId = rs.getObject("product_id", UUID::class.java),
            key = rs.getString("key"),
            name = rs.getString("name"),
            segment = Segment.valueOf(rs.getString("segment")),
            billingModel = BillingModel.fromDb(rs.getString("billing_model")),
            groupKey = rs.getString("group_key"),
            features = objectMapper.readValue(rs.getString("features_json"), PlanFeatures::class.java),
            pastDueGraceDays = rs.getInt("past_due_grace_days"),
            active = rs.getBoolean("active"),
        )

    private fun mapPlanPrice(rs: ResultSet): PlanPrice =
        PlanPrice(
            id = rs.getObject("id", UUID::class.java),
            planId = rs.getObject("plan_id", UUID::class.java),
            providerAccountId = rs.getObject("provider_account_id", UUID::class.java),
            provider = rs.getString("provider"),
            providerPriceId = rs.getString("provider_price_id"),
            currency = rs.getString("currency"),
            interval = BillingInterval.fromDb(rs.getString("interval")),
            intervalCount = rs.getInt("interval_count"),
            amountMinor = rs.getLong("amount_minor"),
            active = rs.getBoolean("active"),
        )

    private fun mapProviderAccount(rs: ResultSet): ProviderAccount =
        ProviderAccount(
            id = rs.getObject("id", UUID::class.java),
            provider = rs.getString("provider"),
            key = rs.getString("key"),
            displayName = rs.getString("display_name"),
            country = rs.getString("country"),
            secretRef = rs.getString("secret_ref"),
            active = rs.getBoolean("active"),
        )
}
