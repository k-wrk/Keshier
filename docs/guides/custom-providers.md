# Payment Providers & Roadmap

Keshier's domain never imports provider-specific classes. Adding a new payment provider requires implementing a single interface: `BillingProvider`. **No product code needs to change.**

---

## Provider Support Matrix

| Provider | Status | Target Region / Methods | Planned Capabilities |
| :--- | :--- | :--- | :--- |
| **Stripe** | :lucide-check-circle: **Implemented** | Global — Cards, SEPA, ACH, Invoices | `HOSTED_CHECKOUT`, `SEATS`, `SEND_INVOICE`, `TRIAL`, `PRORATION` |
| **PayPal** | :lucide-clock: **Planned** | Global — PayPal Wallet & Cards | `HOSTED_CHECKOUT`, `TRIAL` |
| **PagBank / PagSeguro** | :lucide-clock: **Planned** | Brazil — Pix, Boleto, Local Cards | `HOSTED_CHECKOUT`, `PIX`, `BOLETO` |
| **Mercado Pago** | :lucide-clock: **Planned** | Latin America — Pix, Local Cards, Subscriptions | `HOSTED_CHECKOUT`, `PIX` |
| **Paddle** | :lucide-clock: **Planned** | Global — Merchant of Record (Tax/VAT) | `HOSTED_CHECKOUT`, `SEATS`, `TRIAL` |

!!! tip "Want to contribute a provider adapter?"
    Check out the [Contributing Guide](https://github.com/k-wrk/Keshier/blob/main/CONTRIBUTING.md) and follow the checklist below — PRs for new `BillingProvider` adapters are very welcome!

---

## The `BillingProvider` Interface

Defined in `com.keshier.providers.BillingProvider`:

```kotlin
interface BillingProvider {
    val key: String                         // e.g. "stripe", "paypal", "pagseguro"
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
```

### Capabilities

Declare what your provider honestly supports via `Capability`:

```kotlin
enum class Capability {
    HOSTED_CHECKOUT,
    SEATS,
    SEND_INVOICE,
    PIX,
    BOLETO,
    TRIAL,
    PRORATION,
}
```

The core uses `capabilities` instead of `if (provider == "stripe")` checks. For example, `CheckoutService` and `SubscriptionService` automatically reject per-seat operations if `Capability.SEATS` is not declared.

---

## Event Normalization (`EventKind`)

Your `verifyAndParse` implementation must:

1. Verify the provider's webhook signature using the **raw bytes** (`rawBody`) and `headers`. Throw `BadRequestException` if invalid.
2. Map provider-specific event types into Keshier's neutral `EventKind`:

| `EventKind` | Meaning |
| :--- | :--- |
| `CHECKOUT_COMPLETED` | Checkout succeeded (links checkout to the resulting subscription). |
| `SUBSCRIPTION_CHANGED` | Subscription created, renewed, updated, or canceled. |
| `PAYMENT_FAILED` | A recurring payment attempt failed. |
| `IGNORED` | Event is not relevant to subscription state. |

!!! tip "Works even with notification-only webhooks"
    Some regional providers (e.g., PagSeguro / PagBank) send webhooks containing only a notification ID without a full subscription payload. Because Keshier always calls `fetchSubscription(...)` during worker processing, notification-only webhooks work out of the box with no special-case code.

---

## Step-by-Step Checklist

1. **Create a provider package** under `src/main/kotlin/com/keshier/providers/<name>/` and register a Spring `@Component` implementing `BillingProvider`. `ProviderRegistry` automatically discovers it by `key`.
2. **Resolve secrets via `SecretResolver`** (never hardcode keys or read raw `System.getenv` directly).
3. **Map statuses and events** cleanly into `SubscriptionStatus` and `EventKind`.
4. **Update the database `CHECK` constraint** in a new Flyway migration (e.g., `V4__add_<provider>.sql`, using the next sequential version) to allow the new `provider` value on `provider_account.provider`.
5. **Write WireMock tests** following `StripeProviderWireMockTest` covering signature verification, checkout creation, snapshot fetching, and status mapping.
6. **Configure `provider_account` and `plan_price`** rows for your new provider account and register `/webhooks/<provider>/<account>` in the provider's dashboard.

---

## Provider Routing

When a product calls `POST .../checkout-sessions`, Keshier selects the matching `plan_price` by filtering active prices for the plan on `(currency, interval)` and optional `provider`. Because every `plan_price` already points to a specific `provider_account`, routing BRL/Pix traffic to one provider and USD/Card traffic to another is purely data-driven.
