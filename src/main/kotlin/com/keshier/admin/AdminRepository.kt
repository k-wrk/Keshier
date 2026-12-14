package com.keshier.admin

import com.keshier.catalog.BillingInterval
import com.keshier.catalog.BillingModel
import com.keshier.catalog.Plan
import com.keshier.catalog.PlanFeatures
import com.keshier.catalog.PlanPrice
import com.keshier.catalog.Product
import com.keshier.catalog.ProviderAccount
import com.keshier.catalog.Segment
import com.keshier.common.ConflictException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import tools.jackson.databind.ObjectMapper
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

data class ApiClientRecord(
    val id: UUID,
    val productId: UUID,
    val name: String,
    val keyPrefix: String,
    val active: Boolean,
    val createdAt: Instant,
)

@Repository
class AdminRepository(
    private val jdbc: JdbcClient,
    private val objectMapper: ObjectMapper,
) {

    fun createProviderAccount(
        provider: String,
        key: String,
        displayName: String,
        country: String?,
        secretRef: String,
    ): ProviderAccount =
        try {
            jdbc.sql(
                """
                INSERT INTO provider_account (provider, key, display_name, country, secret_ref)
                VALUES (:provider, :key, :displayName, :country, :secretRef)
                RETURNING id, provider, key, display_name, country, secret_ref, active
                """.trimIndent()
            )
                .param("provider", provider.lowercase())
                .param("key", key)
                .param("displayName", displayName)
                .param("country", country?.uppercase())
                .param("secretRef", secretRef)
                .query { rs, _ -> mapProviderAccount(rs) }
                .single()
        } catch (_: DuplicateKeyException) {
            throw ConflictException(
                "provider_account_already_exists",
                "Provider account '$provider/$key' already exists",
            )
        }

    fun listProviderAccounts(): List<ProviderAccount> =
        jdbc.sql(
            """
            SELECT id, provider, key, display_name, country, secret_ref, active
            FROM provider_account
            ORDER BY provider, key
            """.trimIndent()
        )
            .query { rs, _ -> mapProviderAccount(rs) }
            .list()

    fun createProduct(key: String, name: String): Product =
        try {
            jdbc.sql(
                """
                INSERT INTO product (key, name)
                VALUES (:key, :name)
                RETURNING id, key, name, active, created_at, updated_at
                """.trimIndent()
            )
                .param("key", key)
                .param("name", name)
                .query { rs, _ -> mapProduct(rs) }
                .single()
        } catch (_: DuplicateKeyException) {
            throw ConflictException("product_already_exists", "Product '$key' already exists")
        }

    fun findProductByKey(key: String): Product? =
        jdbc.sql(
            """
            SELECT id, key, name, active, created_at, updated_at
            FROM product
            WHERE key = :key
            """.trimIndent()
        )
            .param("key", key)
            .query { rs, _ -> mapProduct(rs) }
            .optional()
            .orElse(null)

    fun listProducts(): List<Product> =
        jdbc.sql(
            """
            SELECT id, key, name, active, created_at, updated_at
            FROM product
            ORDER BY key
            """.trimIndent()
        )
            .query { rs, _ -> mapProduct(rs) }
            .list()

    fun createApiClient(
        productId: UUID,
        name: String,
        keyPrefix: String,
        keyHash: String,
    ): ApiClientRecord =
        jdbc.sql(
            """
            INSERT INTO api_client (product_id, name, key_prefix, key_hash)
            VALUES (:productId, :name, :keyPrefix, :keyHash)
            RETURNING id, product_id, name, key_prefix, active, created_at
            """.trimIndent()
        )
            .param("productId", productId)
            .param("name", name)
            .param("keyPrefix", keyPrefix)
            .param("keyHash", keyHash)
            .query { rs, _ -> mapApiClient(rs) }
            .single()

    fun listApiClients(productId: UUID): List<ApiClientRecord> =
        jdbc.sql(
            """
            SELECT id, product_id, name, key_prefix, active, created_at
            FROM api_client
            WHERE product_id = :productId
            ORDER BY created_at DESC
            """.trimIndent()
        )
            .param("productId", productId)
            .query { rs, _ -> mapApiClient(rs) }
            .list()

    fun revokeApiClient(productId: UUID, clientId: UUID): Boolean =
        jdbc.sql(
            """
            UPDATE api_client
            SET active = false, updated_at = now()
            WHERE id = :clientId AND product_id = :productId AND active = true
            """.trimIndent()
        )
            .param("clientId", clientId)
            .param("productId", productId)
            .update() > 0

    fun findPlanByProductAndKey(productId: UUID, planKey: String): Plan? =
        jdbc.sql(
            """
            SELECT id, product_id, key, name, segment, billing_model, group_key,
                   features::text AS features_json, past_due_grace_days, active
            FROM plan
            WHERE product_id = :productId AND key = :planKey
            """.trimIndent()
        )
            .param("productId", productId)
            .param("planKey", planKey)
            .query { rs, _ -> mapPlan(rs) }
            .optional()
            .orElse(null)

    fun listPlansByProduct(productId: UUID, includeInactive: Boolean): List<Plan> =
        jdbc.sql(
            """
            SELECT id, product_id, key, name, segment, billing_model, group_key,
                   features::text AS features_json, past_due_grace_days, active
            FROM plan
            WHERE product_id = :productId
              AND (:includeInactive = true OR active = true)
            ORDER BY key
            """.trimIndent()
        )
            .param("productId", productId)
            .param("includeInactive", includeInactive)
            .query { rs, _ -> mapPlan(rs) }
            .list()

    fun listPlanPrices(planId: UUID): List<PlanPrice> =
        jdbc.sql(
            """
            SELECT pp.id, pp.plan_id, pp.provider_account_id, pa.provider,
                   pp.provider_price_id, pp.currency, pp.interval, pp.interval_count,
                   pp.amount_minor, pp.active
            FROM plan_price pp
            JOIN provider_account pa ON pa.id = pp.provider_account_id
            WHERE pp.plan_id = :planId
            ORDER BY pp.active DESC, pp.currency, pp.interval, pp.amount_minor
            """.trimIndent()
        )
            .param("planId", planId)
            .query { rs, _ ->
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
            }
            .list()

    fun createPlan(
        productId: UUID,
        key: String,
        name: String,
        segment: Segment,
        billingModel: BillingModel,
        groupKey: String?,
        features: PlanFeatures,
        pastDueGraceDays: Int,
    ): Plan =
        try {
            jdbc.sql(
                """
                INSERT INTO plan (product_id, key, name, segment, billing_model, group_key, features, past_due_grace_days)
                VALUES (:productId, :key, :name, :segment, :billingModel, :groupKey, CAST(:features AS jsonb), :pastDueGraceDays)
                RETURNING id, product_id, key, name, segment, billing_model, group_key,
                          features::text AS features_json, past_due_grace_days, active
                """.trimIndent()
            )
                .param("productId", productId)
                .param("key", key)
                .param("name", name)
                .param("segment", segment.name)
                .param("billingModel", billingModel.dbValue)
                .param("groupKey", groupKey)
                .param("features", objectMapper.writeValueAsString(features))
                .param("pastDueGraceDays", pastDueGraceDays)
                .query { rs, _ -> mapPlan(rs) }
                .single()
        } catch (_: DuplicateKeyException) {
            throw ConflictException("plan_already_exists", "Plan '$key' already exists for this product")
        }

    fun createPlanPrice(
        planId: UUID,
        providerAccount: ProviderAccount,
        providerPriceId: String,
        currency: String,
        interval: BillingInterval,
        intervalCount: Int,
        amountMinor: Long,
    ): PlanPrice =
        try {
            jdbc.sql(
                """
                INSERT INTO plan_price (plan_id, provider_account_id, provider_price_id, currency, interval, interval_count, amount_minor)
                VALUES (:planId, :providerAccountId, :providerPriceId, :currency, :interval, :intervalCount, :amountMinor)
                RETURNING id, plan_id, provider_account_id, provider_price_id, currency, interval, interval_count, amount_minor, active
                """.trimIndent()
            )
                .param("planId", planId)
                .param("providerAccountId", providerAccount.id)
                .param("providerPriceId", providerPriceId)
                .param("currency", currency.uppercase())
                .param("interval", interval.dbValue)
                .param("intervalCount", intervalCount)
                .param("amountMinor", amountMinor)
                .query { rs, _ ->
                    PlanPrice(
                        id = rs.getObject("id", UUID::class.java),
                        planId = rs.getObject("plan_id", UUID::class.java),
                        providerAccountId = rs.getObject("provider_account_id", UUID::class.java),
                        provider = providerAccount.provider,
                        providerPriceId = rs.getString("provider_price_id"),
                        currency = rs.getString("currency"),
                        interval = BillingInterval.fromDb(rs.getString("interval")),
                        intervalCount = rs.getInt("interval_count"),
                        amountMinor = rs.getLong("amount_minor"),
                        active = rs.getBoolean("active"),
                    )
                }
                .single()
        } catch (_: DuplicateKeyException) {
            throw ConflictException(
                "plan_price_already_exists",
                "Price '$providerPriceId' already exists for provider account '${providerAccount.provider}/${providerAccount.key}'",
            )
        }

    fun updateProviderAccount(
        id: UUID,
        displayName: String?,
        country: String?,
        secretRef: String?,
        active: Boolean?,
    ): ProviderAccount? =
        jdbc.sql(
            """
            UPDATE provider_account
            SET display_name = COALESCE(:displayName, display_name),
                country      = COALESCE(:country, country),
                secret_ref   = COALESCE(:secretRef, secret_ref),
                active       = COALESCE(:active, active),
                updated_at   = now()
            WHERE id = :id
            RETURNING id, provider, key, display_name, country, secret_ref, active
            """.trimIndent()
        )
            .param("id", id)
            .param("displayName", displayName)
            .param("country", country?.uppercase())
            .param("secretRef", secretRef)
            .param("active", active)
            .query { rs, _ -> mapProviderAccount(rs) }
            .optional()
            .orElse(null)

    fun updateProduct(key: String, name: String?, active: Boolean?): Product? =
        jdbc.sql(
            """
            UPDATE product
            SET name       = COALESCE(:name, name),
                active     = COALESCE(:active, active),
                updated_at = now()
            WHERE key = :key
            RETURNING id, key, name, active, created_at, updated_at
            """.trimIndent()
        )
            .param("key", key)
            .param("name", name)
            .param("active", active)
            .query { rs, _ -> mapProduct(rs) }
            .optional()
            .orElse(null)

    fun updatePlan(
        productId: UUID,
        planKey: String,
        name: String?,
        features: PlanFeatures?,
        pastDueGraceDays: Int?,
        active: Boolean?,
    ): Plan? =
        jdbc.sql(
            """
            UPDATE plan
            SET name                = COALESCE(:name, name),
                features            = COALESCE(CAST(:features AS jsonb), features),
                past_due_grace_days = COALESCE(:pastDueGraceDays, past_due_grace_days),
                active              = COALESCE(:active, active),
                updated_at          = now()
            WHERE product_id = :productId AND key = :planKey
            RETURNING id, product_id, key, name, segment, billing_model, group_key,
                      features::text AS features_json, past_due_grace_days, active
            """.trimIndent()
        )
            .param("productId", productId)
            .param("planKey", planKey)
            .param("name", name)
            .param("features", features?.let { objectMapper.writeValueAsString(it) })
            .param("pastDueGraceDays", pastDueGraceDays)
            .param("active", active)
            .query { rs, _ -> mapPlan(rs) }
            .optional()
            .orElse(null)

    fun updatePlanPrice(
        planId: UUID,
        priceId: UUID,
        providerPriceId: String? = null,
        currency: String? = null,
        interval: BillingInterval? = null,
        intervalCount: Int? = null,
        amountMinor: Long? = null,
        active: Boolean? = null,
    ): PlanPrice? =
        try {
            jdbc.sql(
                """
                UPDATE plan_price pp
                SET provider_price_id = COALESCE(:providerPriceId, pp.provider_price_id),
                    currency          = COALESCE(:currency, pp.currency),
                    interval          = COALESCE(:interval, pp.interval),
                    interval_count    = COALESCE(:intervalCount, pp.interval_count),
                    amount_minor      = COALESCE(:amountMinor, pp.amount_minor),
                    active            = COALESCE(:active, pp.active),
                    updated_at        = now()
                FROM provider_account pa
                WHERE pp.id = :priceId
                  AND pp.plan_id = :planId
                  AND pa.id = pp.provider_account_id
                RETURNING pp.id, pp.plan_id, pp.provider_account_id, pa.provider,
                          pp.provider_price_id, pp.currency, pp.interval, pp.interval_count,
                          pp.amount_minor, pp.active
                """.trimIndent()
            )
                .param("planId", planId)
                .param("priceId", priceId)
                .param("providerPriceId", providerPriceId)
                .param("currency", currency?.uppercase())
                .param("interval", interval?.dbValue)
                .param("intervalCount", intervalCount)
                .param("amountMinor", amountMinor)
                .param("active", active)
                .query { rs, _ ->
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
                }
                .optional()
                .orElse(null)
        } catch (_: DuplicateKeyException) {
            throw ConflictException(
                "plan_price_already_exists",
                "Price '$providerPriceId' already exists for this provider account",
            )
        }

    fun deletePlanPrice(planId: UUID, priceId: UUID): Boolean =
        try {
            jdbc.sql(
                """
                DELETE FROM plan_price
                WHERE id = :priceId AND plan_id = :planId
                """.trimIndent()
            )
                .param("priceId", priceId)
                .param("planId", planId)
                .update() > 0
        } catch (_: DataIntegrityViolationException) {
            throw ConflictException(
                "plan_price_in_use",
                "Cannot delete price because it is referenced by existing subscriptions. Deactivate it instead.",
            )
        }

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

    private fun mapProduct(rs: ResultSet): Product =
        Product(
            id = rs.getObject("id", UUID::class.java),
            key = rs.getString("key"),
            name = rs.getString("name"),
            active = rs.getBoolean("active"),
            createdAt = rs.getTimestamp("created_at").toInstant(),
            updatedAt = rs.getTimestamp("updated_at").toInstant(),
        )

    private fun mapApiClient(rs: ResultSet): ApiClientRecord =
        ApiClientRecord(
            id = rs.getObject("id", UUID::class.java),
            productId = rs.getObject("product_id", UUID::class.java),
            name = rs.getString("name"),
            keyPrefix = rs.getString("key_prefix"),
            active = rs.getBoolean("active"),
            createdAt = rs.getTimestamp("created_at").toInstant(),
        )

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
}
