package com.keshier.admin

import com.keshier.ingest.WebhookRetentionService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import tools.jackson.databind.ObjectMapper
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AdminApiIntegrationTest {

    companion object {
        @Container
        @ServiceConnection
        val postgres = PostgreSQLContainer("postgres:17-alpine")

        private const val ADMIN_KEY = "ksh_admin_test_super_secret"

        @DynamicPropertySource
        @JvmStatic
        fun configureProperties(registry: DynamicPropertyRegistry) {
            registry.add("keshier.admin-api-key") { ADMIN_KEY }
            registry.add("keshier.worker.enabled") { "false" }
            registry.add("keshier.reconcile.enabled") { "false" }
        }
    }

    @Autowired
    lateinit var mockMvc: MockMvc

    @Autowired
    lateinit var jdbc: JdbcClient

    @Autowired
    lateinit var objectMapper: ObjectMapper

    @Autowired
    lateinit var retentionService: WebhookRetentionService

    @BeforeEach
    fun cleanDatabase() {
        jdbc.sql(
            """
            TRUNCATE webhook_event, subscription, customer_provider_ref, customer,
                     idempotency_key, api_client, plan_price, plan, provider_account, product CASCADE
            """.trimIndent()
        ).update()
    }

    @Test
    fun `full bootstrap flow via admin API without SQL`() {
        // Unauthenticated request to admin API returns 401
        mockMvc.get("/v1/admin/products")
            .andExpect { status { isUnauthorized() } }

        // 1. Create provider account
        mockMvc.post("/v1/admin/provider-accounts") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """
                {
                  "provider": "stripe",
                  "key": "main",
                  "displayName": "Stripe Main",
                  "country": "US",
                  "secretRef": "STRIPE_MAIN"
                }
            """.trimIndent()
        }.andExpect {
            status { isCreated() }
            jsonPath("$.provider") { value("stripe") }
            jsonPath("$.key") { value("main") }
            jsonPath("$.secretRef") { value("STRIPE_MAIN") }
        }

        // Duplicate provider account returns 409 Conflict
        mockMvc.post("/v1/admin/provider-accounts") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """
                {
                  "provider": "stripe",
                  "key": "main",
                  "displayName": "Stripe Main",
                  "secretRef": "STRIPE_MAIN"
                }
            """.trimIndent()
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("provider_account_already_exists") }
        }

        // 2. Create product
        mockMvc.post("/v1/admin/products") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"key": "acme-app", "name": "Acme App"}"""
        }.andExpect {
            status { isCreated() }
            jsonPath("$.key") { value("acme-app") }
        }

        // 3. Create API client -> returns generated raw apiKey once
        val clientJson = mockMvc.post("/v1/admin/products/acme-app/api-clients") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"name": "Acme Backend"}"""
        }.andExpect {
            status { isCreated() }
            jsonPath("$.productKey") { value("acme-app") }
            jsonPath("$.apiKey") { isNotEmpty() }
        }.andReturn().response.contentAsString

        val clientNode = objectMapper.readTree(clientJson)
        val productApiKey = clientNode.path("apiKey").asString()
        val clientId = clientNode.path("id").asString()
        assertTrue(productApiKey.startsWith("ksh_"))

        // Listing API clients never exposes apiKey
        mockMvc.get("/v1/admin/products/acme-app/api-clients") {
            header("Authorization", "Bearer $ADMIN_KEY")
        }.andExpect {
            status { isOk() }
            jsonPath("$.apiClients[0].apiKey") { doesNotExist() }
            jsonPath("$.apiClients[0].keyPrefix") { value(productApiKey.take(12)) }
        }

        // Product API key cannot access /v1/admin/** (403 Forbidden)
        mockMvc.get("/v1/admin/products") {
            header("Authorization", "Bearer $productApiKey")
        }.andExpect {
            status { isForbidden() }
        }

        // Admin API key cannot access product /v1/products/** endpoints (403 Forbidden)
        mockMvc.get("/v1/products/acme-app/plans") {
            header("Authorization", "Bearer $ADMIN_KEY")
        }.andExpect {
            status { isForbidden() }
        }

        // 4. Create plan
        mockMvc.post("/v1/admin/products/acme-app/plans") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """
                {
                  "key": "pro",
                  "name": "Pro Plan",
                  "segment": "B2C",
                  "billingModel": "flat",
                  "features": {
                    "flags": { "export_hd": true },
                    "limits": { "extra_projects": { "value": 10, "merge": "sum" } }
                  },
                  "pastDueGraceDays": 7
                }
            """.trimIndent()
        }.andExpect {
            status { isCreated() }
            jsonPath("$.key") { value("pro") }
            jsonPath("$.pastDueGraceDays") { value(7) }
        }

        // 5. Create plan price
        mockMvc.post("/v1/admin/products/acme-app/plans/pro/prices") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """
                {
                  "provider": "stripe",
                  "providerAccountKey": "main",
                  "providerPriceId": "price_test_123",
                  "currency": "USD",
                  "interval": "month",
                  "intervalCount": 1,
                  "amountMinor": 1990
                }
            """.trimIndent()
        }.andExpect {
            status { isCreated() }
            jsonPath("$.providerPriceId") { value("price_test_123") }
            jsonPath("$.amountMinor") { value(1990) }
        }

        // 6. Product backend uses the newly generated API key immediately
        mockMvc.get("/v1/products/acme-app/plans") {
            header("Authorization", "Bearer $productApiKey")
        }.andExpect {
            status { isOk() }
            jsonPath("$.plans[0].key") { value("pro") }
            jsonPath("$.plans[0].prices[0].amountMinor") { value(1990) }
            jsonPath("$.plans[0].prices[0].provider") { value("stripe") }
        }

        // 7. Revoke API client -> key stops working (401)
        mockMvc.delete("/v1/admin/products/acme-app/api-clients/$clientId") {
            header("Authorization", "Bearer $ADMIN_KEY")
        }.andExpect {
            status { isNoContent() }
        }

        mockMvc.get("/v1/products/acme-app/plans") {
            header("Authorization", "Bearer $productApiKey")
        }.andExpect {
            status { isUnauthorized() }
        }
    }

    @Test
    fun `production readiness - admin PATCH, idempotency key, openapi, metrics, and LGPD retention`() {
        // Bootstrap provider account, product, API client, plan, price
        val accountJson = mockMvc.post("/v1/admin/provider-accounts") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"provider":"stripe","key":"main","displayName":"Stripe","secretRef":"STRIPE_MAIN"}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val accountId = UUID.fromString(objectMapper.readTree(accountJson).path("id").asString())

        mockMvc.post("/v1/admin/products") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"key":"acme","name":"Acme"}"""
        }.andExpect { status { isCreated() } }

        val clientJson = mockMvc.post("/v1/admin/products/acme/api-clients") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"name":"Backend"}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val productKey = objectMapper.readTree(clientJson).path("apiKey").asString()

        mockMvc.post("/v1/admin/products/acme/plans") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"key":"pro","name":"Pro","segment":"B2C","billingModel":"flat","pastDueGraceDays":3}"""
        }.andExpect { status { isCreated() } }

        val priceJson = mockMvc.post("/v1/admin/products/acme/plans/pro/prices") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"provider":"stripe","providerAccountKey":"main","providerPriceId":"price_1","currency":"USD","interval":"month","amountMinor":1000}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val priceId = objectMapper.readTree(priceJson).path("id").asString()

        // Admin PATCH: update plan name & deactivate price
        mockMvc.patch("/v1/admin/products/acme/plans/pro") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"name":"Pro Plus","pastDueGraceDays":7}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.name") { value("Pro Plus") }
            jsonPath("$.pastDueGraceDays") { value(7) }
        }

        mockMvc.patch("/v1/admin/products/acme/plans/pro/prices/$priceId") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"active":false}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.active") { value(false) }
        }

        // Idempotency-Key: first call creates customer, second call replays with header
        val firstResp = mockMvc.post("/v1/customers") {
            header("Authorization", "Bearer $productKey")
            header("Idempotency-Key", "req-001")
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":"idem@example.com","name":"Idem User"}"""
        }.andExpect {
            status { isOk() }
            header { doesNotExist("Idempotency-Replayed") }
        }.andReturn().response.contentAsString

        val replayedResp = mockMvc.post("/v1/customers") {
            header("Authorization", "Bearer $productKey")
            header("Idempotency-Key", "req-001")
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":"idem@example.com","name":"Idem User"}"""
        }.andExpect {
            status { isOk() }
            header { string("Idempotency-Replayed", "true") }
        }.andReturn().response.contentAsString
        assertEquals(firstResp, replayedResp)

        // Reusing same Idempotency-Key with different payload returns 409 Conflict
        mockMvc.post("/v1/customers") {
            header("Authorization", "Bearer $productKey")
            header("Idempotency-Key", "req-001")
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":"other@example.com","name":"Other"}"""
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("idempotency_key_reused") }
        }

        // OpenAPI 3 spec is publicly accessible
        mockMvc.get("/v3/api-docs")
            .andExpect {
                status { isOk() }
                jsonPath("$.info.title") { value("Keshier Billing API") }
            }

        // Prometheus metrics expose Keshier webhook gauges
        val metrics = mockMvc.get("/actuator/prometheus")
            .andExpect { status { isOk() } }
            .andReturn().response.contentAsString
        assertTrue(metrics.contains("keshier_webhooks_pending"))
        assertTrue(metrics.contains("keshier_webhooks_failed"))

        // LGPD retention purges payloads older than retention window while keeping recent ones
        val oldTime = Instant.now().minus(90, ChronoUnit.DAYS)
        val recentTime = Instant.now().minus(5, ChronoUnit.DAYS)
        jdbc.sql(
            """
            INSERT INTO webhook_event (provider_account_id, event_id, event_type, kind, payload, provider_created_at, status, processed_at)
            VALUES (:acc, 'evt_old', 'invoice.paid', 'SUBSCRIPTION_CHANGED', '{"pii":true}'::jsonb, :old, 'processed', :old),
                   (:acc, 'evt_new', 'invoice.paid', 'SUBSCRIPTION_CHANGED', '{"pii":true}'::jsonb, :recent, 'processed', :recent)
            """.trimIndent()
        )
            .param("acc", accountId)
            .param("old", Timestamp.from(oldTime))
            .param("recent", Timestamp.from(recentTime))
            .update()

        val report = retentionService.purgeExpired()
        assertEquals(1, report.purgedWebhookPayloads)
    }

    @Test
    fun `admin can edit plan price fields and delete unused prices`() {
        val accountJson = mockMvc.post("/v1/admin/provider-accounts") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"provider":"stripe","key":"main","displayName":"Stripe","secretRef":"STRIPE_MAIN"}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val accountId = UUID.fromString(objectMapper.readTree(accountJson).path("id").asString())

        mockMvc.post("/v1/admin/products") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"key":"acme","name":"Acme"}"""
        }.andExpect { status { isCreated() } }

        val planJson = mockMvc.post("/v1/admin/products/acme/plans") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"key":"pro","name":"Pro","segment":"B2C","billingModel":"flat"}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val planId = UUID.fromString(objectMapper.readTree(planJson).path("id").asString())

        val priceJson = mockMvc.post("/v1/admin/products/acme/plans/pro/prices") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"provider":"stripe","providerAccountKey":"main","providerPriceId":"price_wrong","currency":"BRL","interval":"month","intervalCount":1,"amountMinor":19900}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val priceId = UUID.fromString(objectMapper.readTree(priceJson).path("id").asString())

        // Edit interval from month -> year and update providerPriceId/amount/currency
        mockMvc.patch("/v1/admin/products/acme/plans/pro/prices/$priceId") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"providerPriceId":"price_annual_1","currency":"usd","interval":"year","intervalCount":1,"amountMinor":19990}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.providerPriceId") { value("price_annual_1") }
            jsonPath("$.currency") { value("USD") }
            jsonPath("$.interval") { value("year") }
            jsonPath("$.intervalCount") { value(1) }
            jsonPath("$.amountMinor") { value(19990) }
        }

        // Delete unused price -> 204 No Content
        mockMvc.delete("/v1/admin/products/acme/plans/pro/prices/$priceId") {
            header("Authorization", "Bearer $ADMIN_KEY")
        }.andExpect {
            status { isNoContent() }
        }

        // Deleting again -> 404 Not Found
        mockMvc.delete("/v1/admin/products/acme/plans/pro/prices/$priceId") {
            header("Authorization", "Bearer $ADMIN_KEY")
        }.andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("plan_price_not_found") }
        }

        // Re-create with the same providerPriceId succeeds now that the old price was deleted
        val recreatedJson = mockMvc.post("/v1/admin/products/acme/plans/pro/prices") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"provider":"stripe","providerAccountKey":"main","providerPriceId":"price_annual_1","currency":"BRL","interval":"year","intervalCount":1,"amountMinor":19900}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val recreatedPriceId = UUID.fromString(objectMapper.readTree(recreatedJson).path("id").asString())

        // Link a subscription to the price -> DELETE must fail with 409 plan_price_in_use
        val customerId = "01ARZ3NDEKTSV4RRFFQ69G5FAV"
        jdbc.sql("INSERT INTO customer (id, email) VALUES (:id, 'sub@example.com')")
            .param("id", customerId)
            .update()
        jdbc.sql(
            """
            INSERT INTO subscription (customer_id, plan_id, plan_price_id, provider_account_id, provider_ref, status, source_event_at)
            VALUES (:customerId, :planId, :priceId, :accountId, 'sub_123', 'active', now())
            """.trimIndent()
        )
            .param("customerId", customerId)
            .param("planId", planId)
            .param("priceId", recreatedPriceId)
            .param("accountId", accountId)
            .update()

        mockMvc.delete("/v1/admin/products/acme/plans/pro/prices/$recreatedPriceId") {
            header("Authorization", "Bearer $ADMIN_KEY")
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("plan_price_in_use") }
        }
    }
}
