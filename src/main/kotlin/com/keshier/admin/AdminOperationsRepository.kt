package com.keshier.admin

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

data class AdminOverviewResponse(
    val productsTotal: Long,
    val productsActive: Long,
    val plansActive: Long,
    val providerAccountsActive: Long,
    val customersTotal: Long,
    val subscriptionsByStatus: Map<String, Long>,
    val webhooksByStatus: Map<String, Long>,
    val oldestPendingWebhookAgeSeconds: Double,
)

data class AdminCustomerSummary(
    val id: String,
    val email: String,
    val name: String?,
    val taxId: String?,
    val country: String?,
    val activeSubscriptions: Long,
    val createdAt: Instant,
)

data class AdminCustomerProviderRef(
    val providerAccountId: UUID,
    val provider: String,
    val providerAccountKey: String,
    val providerCustomerId: String,
    val createdAt: Instant,
)

data class AdminSubscriptionItem(
    val id: UUID,
    val customerId: String,
    val customerEmail: String,
    val productKey: String,
    val productName: String,
    val planKey: String,
    val planName: String,
    val provider: String,
    val providerAccountKey: String,
    val providerRef: String,
    val status: String,
    val quantity: Int,
    val collectionMethod: String,
    val currency: String,
    val interval: String,
    val intervalCount: Int,
    val amountMinor: Long,
    val currentPeriodStart: Instant?,
    val currentPeriodEnd: Instant?,
    val trialEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
    val canceledAt: Instant?,
    val endedAt: Instant?,
    val updatedAt: Instant,
)

data class AdminCustomerDetailResponse(
    val id: String,
    val email: String,
    val name: String?,
    val taxId: String?,
    val country: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val providerRefs: List<AdminCustomerProviderRef>,
    val subscriptions: List<AdminSubscriptionItem>,
)

data class AdminWebhookSummary(
    val id: Long,
    val providerAccountId: UUID,
    val provider: String,
    val providerAccountKey: String,
    val eventId: String,
    val eventType: String,
    val kind: String,
    val resourceRef: String?,
    val status: String,
    val attempts: Int,
    val lastError: String?,
    val providerCreatedAt: Instant,
    val receivedAt: Instant,
    val processedAt: Instant?,
    val nextAttemptAt: Instant,
)

data class AdminWebhookDetailResponse(
    val id: Long,
    val providerAccountId: UUID,
    val provider: String,
    val providerAccountKey: String,
    val eventId: String,
    val eventType: String,
    val kind: String,
    val resourceRef: String?,
    val status: String,
    val attempts: Int,
    val lastError: String?,
    val payloadJson: String?,
    val providerCreatedAt: Instant,
    val receivedAt: Instant,
    val processedAt: Instant?,
    val nextAttemptAt: Instant,
)

data class PagedResult<T>(
    val items: List<T>,
    val total: Long,
    val limit: Int,
    val offset: Int,
)

@Repository
class AdminOperationsRepository(private val jdbc: JdbcClient) {

    fun getOverview(): AdminOverviewResponse {
        val productsTotal = count("SELECT count(*) FROM product")
        val productsActive = count("SELECT count(*) FROM product WHERE active = true")
        val plansActive = count("SELECT count(*) FROM plan WHERE active = true")
        val providerAccountsActive = count("SELECT count(*) FROM provider_account WHERE active = true")
        val customersTotal = count("SELECT count(*) FROM customer")

        val subsByStatus = linkedMapOf<String, Long>()
        jdbc.sql("SELECT status, count(*) AS cnt FROM subscription GROUP BY status ORDER BY status")
            .query { rs, _ -> rs.getString("status") to rs.getLong("cnt") }
            .list()
            .forEach { (k, v) -> subsByStatus[k] = v }

        val webhooksByStatus = linkedMapOf<String, Long>()
        jdbc.sql("SELECT status, count(*) AS cnt FROM webhook_event GROUP BY status ORDER BY status")
            .query { rs, _ -> rs.getString("status") to rs.getLong("cnt") }
            .list()
            .forEach { (k, v) -> webhooksByStatus[k] = v }

        val oldestPending = jdbc.sql(
            """
            SELECT COALESCE(EXTRACT(EPOCH FROM (now() - min(received_at))), 0)
            FROM webhook_event
            WHERE status = 'received'
            """.trimIndent()
        ).query(Double::class.java).single()

        return AdminOverviewResponse(
            productsTotal = productsTotal,
            productsActive = productsActive,
            plansActive = plansActive,
            providerAccountsActive = providerAccountsActive,
            customersTotal = customersTotal,
            subscriptionsByStatus = subsByStatus,
            webhooksByStatus = webhooksByStatus,
            oldestPendingWebhookAgeSeconds = oldestPending,
        )
    }

