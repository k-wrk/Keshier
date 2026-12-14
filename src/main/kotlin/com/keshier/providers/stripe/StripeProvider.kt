package com.keshier.providers.stripe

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
import com.stripe.StripeClient
import com.stripe.exception.SignatureVerificationException
import com.stripe.model.Subscription
import com.stripe.net.Webhook
import com.stripe.param.CustomerCreateParams
import com.stripe.param.SubscriptionCancelParams
import com.stripe.param.SubscriptionListParams
import com.stripe.param.SubscriptionUpdateParams
import com.stripe.param.checkout.SessionCreateParams
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.time.Instant

@Component
class StripeProvider(
    private val secretResolver: SecretResolver,
    private val objectMapper: ObjectMapper,
    @Value("\${keshier.providers.stripe.api-base:https://api.stripe.com}")
    private val apiBase: String = "https://api.stripe.com",
) : BillingProvider {

    override val key: String = "stripe"

    override val capabilities: Set<Capability> = setOf(
        Capability.HOSTED_CHECKOUT,
        Capability.SEATS,
        Capability.SEND_INVOICE,
        Capability.TRIAL,
        Capability.PRORATION,
    )

    override fun ensureCustomer(account: ProviderAccount, customer: Customer): ProviderCustomerRef {
        val client = clientFor(account)
        val params = CustomerCreateParams.builder()
            .setEmail(customer.email)
            .apply {
                customer.name?.let { setName(it) }
                putMetadata("keshier_customer_id", customer.id)
            }
            .build()

        val created = runCatching { client.v1().customers().create(params) }
            .getOrElse { throw ProviderException("Stripe createCustomer failed: ${it.message}", it) }

        return ProviderCustomerRef(providerCustomerId = created.id)
    }

    override fun createCheckout(account: ProviderAccount, request: CheckoutRequest): CheckoutLink {
        val client = clientFor(account)
        val params = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
            .setCustomer(request.providerCustomerId)
            .setClientReferenceId(request.customerId)
            .setSuccessUrl(request.successUrl)
            .setCancelUrl(request.cancelUrl)
            .addLineItem(
                SessionCreateParams.LineItem.builder()
                    .setPrice(request.providerPriceId)
                    .setQuantity(request.quantity.toLong())
                    .build()
            )
            .setSubscriptionData(
                SessionCreateParams.SubscriptionData.builder()
                    .putMetadata("keshier_customer_id", request.customerId)
                    .apply { request.metadata.forEach { (k, v) -> putMetadata(k, v) } }
                    .build()
            )
            .putMetadata("keshier_customer_id", request.customerId)
            .apply { request.metadata.forEach { (k, v) -> putMetadata(k, v) } }
            .build()

        val session = runCatching { client.v1().checkout().sessions().create(params) }
            .getOrElse { throw ProviderException("Stripe createCheckout failed: ${it.message}", it) }

        return CheckoutLink(
            url = session.url ?: throw ProviderException("Stripe Checkout session returned null URL"),
            providerSessionId = session.id,
        )
    }

    override fun cancelSubscription(account: ProviderAccount, providerRef: String, atPeriodEnd: Boolean) {
        val client = clientFor(account)
        runCatching {
            if (atPeriodEnd) {
                val params = SubscriptionUpdateParams.builder()
                    .setCancelAtPeriodEnd(true)
                    .build()
                client.v1().subscriptions().update(providerRef, params)
            } else {
                client.v1().subscriptions().cancel(providerRef, SubscriptionCancelParams.builder().build())
            }
        }.getOrElse { throw ProviderException("Stripe cancelSubscription failed: ${it.message}", it) }
    }

    override fun resumeSubscription(account: ProviderAccount, providerRef: String) {
        val client = clientFor(account)
        runCatching {
            val params = SubscriptionUpdateParams.builder()
                .setCancelAtPeriodEnd(false)
                .build()
            client.v1().subscriptions().update(providerRef, params)
        }.getOrElse { throw ProviderException("Stripe resumeSubscription failed: ${it.message}", it) }
    }

    override fun updateQuantity(account: ProviderAccount, providerRef: String, quantity: Int) {
        val client = clientFor(account)
        runCatching {
            val current = client.v1().subscriptions().retrieve(providerRef)
            val firstItem = current.items?.data?.firstOrNull()
                ?: throw ProviderException("Stripe subscription $providerRef has no items")
            val params = SubscriptionUpdateParams.builder()
                .addItem(
                    SubscriptionUpdateParams.Item.builder()
                        .setId(firstItem.id)
                        .setQuantity(quantity.toLong())
                        .build()
                )
                .build()
            client.v1().subscriptions().update(providerRef, params)
        }.getOrElse {
            if (it is ProviderException) throw it
            throw ProviderException("Stripe updateQuantity failed: ${it.message}", it)
        }
    }

    override fun fetchSubscription(account: ProviderAccount, providerRef: String): SubscriptionSnapshot {
        val client = clientFor(account)
        val sub = runCatching { client.v1().subscriptions().retrieve(providerRef) }
            .getOrElse { throw ProviderException("Stripe fetchSubscription failed: ${it.message}", it) }
        return toSnapshot(sub)
    }

    override fun listSubscriptions(account: ProviderAccount, since: Instant?): Sequence<SubscriptionSnapshot> {
        val client = clientFor(account)
        val builder = SubscriptionListParams.builder()
            .setStatus(SubscriptionListParams.Status.ALL)
            .setLimit(100L)
        if (since != null) {
            builder.setCreated(
                SubscriptionListParams.Created.builder()
                    .setGte(since.epochSecond)
                    .build()
            )
        }
        val collection = runCatching { client.v1().subscriptions().list(builder.build()) }
            .getOrElse { throw ProviderException("Stripe listSubscriptions failed: ${it.message}", it) }

        return collection.autoPagingIterable().asSequence().map { toSnapshot(it) }
    }

    override fun verifyAndParse(
        account: ProviderAccount,
        rawBody: ByteArray,
        headers: Map<String, String>,
    ): List<IncomingEvent> {
        val sigHeader = headers.entries.firstOrNull { it.key.equals("Stripe-Signature", ignoreCase = true) }?.value
            ?: throw BadRequestException("invalid_webhook_signature", "Missing Stripe-Signature header")

        val webhookSecret = secretResolver.resolve(account.secretRef, "WEBHOOK_SECRET")
        val payloadStr = rawBody.toString(Charsets.UTF_8)

        val event = try {
            Webhook.constructEvent(payloadStr, sigHeader, webhookSecret)
        } catch (ex: SignatureVerificationException) {
            throw BadRequestException("invalid_webhook_signature", "Invalid Stripe webhook signature")
        } catch (ex: Exception) {
            throw BadRequestException("invalid_webhook_payload", "Malformed Stripe webhook payload: ${ex.message}")
        }

        val root = objectMapper.readTree(payloadStr)
        val dataObj = root.path("data").path("object")
        val (kind, resourceRef) = classifyEvent(event.type, dataObj)

        return listOf(
            IncomingEvent(
                eventId = event.id,
                eventType = event.type,
                kind = kind,
                resourceRef = resourceRef,
                providerCreatedAt = Instant.ofEpochSecond(event.created),
                rawPayloadJson = payloadStr,
            )
        )
    }

    internal fun classifyEvent(eventType: String, dataObj: JsonNode): Pair<EventKind, String?> =
        when (eventType) {
            "checkout.session.completed" -> {
                val subId = dataObj.path("subscription").asString(null)?.ifBlank { null }
                if (subId != null) EventKind.CHECKOUT_COMPLETED to subId else EventKind.IGNORED to null
            }

            "customer.subscription.created",
            "customer.subscription.updated",
            "customer.subscription.deleted",
            "customer.subscription.paused",
            "customer.subscription.resumed",
            -> {
                val subId = dataObj.path("id").asString(null)?.ifBlank { null }
                if (subId != null) EventKind.SUBSCRIPTION_CHANGED to subId else EventKind.IGNORED to null
            }

            "invoice.paid" -> {
                val subId = extractInvoiceSubscriptionId(dataObj)
                if (subId != null) EventKind.SUBSCRIPTION_CHANGED to subId else EventKind.IGNORED to null
            }

            "invoice.payment_failed" -> {
                val subId = extractInvoiceSubscriptionId(dataObj)
                if (subId != null) EventKind.PAYMENT_FAILED to subId else EventKind.IGNORED to null
            }

            else -> EventKind.IGNORED to null
        }

    private fun extractInvoiceSubscriptionId(invoiceObj: JsonNode): String? {
        // Supports both legacy `invoice.subscription` and newer `invoice.parent.subscription_details.subscription`
        val direct = invoiceObj.path("subscription").asString(null)?.ifBlank { null }
        if (direct != null) return direct
        return invoiceObj.path("parent").path("subscription_details").path("subscription")
            .asString(null)?.ifBlank { null }
    }

    private fun toSnapshot(sub: Subscription): SubscriptionSnapshot {
        val firstItem = sub.items?.data?.firstOrNull()
            ?: throw ProviderException("Stripe subscription ${sub.id} has no items")
        val priceId = firstItem.price?.id
            ?: throw ProviderException("Stripe subscription ${sub.id} item has no price id")

        val periodStart = firstItem.currentPeriodStart?.let { Instant.ofEpochSecond(it) }
        val periodEnd = firstItem.currentPeriodEnd?.let { Instant.ofEpochSecond(it) }

        return SubscriptionSnapshot(
            providerRef = sub.id,
            providerCustomerId = sub.customer,
            customerUlid = sub.metadata?.get("keshier_customer_id"),
            providerPriceId = priceId,
            status = mapStatus(sub.status),
            quantity = (firstItem.quantity ?: 1L).toInt().coerceAtLeast(1),
            collectionMethod = mapCollectionMethod(sub.collectionMethod),
            currentPeriodStart = periodStart,
            currentPeriodEnd = periodEnd,
            trialEnd = sub.trialEnd?.let { Instant.ofEpochSecond(it) },
            cancelAtPeriodEnd = sub.cancelAtPeriodEnd ?: false,
            canceledAt = sub.canceledAt?.let { Instant.ofEpochSecond(it) },
            endedAt = sub.endedAt?.let { Instant.ofEpochSecond(it) },
            providerUpdatedAt = Instant.now(),
        )
    }

    internal fun mapStatus(stripeStatus: String?): SubscriptionStatus =
        when (stripeStatus) {
            "incomplete" -> SubscriptionStatus.INCOMPLETE
            "incomplete_expired" -> SubscriptionStatus.EXPIRED
            "trialing" -> SubscriptionStatus.TRIALING
            "active" -> SubscriptionStatus.ACTIVE
            "past_due", "unpaid" -> SubscriptionStatus.PAST_DUE
            "paused" -> SubscriptionStatus.PAUSED
            "canceled" -> SubscriptionStatus.CANCELED
            else -> throw ProviderException("Unknown Stripe subscription status: $stripeStatus")
        }

    private fun mapCollectionMethod(method: String?): CollectionMethod =
        when (method) {
            "send_invoice" -> CollectionMethod.SEND_INVOICE
            else -> CollectionMethod.CHARGE_AUTOMATICALLY
        }

    private fun clientFor(account: ProviderAccount): StripeClient {
        val apiKey = secretResolver.resolve(account.secretRef, "API_KEY")
        return StripeClient.builder()
            .setApiKey(apiKey)
            .setApiBase(apiBase)
            .build()
    }
}
