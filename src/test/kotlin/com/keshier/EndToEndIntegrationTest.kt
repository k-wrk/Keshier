package com.keshier

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig
import com.keshier.ingest.WebhookWorker
import com.keshier.providers.stripe.StripeProviderWireMockTest
import com.keshier.reconcile.ReconcileService
import com.keshier.security.ApiKeyHasher
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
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
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class EndToEndIntegrationTest {

    companion object {
        @Container
        @ServiceConnection
        val postgres = PostgreSQLContainer("postgres:17-alpine")

        private val wireMock = WireMockServer(wireMockConfig().dynamicPort())
        private const val WEBHOOK_SECRET = "whsec_e2e_secret_123456"

        @BeforeAll
        @JvmStatic
        fun startWireMock() {
            wireMock.start()
        }

        @AfterAll
        @JvmStatic
        fun stopWireMock() {
            wireMock.stop()
        }

        @DynamicPropertySource
        @JvmStatic
        fun configureProperties(registry: DynamicPropertyRegistry) {
            registry.add("keshier.providers.stripe.api-base") { wireMock.baseUrl() }
            registry.add("keshier.worker.enabled") { "false" } // driven explicitly in tests
            registry.add("keshier.reconcile.enabled") { "false" }
            registry.add("KESHIER_SECRET_STRIPE_MAIN_API_KEY") { "sk_test_e2e_1234" }
            registry.add("KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET") { WEBHOOK_SECRET }
        }
    }

    @Autowired
    lateinit var mockMvc: MockMvc

    @Autowired
    lateinit var jdbc: JdbcClient

    @Autowired
    lateinit var objectMapper: ObjectMapper

    @Autowired
    lateinit var webhookWorker: WebhookWorker

    @Autowired
    lateinit var reconcileService: ReconcileService

    private val apiKeyA = "ksh_test_product_a_secret_key"
    private val apiKeyB = "ksh_test_product_b_secret_key"

    @BeforeEach
    fun seedDatabase() {
        wireMock.resetAll()
        jdbc.sql(
            """
            TRUNCATE webhook_event, subscription, customer_provider_ref, customer,
                     api_client, plan_price, plan, provider_account, product CASCADE
            """.trimIndent()
        ).update()

        val productAId = jdbc.sql("INSERT INTO product (key, name) VALUES ('produto-a', 'Produto A') RETURNING id")
            .query(UUID::class.java).single()
        val productBId = jdbc.sql("INSERT INTO product (key, name) VALUES ('produto-b', 'Produto B') RETURNING id")
            .query(UUID::class.java).single()

        jdbc.sql(
            """
            INSERT INTO api_client (product_id, name, key_prefix, key_hash)
            VALUES (:pid, 'Backend A', 'ksh_test_pro', :hash)
            """.trimIndent()
        ).param("pid", productAId).param("hash", ApiKeyHasher.sha256Hex(apiKeyA)).update()

        jdbc.sql(
            """
            INSERT INTO api_client (product_id, name, key_prefix, key_hash)
            VALUES (:pid, 'Backend B', 'ksh_test_pro', :hash)
            """.trimIndent()
        ).param("pid", productBId).param("hash", ApiKeyHasher.sha256Hex(apiKeyB)).update()

        val stripeAccountId = jdbc.sql(
            """
            INSERT INTO provider_account (provider, key, display_name, country, secret_ref)
            VALUES ('stripe', 'main', 'Stripe Main', 'BR', 'STRIPE_MAIN')
            RETURNING id
            """.trimIndent()
        ).query(UUID::class.java).single()

        val planProId = jdbc.sql(
            """
            INSERT INTO plan (product_id, key, name, segment, billing_model, features, past_due_grace_days)
            VALUES (
                :pid, 'b2b_team', 'Team', 'B2B', 'per_seat',
                '{"flags":{"team_dashboard":true},"limits":{"extra_projects":{"value":10,"merge":"sum"}}}'::jsonb,
                3
            )
            RETURNING id
            """.trimIndent()
        ).param("pid", productAId).query(UUID::class.java).single()

        jdbc.sql(
            """
            INSERT INTO plan_price (plan_id, provider_account_id, provider_price_id, currency, interval, interval_count, amount_minor)
            VALUES (:planId, :accId, 'price_team_brl_month', 'BRL', 'month', 1, 4990)
            """.trimIndent()
        ).param("planId", planProId).param("accId", stripeAccountId).update()
    }

    @Test
    fun `full lifecycle - auth, customers, catalog, checkout, webhook, worker, entitlements, cancel, reconcile`() {
        // 1. Unauthenticated request -> 401
        mockMvc.get("/v1/products/produto-a/plans")
            .andExpect { status { isUnauthorized() } }

        // 2. Cross-product access -> 403
        mockMvc.get("/v1/products/produto-b/plans") {
            header("Authorization", "Bearer $apiKeyA")
        }.andExpect { status { isForbidden() } }

        // 3. Catalog listing -> 200
        mockMvc.get("/v1/products/produto-a/plans?segment=B2B&currency=BRL&interval=month") {
            header("Authorization", "Bearer $apiKeyA")
        }.andExpect {
            status { isOk() }
            jsonPath("$.plans[0].key") { value("b2b_team") }
            jsonPath("$.plans[0].prices[0].amountMinor") { value(4990) }
        }

        // 4. Customer creation (idempotent across email casing)
        val createdJson = mockMvc.post("/v1/customers") {
            header("Authorization", "Bearer $apiKeyA")
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":"Buyer@Example.com","name":"Buyer One","country":"BR"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.email") { value("buyer@example.com") }
        }.andReturn().response.contentAsString

        val customerId = objectMapper.readTree(createdJson).path("id").asString()
        assertEquals(26, customerId.length)

        mockMvc.post("/v1/customers") {
            header("Authorization", "Bearer $apiKeyB")
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":"buyer@example.com"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.id") { value(customerId) }
        }

        // 5. Checkout session via WireMock Stripe
        wireMock.stubFor(
            post(urlEqualTo("/v1/customers"))
                .willReturn(
                    aResponse().withHeader("Content-Type", "application/json")
                        .withBody("""{"id":"cus_e2e_1","object":"customer"}""")
                )
        )
        wireMock.stubFor(
            post(urlEqualTo("/v1/checkout/sessions"))
                .willReturn(
                    aResponse().withHeader("Content-Type", "application/json")
                        .withBody("""{"id":"cs_e2e_1","object":"checkout.session","url":"https://checkout.stripe.com/pay/cs_e2e_1"}""")
                )
        )

        mockMvc.post("/v1/products/produto-a/customers/$customerId/checkout-sessions") {
            header("Authorization", "Bearer $apiKeyA")
            contentType = MediaType.APPLICATION_JSON
            content = """
                {
                  "planKey": "b2b_team",
                  "interval": "month",
                  "currency": "BRL",
                  "quantity": 5,
                  "successUrl": "https://site.example.com/success",
                  "cancelUrl": "https://site.example.com/cancel"
                }
            """.trimIndent()
        }.andExpect {
            status { isOk() }
            jsonPath("$.url") { value("https://checkout.stripe.com/pay/cs_e2e_1") }
        }

        // 6. Webhook ingestion (invalid signature -> 400; valid -> 200; duplicate -> 200 idempotent)
        val periodStart = Instant.now().minus(1, ChronoUnit.HOURS).epochSecond
        val periodEnd = Instant.now().plus(30, ChronoUnit.DAYS).epochSecond
        val eventPayload = """
            {
              "id": "evt_e2e_001",
              "object": "event",
              "type": "checkout.session.completed",
              "created": $periodStart,
              "data": {
                "object": {
                  "id": "cs_e2e_1",
                  "object": "checkout.session",
                  "subscription": "sub_e2e_1"
                }
              }
            }
        """.trimIndent()
        val sig = StripeProviderWireMockTest.signStripePayload(eventPayload, WEBHOOK_SECRET)

        mockMvc.post("/webhooks/stripe/main") {
            header("Stripe-Signature", "t=123,v1=invalid")
            contentType = MediaType.APPLICATION_JSON
            content = eventPayload
        }.andExpect { status { isBadRequest() } }

        mockMvc.post("/webhooks/stripe/main") {
            header("Stripe-Signature", sig)
            contentType = MediaType.APPLICATION_JSON
            content = eventPayload
        }.andExpect { status { isOk() } }

        // Duplicate delivery -> 200 and still only 1 row in webhook_event
        mockMvc.post("/webhooks/stripe/main") {
            header("Stripe-Signature", sig)
            contentType = MediaType.APPLICATION_JSON
            content = eventPayload
        }.andExpect { status { isOk() } }

        val eventCount = jdbc.sql("SELECT count(*) FROM webhook_event").query(Long::class.java).single()
        assertEquals(1L, eventCount)

        // 7. Worker fetches snapshot from Stripe and updates mirror
        val activeSubJson = """
            {
              "id": "sub_e2e_1",
              "object": "subscription",
              "customer": "cus_e2e_1",
              "status": "active",
              "collection_method": "charge_automatically",
              "cancel_at_period_end": false,
              "metadata": { "keshier_customer_id": "$customerId" },
              "items": {
                "object": "list",
                "data": [{
                  "id": "si_e2e_1",
                  "object": "subscription_item",
                  "quantity": 5,
                  "current_period_start": $periodStart,
                  "current_period_end": $periodEnd,
                  "price": { "id": "price_team_brl_month", "object": "price" }
                }]
              }
            }
        """.trimIndent()

        wireMock.stubFor(
            get(urlEqualTo("/v1/subscriptions/sub_e2e_1"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(activeSubJson))
        )

        val processed = webhookWorker.processBatch(10)
        assertEquals(1, processed)

        // 8. Entitlements for produto-a -> hasAccess: true; produto-b -> hasAccess: false (isolation!)
        mockMvc.get("/v1/products/produto-a/customers/$customerId/entitlements") {
            header("Authorization", "Bearer $apiKeyA")
        }.andExpect {
            status { isOk() }
            jsonPath("$.hasAccess") { value(true) }
            jsonPath("$.subscriptions[0].plan") { value("b2b_team") }
            jsonPath("$.subscriptions[0].seats") { value(5) }
            jsonPath("$.features.flags.team_dashboard") { value(true) }
            jsonPath("$.features.limits.extra_projects") { value(10) }
            jsonPath("$.features.limits.seats") { value(5) }
        }

        mockMvc.get("/v1/products/produto-b/customers/$customerId/entitlements") {
            header("Authorization", "Bearer $apiKeyB")
        }.andExpect {
            status { isOk() }
            jsonPath("$.hasAccess") { value(false) }
        }

        // 9. Update quantity (seats) + cancel at period end
        val subId = jdbc.sql("SELECT id FROM subscription WHERE provider_ref = 'sub_e2e_1'")
            .query(UUID::class.java).single()

        val updatedSubJson = activeSubJson
            .replace("\"quantity\": 5", "\"quantity\": 8")
            .replace("\"cancel_at_period_end\": false", "\"cancel_at_period_end\": true")

        wireMock.stubFor(
            post(urlEqualTo("/v1/subscriptions/sub_e2e_1"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(updatedSubJson))
        )
        wireMock.stubFor(
            get(urlEqualTo("/v1/subscriptions/sub_e2e_1"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(updatedSubJson))
        )

        mockMvc.patch("/v1/products/produto-a/customers/$customerId/subscriptions/$subId") {
            header("Authorization", "Bearer $apiKeyA")
            contentType = MediaType.APPLICATION_JSON
            content = """{"quantity": 8}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.quantity") { value(8) }
        }

        mockMvc.post("/v1/products/produto-a/customers/$customerId/subscriptions/$subId/cancel") {
            header("Authorization", "Bearer $apiKeyA")
            contentType = MediaType.APPLICATION_JSON
            content = """{"atPeriodEnd": true}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.cancelAtPeriodEnd") { value(true) }
        }

        // 10. Reconciliation corrects a divergence from provider
        val reconciledSubJson = updatedSubJson.replace("\"quantity\": 8", "\"quantity\": 12")
        wireMock.stubFor(
            get(urlPathEqualTo("/v1/subscriptions"))
                .willReturn(
                    aResponse().withHeader("Content-Type", "application/json")
                        .withBody("""{"object":"list","has_more":false,"data":[$reconciledSubJson]}""")
                )
        )

        val report = reconcileService.reconcileAll()
        assertEquals(1, report.accountsChecked)
        assertEquals(1, report.subscriptionsScanned)
        assertEquals(1, report.divergencesCorrected)
        assertEquals(0, report.localOrphansDetected)
        assertTrue(!report.skippedDueToLock)

        val finalQuantity = jdbc.sql("SELECT quantity FROM subscription WHERE id = :id")
            .param("id", subId).query(Int::class.java).single()
        assertEquals(12, finalQuantity)
    }
}
