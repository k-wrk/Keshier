package com.keshier.providers.paypal

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.containing
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig
import com.keshier.catalog.ProviderAccount
import com.keshier.common.BadRequestException
import com.keshier.common.SecretResolver
import com.keshier.customers.Customer
import com.keshier.providers.CheckoutRequest
import com.keshier.providers.CollectionMethod
import com.keshier.providers.EventKind
import com.keshier.providers.SubscriptionStatus
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PayPalProviderWireMockTest {

    companion object {
        private val wireMock = WireMockServer(wireMockConfig().dynamicPort())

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
    }

    private val secretResolver = object : SecretResolver {
        override fun resolve(secretRef: String, suffix: String): String =
            when (suffix) {
                "CLIENT_ID" -> "paypal_test_client_id"
                "CLIENT_SECRET" -> "paypal_test_client_secret"
                "WEBHOOK_ID" -> "WH-TEST-123456"
                else -> throw IllegalStateException("Missing optional secret: $suffix")
            }
    }

    private val account = ProviderAccount(
        id = UUID.randomUUID(),
        provider = "paypal",
        key = "global",
        displayName = "PayPal Global",
        country = "US",
        secretRef = "PAYPAL_GLOBAL",
        active = true,
    )

    private lateinit var provider: PayPalProvider

    @BeforeEach
    fun setUp() {
        wireMock.resetAll()
        stubOAuthToken()
        provider = PayPalProvider(
            secretResolver = secretResolver,
            objectMapper = JsonMapper.builder().build(),
            subscriptionRepository = null,
            defaultApiBase = wireMock.baseUrl(),
        )
    }

    private fun stubOAuthToken() {
        wireMock.stubFor(
            post(urlEqualTo("/v1/oauth2/token"))
                .withRequestBody(containing("grant_type=client_credentials"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""{"access_token":"pp_tok_test_abc","token_type":"Bearer","expires_in":32400}""")
                )
        )
    }

    @Test
    fun `ensureCustomer and createCheckout create PayPal subscription and reuse OAuth token`() {
        wireMock.stubFor(
            post(urlEqualTo("/v1/billing/subscriptions"))
                .withHeader("Authorization", equalTo("Bearer pp_tok_test_abc"))
                .withRequestBody(containing("P-PLAN-PRO-MONTHLY"))
                .withRequestBody(containing("01J9ZQ3X8K4M2N7P5R6T0VWXYZ"))
                .willReturn(
                    aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "I-SUBTEST12345",
                              "status": "APPROVAL_PENDING",
                              "links": [
                                {"href": "https://www.sandbox.paypal.com/webapps/billing/subscriptions?ba_token=BA-123", "rel": "approve", "method": "GET"},
                                {"href": "https://api-m.sandbox.paypal.com/v1/billing/subscriptions/I-SUBTEST12345", "rel": "self", "method": "GET"}
                              ]
                            }
                            """.trimIndent()
                        )
                )
        )

        val now = Instant.now()
        val customer = Customer("01J9ZQ3X8K4M2N7P5R6T0VWXYZ", "alice@example.com", "Alice", null, "US", now, now)

        val ref = provider.ensureCustomer(account, customer)
        assertEquals("01J9ZQ3X8K4M2N7P5R6T0VWXYZ", ref.providerCustomerId)

        val link = provider.createCheckout(
            account,
            CheckoutRequest(
                customerId = customer.id,
                providerCustomerId = ref.providerCustomerId,
                providerPriceId = "P-PLAN-PRO-MONTHLY",
                quantity = 1,
                successUrl = "https://app.example.com/ok",
                cancelUrl = "https://app.example.com/cancel",
            )
        )

        assertEquals("https://www.sandbox.paypal.com/webapps/billing/subscriptions?ba_token=BA-123", link.url)
        assertEquals("I-SUBTEST12345", link.providerSessionId)

        // Second call should hit cached token instead of /v1/oauth2/token again
        provider.createCheckout(
            account,
            CheckoutRequest(
                customerId = customer.id,
                providerCustomerId = ref.providerCustomerId,
                providerPriceId = "P-PLAN-PRO-MONTHLY",
                quantity = 1,
                successUrl = "https://app.example.com/ok",
                cancelUrl = "https://app.example.com/cancel",
            )
        )
        wireMock.verify(1, postRequestedFor(urlEqualTo("/v1/oauth2/token")))
    }

    @Test
    fun `fetchSubscription maps PayPal subscription JSON to SubscriptionSnapshot`() {
        wireMock.stubFor(
            get(urlEqualTo("/v1/billing/subscriptions/I-SUBTEST12345"))
                .withHeader("Authorization", equalTo("Bearer pp_tok_test_abc"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "I-SUBTEST12345",
                              "plan_id": "P-PLAN-PRO-MONTHLY",
                              "status": "ACTIVE",
                              "status_update_time": "2026-12-01T10:00:00Z",
                              "start_time": "2026-12-01T10:00:00Z",
                              "quantity": "1",
                              "custom_id": "01J9ZQ3X8K4M2N7P5R6T0VWXYZ",
                              "subscriber": {
                                "payer_id": "PAYER998877",
                                "email_address": "alice@example.com"
                              },
                              "billing_info": {
                                "last_payment": {
                                  "time": "2026-12-01T10:01:00Z"
                                },
                                "next_billing_time": "2027-01-01T10:00:00Z"
                              },
                              "update_time": "2026-12-01T10:01:05Z"
                            }
                            """.trimIndent()
                        )
                )
        )

        val snapshot = provider.fetchSubscription(account, "I-SUBTEST12345")

        assertEquals("I-SUBTEST12345", snapshot.providerRef)
        assertEquals("PAYER998877", snapshot.providerCustomerId)
        assertEquals("01J9ZQ3X8K4M2N7P5R6T0VWXYZ", snapshot.customerUlid)
        assertEquals("P-PLAN-PRO-MONTHLY", snapshot.providerPriceId)
        assertEquals(SubscriptionStatus.ACTIVE, snapshot.status)
        assertEquals(1, snapshot.quantity)
        assertEquals(CollectionMethod.CHARGE_AUTOMATICALLY, snapshot.collectionMethod)
        assertEquals(Instant.parse("2026-12-01T10:01:00Z"), snapshot.currentPeriodStart)
        assertEquals(Instant.parse("2027-01-01T10:00:00Z"), snapshot.currentPeriodEnd)
        assertNull(snapshot.canceledAt)
        assertNull(snapshot.endedAt)
    }

    @Test
    fun `cancelSubscription and resumeSubscription call PayPal endpoints and updateQuantity throws`() {
        wireMock.stubFor(
            post(urlEqualTo("/v1/billing/subscriptions/I-SUBTEST12345/cancel"))
                .willReturn(aResponse().withStatus(204))
        )
        wireMock.stubFor(
            post(urlEqualTo("/v1/billing/subscriptions/I-SUBTEST12345/activate"))
                .willReturn(aResponse().withStatus(204))
        )

        provider.cancelSubscription(account, "I-SUBTEST12345", atPeriodEnd = false)
        provider.resumeSubscription(account, "I-SUBTEST12345")

        wireMock.verify(1, postRequestedFor(urlEqualTo("/v1/billing/subscriptions/I-SUBTEST12345/cancel")))
        wireMock.verify(1, postRequestedFor(urlEqualTo("/v1/billing/subscriptions/I-SUBTEST12345/activate")))

        val ex = assertThrows<BadRequestException> {
            provider.updateQuantity(account, "I-SUBTEST12345", 5)
        }
        assertEquals("unsupported_capability", ex.code)
    }

    @Test
    fun `verifyAndParse verifies webhook signature and classifies PayPal events`() {
        wireMock.stubFor(
            post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                .withRequestBody(containing("WH-TEST-123456"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""{"verification_status":"SUCCESS"}""")
                )
        )

        val headers = mapOf(
            "PAYPAL-TRANSMISSION-ID" to "tx-123",
            "PAYPAL-TRANSMISSION-TIME" to "2026-12-01T10:05:00Z",
            "PAYPAL-CERT-URL" to "https://api.sandbox.paypal.com/v1/notifications/certs/CERT-123",
            "PAYPAL-AUTH-ALGO" to "SHA256withRSA",
            "PAYPAL-TRANSMISSION-SIG" to "base64sig==",
        )

        val activatedPayload = """
            {
              "id": "WH-EVT-001",
              "event_type": "BILLING.SUBSCRIPTION.ACTIVATED",
              "create_time": "2026-12-01T10:05:00Z",
              "resource": { "id": "I-SUBTEST12345" }
            }
        """.trimIndent()

        val activatedEvents = provider.verifyAndParse(account, activatedPayload.toByteArray(), headers)
        assertEquals(1, activatedEvents.size)
        assertEquals("WH-EVT-001", activatedEvents[0].eventId)
        assertEquals(EventKind.CHECKOUT_COMPLETED, activatedEvents[0].kind)
        assertEquals("I-SUBTEST12345", activatedEvents[0].resourceRef)

        val salePayload = """
            {
              "id": "WH-EVT-002",
              "event_type": "PAYMENT.SALE.COMPLETED",
              "create_time": "2027-01-01T10:05:00Z",
              "resource": { "id": "SALE-999", "billing_agreement_id": "I-SUBTEST12345" }
            }
        """.trimIndent()
        val saleEvents = provider.verifyAndParse(account, salePayload.toByteArray(), headers)
        assertEquals(EventKind.SUBSCRIPTION_CHANGED, saleEvents[0].kind)
        assertEquals("I-SUBTEST12345", saleEvents[0].resourceRef)

        val failedPayload = """
            {
              "id": "WH-EVT-003",
              "event_type": "BILLING.SUBSCRIPTION.PAYMENT.FAILED",
              "create_time": "2027-02-01T10:05:00Z",
              "resource": { "id": "I-SUBTEST12345" }
            }
        """.trimIndent()
        val failedEvents = provider.verifyAndParse(account, failedPayload.toByteArray(), headers)
        assertEquals(EventKind.PAYMENT_FAILED, failedEvents[0].kind)
        assertEquals("I-SUBTEST12345", failedEvents[0].resourceRef)
    }

    @Test
    fun `verifyAndParse rejects failed verification and missing headers`() {
        val payload = """{"id":"WH-EVT-BAD","event_type":"BILLING.SUBSCRIPTION.ACTIVATED","resource":{"id":"I-1"}}"""

        // Missing headers
        val missingEx = assertThrows<BadRequestException> {
            provider.verifyAndParse(account, payload.toByteArray(), emptyMap())
        }
        assertEquals("invalid_webhook_signature", missingEx.code)

        // Verification FAILURE
        wireMock.stubFor(
            post(urlEqualTo("/v1/notifications/verify-webhook-signature"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""{"verification_status":"FAILURE"}""")
                )
        )

        val headers = mapOf(
            "PAYPAL-TRANSMISSION-ID" to "tx-bad",
            "PAYPAL-TRANSMISSION-TIME" to "2026-12-01T10:05:00Z",
            "PAYPAL-CERT-URL" to "https://api.sandbox.paypal.com/v1/notifications/certs/CERT-123",
            "PAYPAL-AUTH-ALGO" to "SHA256withRSA",
            "PAYPAL-TRANSMISSION-SIG" to "invalidsig==",
        )

        val invalidEx = assertThrows<BadRequestException> {
            provider.verifyAndParse(account, payload.toByteArray(), headers)
        }
        assertEquals("invalid_webhook_signature", invalidEx.code)
    }
}