    fun listCustomers(query: String?, limit: Int, offset: Int): PagedResult<AdminCustomerSummary> {
        val trimmed = query?.trim()?.takeIf { it.isNotEmpty() }
        val whereClause = if (trimmed != null) {
            "WHERE c.id ILIKE :q OR c.email ILIKE :q OR COALESCE(c.name, '') ILIKE :q"
        } else {
            ""
        }

        val countSql = "SELECT count(*) FROM customer c $whereClause"
        val total = jdbc.sql(countSql).apply {
            if (trimmed != null) param("q", "%$trimmed%")
        }.query(Long::class.java).single()

        val listSql = """
            SELECT c.id, c.email, c.name, c.tax_id, c.country, c.created_at,
                   (SELECT count(*) FROM subscription s
                    WHERE s.customer_id = c.id
                      AND s.status IN ('active', 'trialing', 'past_due', 'paused')) AS active_subscriptions
            FROM customer c
            $whereClause
            ORDER BY c.created_at DESC
            LIMIT :limit OFFSET :offset
        """.trimIndent()

        val items = jdbc.sql(listSql).apply {
            if (trimmed != null) param("q", "%$trimmed%")
            param("limit", limit)
            param("offset", offset)
        }.query { rs, _ ->
            AdminCustomerSummary(
                id = rs.getString("id"),
                email = rs.getString("email"),
                name = rs.getString("name"),
                taxId = rs.getString("tax_id"),
                country = rs.getString("country"),
                activeSubscriptions = rs.getLong("active_subscriptions"),
                createdAt = rs.getTimestamp("created_at").toInstant(),
            )
        }.list()

        return PagedResult(items = items, total = total, limit = limit, offset = offset)
    }

    fun getCustomerDetail(customerId: String): AdminCustomerDetailResponse? {
        val base = jdbc.sql(
            """
            SELECT id, email, name, tax_id, country, created_at, updated_at
            FROM customer
            WHERE id = :customerId
            """.trimIndent()
        )
            .param("customerId", customerId)
            .query { rs, _ ->
                mapOf(
                    "id" to rs.getString("id"),
                    "email" to rs.getString("email"),
                    "name" to rs.getString("name"),
                    "taxId" to rs.getString("tax_id"),
                    "country" to rs.getString("country"),
                    "createdAt" to rs.getTimestamp("created_at").toInstant(),
                    "updatedAt" to rs.getTimestamp("updated_at").toInstant(),
                )
            }
            .optional()
            .orElse(null) ?: return null

        val refs = jdbc.sql(
            """
            SELECT r.provider_account_id, pa.provider, pa.key AS provider_account_key,
                   r.provider_customer_id, r.created_at
            FROM customer_provider_ref r
            JOIN provider_account pa ON pa.id = r.provider_account_id
            WHERE r.customer_id = :customerId
            ORDER BY r.created_at DESC
            """.trimIndent()
        )
            .param("customerId", customerId)
            .query { rs, _ ->
                AdminCustomerProviderRef(
                    providerAccountId = rs.getObject("provider_account_id", UUID::class.java),
                    provider = rs.getString("provider"),
                    providerAccountKey = rs.getString("provider_account_key"),
                    providerCustomerId = rs.getString("provider_customer_id"),
                    createdAt = rs.getTimestamp("created_at").toInstant(),
                )
            }
            .list()

        val subs = listSubscriptions(
            productKey = null,
            status = null,
            customerId = customerId,
            limit = 100,
            offset = 0,
        ).items

        return AdminCustomerDetailResponse(
            id = base["id"] as String,
            email = base["email"] as String,
            name = base["name"] as String?,
            taxId = base["taxId"] as String?,
            country = base["country"] as String?,
            createdAt = base["createdAt"] as Instant,
            updatedAt = base["updatedAt"] as Instant,
            providerRefs = refs,
            subscriptions = subs,
        )
    }

