package com.keshier.providers.stripe

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.containing
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.post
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
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.assertEquals

class StripeProviderWireMockTest {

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

        fun signStripePayload(payload: String, secret: String, timestamp: Long = Instant.now().epochSecond): String {
            val signedPayload = "$timestamp.$payload"
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            val sig = mac.doFinal(signedPayload.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            return "t=$timestamp,v1=$sig"
        }
    }

    private val webhookSecret = "whsec_test_secret_1234567890"
    private val secretResolver = object : SecretResolver {
        override fun resolve(secretRef: String, suffix: String): String =
            when (suffix) {
                "API_KEY" -> "sk_test_1234567890"
                "WEBHOOK_SECRET" -> webhookSecret
                else -> error("Unexpected suffix $suffix")
            }
    }

    private val account = ProviderAccount(
        id = UUID.randomUUID(),
        provider = "stripe",
        key = "main",
        displayName = "Stripe Main",
        country = "BR",
        secretRef = "STRIPE_MAIN",
        active = true,
    )

    private lateinit var provider: StripeProvider

    @BeforeEach
    fun setUp() {
        wireMock.resetAll()
        provider = StripeProvider(
            secretResolver = secretResolver,
            objectMapper = JsonMapper.builder().build(),
            apiBase = wireMock.baseUrl(),
        )
    }

    @Test
    fun `ensureCustomer and createCheckout call Stripe API via WireMock`() {
        wireMock.stubFor(
            post(urlEqualTo("/v1/customers"))
                .withRequestBody(containing("email=alice%40example.com"))
                .willReturn(
                    aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("""{"id": "cus_test_123", "object": "customer", "email": "alice@example.com"}""")
                )
        )

        wireMock.stubFor(
            post(urlEqualTo("/v1/checkout/sessions"))
                .withRequestBody(containing("client_reference_id=01J9ZQ3X8K4M2N7P5R6T0VWXYZ"))
                .willReturn(
                    aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """{"id": "cs_test_123", "object": "checkout.session", "url": "https://checkout.stripe.com/c/pay/cs_test_123"}"""
                        )
                )
        )

        val now = Instant.now()
        val customer = Customer("01J9ZQ3X8K4M2N7P5R6T0VWXYZ", "alice@example.com", "Alice", null, "BR", now, now)

        val ref = provider.ensureCustomer(account, customer)
        assertEquals("cus_test_123", ref.providerCustomerId)

        val link = provider.createCheckout(
            account,
            CheckoutRequest(
                customerId = customer.id,
                providerCustomerId = ref.providerCustomerId,
                providerPriceId = "price_pro_brl",
                quantity = 1,
                successUrl = "https://app.example.com/success",
                cancelUrl = "https://app.example.com/cancel",
            ),
        )
        assertEquals("https://checkout.stripe.com/c/pay/cs_test_123", link.url)
        assertEquals("cs_test_123", link.providerSessionId)
    }

    @Test
    fun `fetchSubscription maps Stripe subscription to neutral SubscriptionSnapshot`() {
        wireMock.stubFor(
            get(urlEqualTo("/v1/subscriptions/sub_test_999"))
                .willReturn(
                    aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "sub_test_999",
                              "object": "subscription",
                              "customer": "cus_test_123",
                              "status": "active",
                              "collection_method": "send_invoice",
                              "cancel_at_period_end": false,
                              "metadata": { "keshier_customer_id": "01J9ZQ3X8K4M2N7P5R6T0VWXYZ" },
                              "items": {
                                "object": "list",
                                "data": [
                                  {
                                    "id": "si_test_1",
                                    "object": "subscription_item",
                                    "quantity": 15,
                                    "current_period_start": 1764288000,
                                    "current_period_end": 1766880000,
                                    "price": { "id": "price_b2b_team", "object": "price" }
                                  }
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                )
        )

        val snapshot = provider.fetchSubscription(account, "sub_test_999")
        assertEquals("sub_test_999", snapshot.providerRef)
        assertEquals("cus_test_123", snapshot.providerCustomerId)
        assertEquals("01J9ZQ3X8K4M2N7P5R6T0VWXYZ", snapshot.customerUlid)
        assertEquals("price_b2b_team", snapshot.providerPriceId)
        assertEquals(SubscriptionStatus.ACTIVE, snapshot.status)
        assertEquals(15, snapshot.quantity)
        assertEquals(CollectionMethod.SEND_INVOICE, snapshot.collectionMethod)
        assertEquals(Instant.ofEpochSecond(1764288000), snapshot.currentPeriodStart)
        assertEquals(Instant.ofEpochSecond(1766880000), snapshot.currentPeriodEnd)
    }

    @Test
    fun `verifyAndParse validates signature and classifies events, rejecting tampered payload`() {
        val payload = """
            {
              "id": "evt_test_001",
              "object": "event",
              "type": "checkout.session.completed",
              "created": 1764288000,
              "data": {
                "object": {
                  "id": "cs_test_123",
                  "object": "checkout.session",
                  "subscription": "sub_test_999"
                }
              }
            }
        """.trimIndent()
        val sig = signStripePayload(payload, webhookSecret)

        val events = provider.verifyAndParse(
            account,
            payload.toByteArray(Charsets.UTF_8),
            mapOf("Stripe-Signature" to sig),
        )
        assertEquals(1, events.size)
        assertEquals("evt_test_001", events[0].eventId)
        assertEquals(EventKind.CHECKOUT_COMPLETED, events[0].kind)
        assertEquals("sub_test_999", events[0].resourceRef)

        assertThrows<BadRequestException> {
            provider.verifyAndParse(
                account,
                payload.toByteArray(Charsets.UTF_8),
                mapOf("Stripe-Signature" to "t=123,v1=bad_signature"),
            )
        }
    }

    @Test
    fun `status mapping contract covers all Stripe statuses`() {
        assertEquals(SubscriptionStatus.INCOMPLETE, provider.mapStatus("incomplete"))
        assertEquals(SubscriptionStatus.EXPIRED, provider.mapStatus("incomplete_expired"))
        assertEquals(SubscriptionStatus.TRIALING, provider.mapStatus("trialing"))
        assertEquals(SubscriptionStatus.ACTIVE, provider.mapStatus("active"))
        assertEquals(SubscriptionStatus.PAST_DUE, provider.mapStatus("past_due"))
        assertEquals(SubscriptionStatus.PAST_DUE, provider.mapStatus("unpaid"))
        assertEquals(SubscriptionStatus.PAUSED, provider.mapStatus("paused"))
        assertEquals(SubscriptionStatus.CANCELED, provider.mapStatus("canceled"))
    }
}
