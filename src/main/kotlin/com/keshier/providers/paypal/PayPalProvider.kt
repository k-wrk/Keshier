package com.keshier.providers.paypal

import com.keshier.catalog.ProviderAccount
import com.keshier.common.BadRequestException
import com.keshier.common.ProviderException
import com.keshier.common.SecretResolver
import com.keshier.customers.Customer
import com.keshier.providers.BillingProvider
import com.keshier.providers.Capability
import com.keshier.providers.CheckoutLink
import com.keshier.providers.CheckoutRequest
import com.keshier.providers.CollectionMethod
import com.keshier.providers.EventKind
import com.keshier.providers.IncomingEvent
import com.keshier.providers.ProviderCustomerRef
import com.keshier.providers.SubscriptionSnapshot
import com.keshier.providers.SubscriptionStatus
import com.keshier.subscriptions.SubscriptionRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

@Component
class PayPalProvider @Autowired constructor(
    private val secretResolver: SecretResolver,
    private val objectMapper: ObjectMapper,
    private val subscriptionRepository: SubscriptionRepository? = null,
    @Value("\${keshier.providers.paypal.api-base:https://api-m.paypal.com}")
    private val defaultApiBase: String = "https://api-m.paypal.com",
) : BillingProvider {

    private val log = LoggerFactory.getLogger(javaClass)
    private val tokenCache = ConcurrentHashMap<String, CachedToken>()

    override val key: String = "paypal"

    override val capabilities: Set<Capability> = setOf(
        Capability.HOSTED_CHECKOUT,
        Capability.TRIAL,
    )

    override fun ensureCustomer(account: ProviderAccount, customer: Customer): ProviderCustomerRef {
        // PayPal Subscriptions API does not expose a separate Customer creation endpoint;
        // subscriber details are attached when creating or approving a subscription.
        return ProviderCustomerRef(providerCustomerId = customer.id)
    }

    override fun createCheckout(account: ProviderAccount, request: CheckoutRequest): CheckoutLink {
        val payload = linkedMapOf<String, Any>(
            "plan_id" to request.providerPriceId,
            "quantity" to request.quantity.toString(),
            "custom_id" to request.customerId,
            "application_context" to mapOf(
                "user_action" to "SUBSCRIBE_NOW",
                "return_url" to request.successUrl,
                "cancel_url" to request.cancelUrl,
            ),
        )

        val response = postJson(account, "/v1/billing/subscriptions", payload, "createCheckout")
        val subId = response.path("id").asString(null)?.ifBlank { null }
            ?: throw ProviderException("PayPal createCheckout returned no subscription id")

        val approveUrl = response.path("links")
            .firstOrNull { it.path("rel").asString(null) == "approve" }
            ?.path("href")?.asString(null)?.ifBlank { null }
            ?: throw ProviderException("PayPal createCheckout returned no approval URL for subscription $subId")

        return CheckoutLink(
            url = approveUrl,
            providerSessionId = subId,
        )
    }

    override fun cancelSubscription(account: ProviderAccount, providerRef: String, atPeriodEnd: Boolean) {
        val payload = mapOf("reason" to "Canceled via Keshier")
        postNoContent(account, "/v1/billing/subscriptions/$providerRef/cancel", payload, "cancelSubscription")
    }

    override fun resumeSubscription(account: ProviderAccount, providerRef: String) {
        val payload = mapOf("reason" to "Resumed via Keshier")
        postNoContent(account, "/v1/billing/subscriptions/$providerRef/activate", payload, "resumeSubscription")
    }

    override fun updateQuantity(account: ProviderAccount, providerRef: String, quantity: Int) {
        throw BadRequestException(
            "unsupported_capability",
            "Provider 'paypal' does not support SEATS quantity updates",
        )
    }

    override fun fetchSubscription(account: ProviderAccount, providerRef: String): SubscriptionSnapshot {
        val node = getJson(account, "/v1/billing/subscriptions/$providerRef", "fetchSubscription")
        return toSnapshot(node)
    }

    override fun listSubscriptions(account: ProviderAccount, since: Instant?): Sequence<SubscriptionSnapshot> {
        // PayPal Subscriptions API does not offer a global list-all-subscriptions endpoint.
        // Reconcile by refreshing every locally known live subscription for this account.
        val refs = subscriptionRepository?.findLiveProviderRefsByAccount(account.id).orEmpty()
        return refs.asSequence().mapNotNull { ref ->
            runCatching { fetchSubscription(account, ref) }
                .onFailure { ex ->
                    log.warn("PayPal reconciliation failed to fetch subscription {}: {}", ref, ex.message)
                }
                .getOrNull()
        }
    }

    override fun verifyAndParse(
        account: ProviderAccount,
        rawBody: ByteArray,
        headers: Map<String, String>,
    ): List<IncomingEvent> {
        val transmissionId = headerIgnoreCase(headers, "PAYPAL-TRANSMISSION-ID")
        val transmissionTime = headerIgnoreCase(headers, "PAYPAL-TRANSMISSION-TIME")
        val certUrl = headerIgnoreCase(headers, "PAYPAL-CERT-URL")
        val authAlgo = headerIgnoreCase(headers, "PAYPAL-AUTH-ALGO")
        val transmissionSig = headerIgnoreCase(headers, "PAYPAL-TRANSMISSION-SIG")

        if (transmissionId == null || transmissionTime == null || certUrl == null || authAlgo == null || transmissionSig == null) {
            throw BadRequestException(
                "invalid_webhook_signature",
                "Missing required PayPal webhook signature headers",
            )
        }

        val payloadStr = rawBody.toString(Charsets.UTF_8)
        val eventNode = try {
            objectMapper.readTree(payloadStr)
        } catch (ex: Exception) {
            throw BadRequestException("invalid_webhook_payload", "Malformed PayPal webhook payload: ${ex.message}")
        }

        val webhookId = secretResolver.resolve(account.secretRef, "WEBHOOK_ID")
        val verifyRequest = mapOf(
            "transmission_id" to transmissionId,
            "transmission_time" to transmissionTime,
            "cert_url" to certUrl,
            "auth_algo" to authAlgo,
            "transmission_sig" to transmissionSig,
            "webhook_id" to webhookId,
            "webhook_event" to eventNode,
        )

        val verifyResp = postJson(
            account = account,
            path = "/v1/notifications/verify-webhook-signature",
            body = verifyRequest,
            operation = "verifyWebhookSignature",
        )
        val status = verifyResp.path("verification_status").asString(null)
        if (!"SUCCESS".equals(status, ignoreCase = true)) {
            throw BadRequestException("invalid_webhook_signature", "Invalid PayPal webhook signature")
        }

        val eventId = eventNode.path("id").asString(null)?.ifBlank { null }
            ?: throw BadRequestException("invalid_webhook_payload", "Missing PayPal webhook event id")
        val eventType = eventNode.path("event_type").asString(null)?.ifBlank { null }
            ?: throw BadRequestException("invalid_webhook_payload", "Missing PayPal webhook event_type")
        val createdAt = parseInstant(eventNode.path("create_time").asString(null)) ?: Instant.now()
        val resourceNode = eventNode.path("resource")

        val (kind, resourceRef) = classifyEvent(eventType, resourceNode)

        return listOf(
            IncomingEvent(
                eventId = eventId,
                eventType = eventType,
                kind = kind,
                resourceRef = resourceRef,
                providerCreatedAt = createdAt,
                rawPayloadJson = payloadStr,
            )
        )
    }

    internal fun classifyEvent(eventType: String, resource: JsonNode): Pair<EventKind, String?> =
        when (eventType) {
            "BILLING.SUBSCRIPTION.ACTIVATED" -> {
                val subId = resource.path("id").asString(null)?.ifBlank { null }
                if (subId != null) EventKind.CHECKOUT_COMPLETED to subId else EventKind.IGNORED to null
            }

            "BILLING.SUBSCRIPTION.CREATED",
            "BILLING.SUBSCRIPTION.UPDATED",
            "BILLING.SUBSCRIPTION.CANCELLED",
            "BILLING.SUBSCRIPTION.SUSPENDED",
            "BILLING.SUBSCRIPTION.EXPIRED",
            "BILLING.SUBSCRIPTION.RE-ACTIVATED",
            -> {
                val subId = resource.path("id").asString(null)?.ifBlank { null }
                if (subId != null) EventKind.SUBSCRIPTION_CHANGED to subId else EventKind.IGNORED to null
            }

            "PAYMENT.SALE.COMPLETED" -> {
                val subId = resource.path("billing_agreement_id").asString(null)?.ifBlank { null }
                if (subId != null) EventKind.SUBSCRIPTION_CHANGED to subId else EventKind.IGNORED to null
            }

            "BILLING.SUBSCRIPTION.PAYMENT.FAILED" -> {
                val subId = resource.path("id").asString(null)?.ifBlank { null }
                if (subId != null) EventKind.PAYMENT_FAILED to subId else EventKind.IGNORED to null
            }

            else -> EventKind.IGNORED to null
        }

    internal fun toSnapshot(node: JsonNode): SubscriptionSnapshot {
        val providerRef = node.path("id").asString(null)?.ifBlank { null }
            ?: throw ProviderException("PayPal subscription response missing id")
        val planId = node.path("plan_id").asString(null)?.ifBlank { null }
            ?: throw ProviderException("PayPal subscription $providerRef missing plan_id")

        val customId = node.path("custom_id").asString(null)?.ifBlank { null }
        val payerId = node.path("subscriber").path("payer_id").asString(null)?.ifBlank { null }
        val providerCustomerId = payerId ?: customId ?: "unknown"

        val status = mapStatus(node.path("status").asString(null))
        val quantity = node.path("quantity").asString(null)?.toIntOrNull()?.coerceAtLeast(1) ?: 1

        val billingInfo = node.path("billing_info")
        val periodStart = parseInstant(billingInfo.path("last_payment").path("time").asString(null))
            ?: parseInstant(node.path("start_time").asString(null))
        val periodEnd = parseInstant(billingInfo.path("next_billing_time").asString(null))
        val statusUpdateTime = parseInstant(node.path("status_update_time").asString(null))
        val updateTime = parseInstant(node.path("update_time").asString(null))
            ?: statusUpdateTime
            ?: Instant.now()

        val canceledAt = if (status == SubscriptionStatus.CANCELED) statusUpdateTime else null
        val endedAt = if (status == SubscriptionStatus.CANCELED || status == SubscriptionStatus.EXPIRED) {
            statusUpdateTime
        } else {
            null
        }

        return SubscriptionSnapshot(
            providerRef = providerRef,
            providerCustomerId = providerCustomerId,
            customerUlid = customId,
            providerPriceId = planId,
            status = status,
            quantity = quantity,
            collectionMethod = CollectionMethod.CHARGE_AUTOMATICALLY,
            currentPeriodStart = periodStart,
            currentPeriodEnd = periodEnd,
            trialEnd = null,
            cancelAtPeriodEnd = false,
            canceledAt = canceledAt,
            endedAt = endedAt,
            providerUpdatedAt = updateTime,
        )
    }

    private fun mapStatus(raw: String?): SubscriptionStatus =
        when (raw?.uppercase()) {
            "APPROVAL_PENDING", "APPROVED" -> SubscriptionStatus.INCOMPLETE
            "ACTIVE" -> SubscriptionStatus.ACTIVE
            "SUSPENDED" -> SubscriptionStatus.PAUSED
            "CANCELLED" -> SubscriptionStatus.CANCELED
            "EXPIRED" -> SubscriptionStatus.EXPIRED
            else -> SubscriptionStatus.INCOMPLETE
        }

    private fun resolveApiBase(account: ProviderAccount): String {
        val override = runCatching { secretResolver.resolve(account.secretRef, "API_BASE") }.getOrNull()
        return (override?.takeIf { it.isNotBlank() } ?: defaultApiBase).trimEnd('/')
    }

    private fun getAccessToken(account: ProviderAccount): String {
        val cacheKey = "${account.secretRef}@${resolveApiBase(account)}"
        val now = Instant.now()
        val cached = tokenCache[cacheKey]
        if (cached != null && now.isBefore(cached.expiresAt)) {
            return cached.token
        }

        val clientId = secretResolver.resolve(account.secretRef, "CLIENT_ID")
        val clientSecret = secretResolver.resolve(account.secretRef, "CLIENT_SECRET")
        val basicAuth = Base64.getEncoder()
            .encodeToString("$clientId:$clientSecret".toByteArray(Charsets.UTF_8))

        val form = LinkedMultiValueMap<String, String>()
        form.add("grant_type", "client_credentials")

        val bodyStr = try {
            RestClient.builder()
                .baseUrl(resolveApiBase(account))
                .build()
                .post()
                .uri("/v1/oauth2/token")
                .header(HttpHeaders.AUTHORIZATION, "Basic $basicAuth")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .body(form)
                .retrieve()
                .body(String::class.java)
                ?: throw ProviderException("PayPal OAuth2 token response was empty")
        } catch (ex: RestClientResponseException) {
            throw ProviderException("PayPal OAuth2 token request failed (${ex.statusCode}): ${ex.responseBodyAsString}", ex)
        } catch (ex: Exception) {
            if (ex is ProviderException) throw ex
            throw ProviderException("PayPal OAuth2 token request failed: ${ex.message}", ex)
        }

        val json = objectMapper.readTree(bodyStr)
        val accessToken = json.path("access_token").asString(null)?.ifBlank { null }
            ?: throw ProviderException("PayPal OAuth2 response missing access_token")
        val expiresIn = json.path("expires_in").asLong(300L).coerceAtLeast(60L)
        val safeTtlSeconds = (expiresIn - 60L).coerceAtLeast(30L)

        tokenCache[cacheKey] = CachedToken(accessToken, now.plusSeconds(safeTtlSeconds))
        return accessToken
    }

    private fun getJson(account: ProviderAccount, path: String, operation: String): JsonNode {
        val token = getAccessToken(account)
        val bodyStr = try {
            RestClient.builder()
                .baseUrl(resolveApiBase(account))
                .build()
                .get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(String::class.java)
                ?: throw ProviderException("PayPal $operation returned empty body")
        } catch (ex: RestClientResponseException) {
            throw ProviderException("PayPal $operation failed (${ex.statusCode}): ${ex.responseBodyAsString}", ex)
        } catch (ex: Exception) {
            if (ex is ProviderException) throw ex
            throw ProviderException("PayPal $operation failed: ${ex.message}", ex)
        }
        return objectMapper.readTree(bodyStr)
    }

    private fun postJson(account: ProviderAccount, path: String, body: Any, operation: String): JsonNode {
        val token = getAccessToken(account)
        val serialized = objectMapper.writeValueAsString(body)
        val bodyStr = try {
            RestClient.builder()
                .baseUrl(resolveApiBase(account))
                .build()
                .post()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(serialized)
                .retrieve()
                .body(String::class.java)
                ?: throw ProviderException("PayPal $operation returned empty body")
        } catch (ex: RestClientResponseException) {
            throw ProviderException("PayPal $operation failed (${ex.statusCode}): ${ex.responseBodyAsString}", ex)
        } catch (ex: Exception) {
            if (ex is ProviderException) throw ex
            throw ProviderException("PayPal $operation failed: ${ex.message}", ex)
        }
        return objectMapper.readTree(bodyStr)
    }

    private fun postNoContent(account: ProviderAccount, path: String, body: Any, operation: String) {
        val token = getAccessToken(account)
        val serialized = objectMapper.writeValueAsString(body)
        try {
            RestClient.builder()
                .baseUrl(resolveApiBase(account))
                .build()
                .post()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(serialized)
                .retrieve()
                .toBodilessEntity()
        } catch (ex: RestClientResponseException) {
            throw ProviderException("PayPal $operation failed (${ex.statusCode}): ${ex.responseBodyAsString}", ex)
        } catch (ex: Exception) {
            if (ex is ProviderException) throw ex
            throw ProviderException("PayPal $operation failed: ${ex.message}", ex)
        }
    }

    private fun headerIgnoreCase(headers: Map<String, String>, name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.ifBlank { null }

    private fun parseInstant(raw: String?): Instant? =
        raw?.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it) }.getOrNull() }

    private data class CachedToken(
        val token: String,
        val expiresAt: Instant,
    )
}