    fun listSubscriptions(
        productKey: String?,
        status: String?,
        customerId: String?,
        limit: Int,
        offset: Int,
    ): PagedResult<AdminSubscriptionItem> {
        val conditions = mutableListOf<String>()
        val params = mutableMapOf<String, Any>()

        productKey?.trim()?.takeIf { it.isNotEmpty() }?.let {
            conditions.add("pr.key = :productKey")
            params["productKey"] = it
        }
        status?.trim()?.takeIf { it.isNotEmpty() }?.let {
            conditions.add("s.status = :status")
            params["status"] = it.lowercase()
        }
        customerId?.trim()?.takeIf { it.isNotEmpty() }?.let {
            conditions.add("s.customer_id = :customerId")
            params["customerId"] = it
        }

        val whereClause = if (conditions.isEmpty()) "" else "WHERE " + conditions.joinToString(" AND ")

        val fromClause = """
            FROM subscription s
            JOIN customer c ON c.id = s.customer_id
            JOIN plan pl ON pl.id = s.plan_id
            JOIN product pr ON pr.id = pl.product_id
            JOIN plan_price pp ON pp.id = s.plan_price_id
            JOIN provider_account pa ON pa.id = s.provider_account_id
        """.trimIndent()

        val total = jdbc.sql("SELECT count(*) $fromClause $whereClause").apply {
            params.forEach { (k, v) -> param(k, v) }
        }.query(Long::class.java).single()

        val items = jdbc.sql(
            """
            SELECT s.id, s.customer_id, c.email AS customer_email,
                   pr.key AS product_key, pr.name AS product_name,
                   pl.key AS plan_key, pl.name AS plan_name,
                   pa.provider, pa.key AS provider_account_key, s.provider_ref,
                   s.status, s.quantity, s.collection_method,
                   pp.currency, pp.interval, pp.interval_count, pp.amount_minor,
                   s.current_period_start, s.current_period_end, s.trial_end,
                   s.cancel_at_period_end, s.canceled_at, s.ended_at, s.updated_at
            $fromClause
            $whereClause
            ORDER BY s.updated_at DESC
            LIMIT :limit OFFSET :offset
            """.trimIndent()
        ).apply {
            params.forEach { (k, v) -> param(k, v) }
            param("limit", limit)
            param("offset", offset)
        }.query { rs, _ -> mapSubscriptionItem(rs) }.list()

        return PagedResult(items = items, total = total, limit = limit, offset = offset)
    }

    fun listWebhooks(
        status: String?,
        providerAccountId: UUID?,
        limit: Int,
        offset: Int,
    ): PagedResult<AdminWebhookSummary> {
        val conditions = mutableListOf<String>()
        val params = mutableMapOf<String, Any>()

        status?.trim()?.takeIf { it.isNotEmpty() }?.let {
            conditions.add("w.status = :status")
            params["status"] = it.lowercase()
        }
        providerAccountId?.let {
            conditions.add("w.provider_account_id = :providerAccountId")
            params["providerAccountId"] = it
        }

        val whereClause = if (conditions.isEmpty()) "" else "WHERE " + conditions.joinToString(" AND ")

        val total = jdbc.sql("SELECT count(*) FROM webhook_event w $whereClause").apply {
            params.forEach { (k, v) -> param(k, v) }
        }.query(Long::class.java).single()

        val items = jdbc.sql(
            """
            SELECT w.id, w.provider_account_id, pa.provider, pa.key AS provider_account_key,
                   w.event_id, w.event_type, w.kind, w.resource_ref,
                   w.status, w.attempts, w.last_error,
                   w.provider_created_at, w.received_at, w.processed_at, w.next_attempt_at
            FROM webhook_event w
            JOIN provider_account pa ON pa.id = w.provider_account_id
            $whereClause
            ORDER BY w.received_at DESC, w.id DESC
            LIMIT :limit OFFSET :offset
            """.trimIndent()
        ).apply {
            params.forEach { (k, v) -> param(k, v) }
            param("limit", limit)
            param("offset", offset)
        }.query { rs, _ ->
            AdminWebhookSummary(
                id = rs.getLong("id"),
                providerAccountId = rs.getObject("provider_account_id", UUID::class.java),
                provider = rs.getString("provider"),
                providerAccountKey = rs.getString("provider_account_key"),
                eventId = rs.getString("event_id"),
                eventType = rs.getString("event_type"),
                kind = rs.getString("kind"),
                resourceRef = rs.getString("resource_ref"),
                status = rs.getString("status"),
                attempts = rs.getInt("attempts"),
                lastError = rs.getString("last_error"),
                providerCreatedAt = rs.getTimestamp("provider_created_at").toInstant(),
                receivedAt = rs.getTimestamp("received_at").toInstant(),
                processedAt = rs.getTimestamp("processed_at")?.toInstant(),
                nextAttemptAt = rs.getTimestamp("next_attempt_at").toInstant(),
            )
        }.list()

        return PagedResult(items = items, total = total, limit = limit, offset = offset)
    }

