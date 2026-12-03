package com.keshier.providers

import com.keshier.catalog.ProviderAccount
import com.keshier.common.BadRequestException
import com.keshier.customers.Customer
import org.springframework.stereotype.Component
import java.time.Instant

enum class Capability {
    HOSTED_CHECKOUT,
    SEATS,
    SEND_INVOICE,
    PIX,
    BOLETO,
    TRIAL,
    PRORATION,
}

enum class SubscriptionStatus(val dbValue: String) {
    INCOMPLETE("incomplete"),
    TRIALING("trialing"),
    ACTIVE("active"),
    PAST_DUE("past_due"),
    PAUSED("paused"),
    CANCELED("canceled"),
    EXPIRED("expired");

    val isLive: Boolean
        get() = this == ACTIVE || this == TRIALING || this == PAST_DUE || this == PAUSED

    companion object {
        fun fromDb(value: String): SubscriptionStatus =
            entries.firstOrNull { it.dbValue == value }
                ?: throw IllegalArgumentException("Unknown subscription status: $value")
    }
}

enum class CollectionMethod(val dbValue: String) {
    CHARGE_AUTOMATICALLY("charge_automatically"),
    SEND_INVOICE("send_invoice");

    companion object {
        fun fromDb(value: String): CollectionMethod =
            entries.firstOrNull { it.dbValue == value }
                ?: throw IllegalArgumentException("Unknown collection_method: $value")
    }
}

enum class EventKind {
    CHECKOUT_COMPLETED,
    SUBSCRIPTION_CHANGED,
    PAYMENT_FAILED,
    IGNORED,
}

data class ProviderCustomerRef(
    val providerCustomerId: String,
)

data class CheckoutRequest(
    val customerId: String,
    val providerCustomerId: String,
    val providerPriceId: String,
    val quantity: Int,
    val successUrl: String,
    val cancelUrl: String,
    val metadata: Map<String, String> = emptyMap(),
)

data class CheckoutLink(
    val url: String,
    val providerSessionId: String? = null,
)

data class SubscriptionSnapshot(
    val providerRef: String,
    val providerCustomerId: String,
    val customerUlid: String?,
    val providerPriceId: String,
    val status: SubscriptionStatus,
    val quantity: Int,
    val collectionMethod: CollectionMethod,
    val currentPeriodStart: Instant?,
    val currentPeriodEnd: Instant?,
    val trialEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
    val canceledAt: Instant?,
    val endedAt: Instant?,
    val providerUpdatedAt: Instant,
)

data class IncomingEvent(
    val eventId: String,
    val eventType: String,
    val kind: EventKind,
    val resourceRef: String?,
    val providerCreatedAt: Instant,
    val rawPayloadJson: String,
)

interface BillingProvider {
    val key: String
    val capabilities: Set<Capability>

    fun ensureCustomer(account: ProviderAccount, customer: Customer): ProviderCustomerRef

    fun createCheckout(account: ProviderAccount, request: CheckoutRequest): CheckoutLink

    fun cancelSubscription(account: ProviderAccount, providerRef: String, atPeriodEnd: Boolean)

    fun resumeSubscription(account: ProviderAccount, providerRef: String)

    fun updateQuantity(account: ProviderAccount, providerRef: String, quantity: Int)

    fun fetchSubscription(account: ProviderAccount, providerRef: String): SubscriptionSnapshot

    fun listSubscriptions(account: ProviderAccount, since: Instant?): Sequence<SubscriptionSnapshot>

    fun verifyAndParse(
        account: ProviderAccount,
        rawBody: ByteArray,
        headers: Map<String, String>,
    ): List<IncomingEvent>
}

@Component
class ProviderRegistry(providers: List<BillingProvider>) {
    private val byKey: Map<String, BillingProvider> = providers.associateBy { it.key.lowercase() }

    fun get(providerKey: String): BillingProvider =
        byKey[providerKey.lowercase()]
            ?: throw BadRequestException("unsupported_provider", "Unsupported billing provider: $providerKey")

    fun listAll(): List<BillingProvider> = byKey.values.sortedBy { it.key }
}
