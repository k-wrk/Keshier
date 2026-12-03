package com.keshier.admin

import com.keshier.admin.auth.AdminAuthService
import jakarta.servlet.http.Cookie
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
import java.nio.file.Files
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AdminDashboardIntegrationTest {

    companion object {
        @Container
        @ServiceConnection
        val postgres = PostgreSQLContainer("postgres:17-alpine")

        private const val ADMIN_KEY = "ksh_admin_test_bearer_key"
        private const val SUPERADMIN_EMAIL = "superadmin@keshier.local"
        private const val SUPERADMIN_PASSWORD = "StrongDeployPassword!2026"

        private val deployJsonFile = Files.createTempFile("keshier-deploy-test-", ".json").apply {
            Files.writeString(
                this,
                """
                {
                  "dashboard": {
                    "enabled": true,
                    "sessionTtlMinutes": 120
                  },
                  "superadmin": {
                    "email": "$SUPERADMIN_EMAIL",
                    "password": "$SUPERADMIN_PASSWORD"
                  }
                }
                """.trimIndent(),
            )
            toFile().deleteOnExit()
        }

        @DynamicPropertySource
        @JvmStatic
        fun configureProperties(registry: DynamicPropertyRegistry) {
            registry.add("keshier.admin-api-key") { ADMIN_KEY }
            registry.add("keshier.deploy-config") { deployJsonFile.toAbsolutePath().toString() }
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

    @BeforeEach
    fun cleanDomainTables() {
        jdbc.sql(
            """
            TRUNCATE webhook_event, subscription, customer_provider_ref, customer,
                     idempotency_key, api_client, plan_price, plan, provider_account, product,
                     admin_session CASCADE
            """.trimIndent()
        ).update()
    }

    @Test
    fun `superadmin login via deploy json, csrf guard, operational endpoints, and logout`() {
        // 1. Public status reports dashboard enabled
        mockMvc.get("/v1/admin/auth/status").andExpect {
            status { isOk() }
            jsonPath("$.dashboardEnabled") { value(true) }
        }

        // 2. Wrong password returns 401
        mockMvc.post("/v1/admin/auth/login") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":"$SUPERADMIN_EMAIL","password":"wrong-password"}"""
        }.andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("invalid_credentials") }
        }

        // 3. Valid login sets HttpOnly session cookie
        val loginResult = mockMvc.post("/v1/admin/auth/login") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":"$SUPERADMIN_EMAIL","password":"$SUPERADMIN_PASSWORD"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.email") { value(SUPERADMIN_EMAIL) }
            jsonPath("$.role") { value("SUPERADMIN") }
        }.andReturn()

        val setCookieHeader = loginResult.response.getHeader("Set-Cookie")
        assertNotNull(setCookieHeader)
        assertTrue(setCookieHeader.contains("${AdminAuthService.SESSION_COOKIE_NAME}="))
        assertTrue(setCookieHeader.contains("HttpOnly"))
        assertTrue(setCookieHeader.contains("SameSite=Lax"))

        val sessionToken = setCookieHeader
            .substringAfter("${AdminAuthService.SESSION_COOKIE_NAME}=")
            .substringBefore(";")
        val sessionCookie = Cookie(AdminAuthService.SESSION_COOKIE_NAME, sessionToken)

        // 4. /me works with cookie
        mockMvc.get("/v1/admin/auth/me") {
            cookie(sessionCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.email") { value(SUPERADMIN_EMAIL) }
            jsonPath("$.role") { value("SUPERADMIN") }
            jsonPath("$.authMethod") { value("session") }
        }

        // 5. Mutating request with cookie WITHOUT CSRF header is rejected (403)
        mockMvc.post("/v1/admin/products") {
            cookie(sessionCookie)
            contentType = MediaType.APPLICATION_JSON
            content = """{"key":"dash-app","name":"Dash App"}"""
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("csrf_header_required") }
        }

        // 6. Mutating request with cookie + CSRF header succeeds
        mockMvc.post("/v1/admin/products") {
            cookie(sessionCookie)
            header(AdminAuthService.CSRF_HEADER_NAME, AdminAuthService.CSRF_HEADER_VALUE)
            contentType = MediaType.APPLICATION_JSON
            content = """{"key":"dash-app","name":"Dash App"}"""
        }.andExpect {
            status { isCreated() }
            jsonPath("$.key") { value("dash-app") }
        }

        // Bearer admin API key still works without CSRF header
        val providerJson = mockMvc.post("/v1/admin/provider-accounts") {
            header("Authorization", "Bearer $ADMIN_KEY")
            contentType = MediaType.APPLICATION_JSON
            content = """{"provider":"stripe","key":"main","displayName":"Stripe Main","country":"BR","secretRef":"STRIPE_MAIN"}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val providerAccountId = UUID.fromString(objectMapper.readTree(providerJson).path("id").asString())

        // Create plan, deactivate it, verify includeInactive=true returns it
        val planJson = mockMvc.post("/v1/admin/products/dash-app/plans") {
            cookie(sessionCookie)
            header(AdminAuthService.CSRF_HEADER_NAME, AdminAuthService.CSRF_HEADER_VALUE)
            contentType = MediaType.APPLICATION_JSON
            content = """{"key":"starter","name":"Starter","segment":"B2C","billingModel":"flat","pastDueGraceDays":3}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val planId = UUID.fromString(objectMapper.readTree(planJson).path("id").asString())

        val priceJson = mockMvc.post("/v1/admin/products/dash-app/plans/starter/prices") {
            cookie(sessionCookie)
            header(AdminAuthService.CSRF_HEADER_NAME, AdminAuthService.CSRF_HEADER_VALUE)
            contentType = MediaType.APPLICATION_JSON
            content = """{"provider":"stripe","providerAccountKey":"main","providerPriceId":"price_starter_brl","currency":"BRL","interval":"month","amountMinor":4990}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val planPriceId = UUID.fromString(objectMapper.readTree(priceJson).path("id").asString())

        // List plan prices
        mockMvc.get("/v1/admin/products/dash-app/plans/starter/prices") {
            cookie(sessionCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.prices.length()") { value(1) }
            jsonPath("$.prices[0].providerPriceId") { value("price_starter_brl") }
        }

        // Deactivate plan and verify includeInactive toggle
        mockMvc.patch("/v1/admin/products/dash-app/plans/starter") {
            cookie(sessionCookie)
            header(AdminAuthService.CSRF_HEADER_NAME, AdminAuthService.CSRF_HEADER_VALUE)
            contentType = MediaType.APPLICATION_JSON
            content = """{"active":false}"""
        }.andExpect { status { isOk() } }

        mockMvc.get("/v1/admin/products/dash-app/plans") {
            cookie(sessionCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.plans.length()") { value(0) }
        }

        mockMvc.get("/v1/admin/products/dash-app/plans?includeInactive=true") {
            cookie(sessionCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.plans.length()") { value(1) }
            jsonPath("$.plans[0].active") { value(false) }
        }

        // Seed customer, subscription, and failed webhook event for operational endpoints
        val customerId = "01J00000000000000000000001"
        val now = Timestamp.from(Instant.now())
        jdbc.sql(
            """
            INSERT INTO customer (id, email, name, country)
            VALUES (:id, 'alice@example.com', 'Alice Silva', 'BR')
            """.trimIndent()
        ).param("id", customerId).update()

        jdbc.sql(
            """
            INSERT INTO customer_provider_ref (customer_id, provider_account_id, provider_customer_id)
            VALUES (:cid, :pa, 'cus_stripe_alice')
            """.trimIndent()
        ).param("cid", customerId).param("pa", providerAccountId).update()

        jdbc.sql(
            """
            INSERT INTO subscription (
                customer_id, plan_id, plan_price_id, provider_account_id,
                provider_ref, status, quantity, source_event_at
            ) VALUES (
                :cid, :planId, :priceId, :pa,
                'sub_stripe_alice', 'active', 1, :now
            )
            """.trimIndent()
        )
            .param("cid", customerId)
            .param("planId", planId)
            .param("priceId", planPriceId)
            .param("pa", providerAccountId)
            .param("now", now)
            .update()

        val webhookId = jdbc.sql(
            """
            INSERT INTO webhook_event (
                provider_account_id, event_id, event_type, kind,
                resource_ref, payload, provider_created_at, status, attempts, last_error
            ) VALUES (
                :pa, 'evt_failed_1', 'invoice.payment_failed', 'PAYMENT_FAILED',
                'sub_stripe_alice', '{"id":"evt_failed_1"}'::jsonb, :now, 'failed', 10, 'Timeout calling provider'
            ) RETURNING id
            """.trimIndent()
        ).param("pa", providerAccountId).param("now", now).query(Long::class.java).single()

        // Overview
        mockMvc.get("/v1/admin/overview") {
            cookie(sessionCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.productsTotal") { value(1) }
            jsonPath("$.customersTotal") { value(1) }
            jsonPath("$.subscriptionsByStatus.active") { value(1) }
            jsonPath("$.webhooksByStatus.failed") { value(1) }
        }

        // Customers search & detail
        mockMvc.get("/v1/admin/customers?q=alice") {
            cookie(sessionCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.total") { value(1) }
            jsonPath("$.customers[0].email") { value("alice@example.com") }
            jsonPath("$.customers[0].activeSubscriptions") { value(1) }
        }

        mockMvc.get("/v1/admin/customers/$customerId") {
            cookie(sessionCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.providerRefs[0].providerCustomerId") { value("cus_stripe_alice") }
            jsonPath("$.subscriptions[0].planKey") { value("starter") }
        }

        // Subscriptions filter
        mockMvc.get("/v1/admin/subscriptions?productKey=dash-app&status=active") {
            cookie(sessionCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.total") { value(1) }
            jsonPath("$.subscriptions[0].providerRef") { value("sub_stripe_alice") }
        }

        // Webhooks list, detail & retry
        mockMvc.get("/v1/admin/webhooks?status=failed") {
            cookie(sessionCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.total") { value(1) }
            jsonPath("$.webhooks[0].eventId") { value("evt_failed_1") }
        }

        mockMvc.get("/v1/admin/webhooks/$webhookId") {
            cookie(sessionCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.lastError") { value("Timeout calling provider") }
            jsonPath("$.payloadJson") { isNotEmpty() }
        }

        mockMvc.post("/v1/admin/webhooks/$webhookId/retry") {
            cookie(sessionCookie)
            header(AdminAuthService.CSRF_HEADER_NAME, AdminAuthService.CSRF_HEADER_VALUE)
        }.andExpect {
            status { isOk() }
            jsonPath("$.status") { value("received") }
        }

        // Logout revokes session
        mockMvc.post("/v1/admin/auth/logout") {
            cookie(sessionCookie)
        }.andExpect {
            status { isNoContent() }
        }

        mockMvc.get("/v1/admin/auth/me") {
            cookie(sessionCookie)
        }.andExpect {
            status { isUnauthorized() }
        }
    }

    @Test
    fun `root redirects browsers to admin dashboard and returns json for api clients`() {
        mockMvc.get("/") {
            header("Accept", "text/html,application/xhtml+xml")
        }.andExpect {
            status { is3xxRedirection() }
            redirectedUrl("/admin/")
        }

        mockMvc.get("/") {
            header("Accept", MediaType.APPLICATION_JSON_VALUE)
        }.andExpect {
            status { isOk() }
            jsonPath("$.service") { value("keshier") }
            jsonPath("$.status") { value("ok") }
            jsonPath("$.dashboard") { value("/admin/") }
        }
    }
}