    fun getWebhookDetail(id: Long): AdminWebhookDetailResponse? =
        jdbc.sql(
            """
            SELECT w.id, w.provider_account_id, pa.provider, pa.key AS provider_account_key,
                   w.event_id, w.event_type, w.kind, w.resource_ref,
                   w.status, w.attempts, w.last_error, w.payload::text AS payload_json,
                   w.provider_created_at, w.received_at, w.processed_at, w.next_attempt_at
            FROM webhook_event w
            JOIN provider_account pa ON pa.id = w.provider_account_id
            WHERE w.id = :id
            """.trimIndent()
        )
            .param("id", id)
            .query { rs, _ ->
                AdminWebhookDetailResponse(
                    id = rs.getLong("id"),
                    providerAccountId = rs.getObject("provider_account_id", UUID::class.java),
                    provider = rs.getString("provider"),
                    providerAccountKey = rs.getString("provider_account_key"),
                    eventId = rs.getString("event_id"),
                    eventType = rs.getString("event_type"),
                    kind = rs.getString("kind"),
                    resourceRef = rs.getString("resource_ref"),
                    status = rs.getString("status"),
                    attempts = rs.getInt("attempts"),
                    lastError = rs.getString("last_error"),
                    payloadJson = rs.getString("payload_json"),
                    providerCreatedAt = rs.getTimestamp("provider_created_at").toInstant(),
                    receivedAt = rs.getTimestamp("received_at").toInstant(),
                    processedAt = rs.getTimestamp("processed_at")?.toInstant(),
                    nextAttemptAt = rs.getTimestamp("next_attempt_at").toInstant(),
                )
            }
            .optional()
            .orElse(null)

    fun retryWebhook(id: Long): Boolean =
        jdbc.sql(
            """
            UPDATE webhook_event
            SET status = 'received',
                attempts = 0,
                next_attempt_at = now(),
                last_error = NULL,
                processed_at = NULL
            WHERE id = :id
              AND status IN ('failed', 'ignored')
            """.trimIndent()
        )
            .param("id", id)
            .update() > 0

    private fun count(sql: String): Long =
        jdbc.sql(sql).query(Long::class.java).single()

    private fun mapSubscriptionItem(rs: ResultSet): AdminSubscriptionItem =
        AdminSubscriptionItem(
            id = rs.getObject("id", UUID::class.java),
            customerId = rs.getString("customer_id"),
            customerEmail = rs.getString("customer_email"),
            productKey = rs.getString("product_key"),
            productName = rs.getString("product_name"),
            planKey = rs.getString("plan_key"),
            planName = rs.getString("plan_name"),
            provider = rs.getString("provider"),
            providerAccountKey = rs.getString("provider_account_key"),
            providerRef = rs.getString("provider_ref"),
            status = rs.getString("status"),
            quantity = rs.getInt("quantity"),
            collectionMethod = rs.getString("collection_method"),
            currency = rs.getString("currency"),
            interval = rs.getString("interval"),
            intervalCount = rs.getInt("interval_count"),
            amountMinor = rs.getLong("amount_minor"),
            currentPeriodStart = rs.getTimestamp("current_period_start")?.toInstant(),
            currentPeriodEnd = rs.getTimestamp("current_period_end")?.toInstant(),
            trialEnd = rs.getTimestamp("trial_end")?.toInstant(),
            cancelAtPeriodEnd = rs.getBoolean("cancel_at_period_end"),
            canceledAt = rs.getTimestamp("canceled_at")?.toInstant(),
            endedAt = rs.getTimestamp("ended_at")?.toInstant(),
            updatedAt = rs.getTimestamp("updated_at").toInstant(),
        )
}
