# Subscriptions & Entitlements

Keshier mirrors every subscription from the payment provider and exposes a single, aggregated **entitlements** endpoint so your application never has to reimplement billing rules.

---

## Cumulative, Independent Subscriptions

Within a product, a customer can hold **multiple independent subscriptions** at the same time (for example, a base plan plus an add-on plan).

- Each subscription maps **1:1** to a subscription in the payment provider (`UNIQUE (provider_account_id, provider_ref)`).
- Each subscription has its own billing cycle and independent cancellation lifecycle.
- A customer **cannot** hold two live subscriptions to the exact same `plan` at the same time — enforced by a partial unique index on `(customer_id, plan_id)` for live statuses (`active`, `trialing`, `past_due`, `paused`).

---

## Subscription Lifecycle Statuses

| Status | Live? | Grants Access? | Meaning |
| :--- | :---: | :---: | :--- |
| `incomplete` | No | No | Initial payment has not completed yet. |
| `trialing` | Yes | **Yes** | Active trial period. |
| `active` | Yes | **Yes** | Paid and in good standing. |
| `past_due` | Yes | **Conditional** | Payment failed; grants access for up to `plan.past_due_grace_days` days while the provider retries. |
| `paused` | Yes | No | Subscription is temporarily paused. |
| `canceled` | No | No | Subscription has been canceled and ended. |
| `expired` | No | No | Subscription ended naturally without renewal. |

!!! info "Grace period for `past_due` subscriptions"
    When a renewal payment fails, the provider marks the subscription `past_due` and begins smart retries. Keshier continues granting access for `plan.past_due_grace_days` days so legitimate users aren't abruptly locked out while their card is retried.

---

## Defining Plan `features` (Entitlements JSON)

Instead of hardcoding `if (plan == "pro")` checks inside your app, declare what each plan unlocks in its `features` JSON. Your application simply reads the aggregated result from `GET /entitlements`.

```json
{
  "flags": {
    "no_ads": true,
    "export_hd": true
  },
  "limits": {
    "max_projects": { "value": 10, "merge": "sum" },
    "max_resolution": { "value": 2160, "merge": "max" }
  }
}
```

- **`flags`** — Boolean on/off feature switches (`true`/`false`) using any key names your app understands. If a customer holds multiple active subscriptions (e.g., a base plan + an add-on), a flag is `true` if **any** active plan grants it.
- **`limits`** — Numeric quotas, each with an integer `value` and a `merge` strategy defining how Keshier combines them when a customer has multiple active subscriptions in the same product:

| `merge` | Behavior | Example |
| :--- | :--- | :--- |
| `"sum"` | **Adds** values together | Pro plan (`10` projects) + Add-on (`+5` projects) → **`15`** |
| `"max"` | Keeps the **highest** value | Basic (`1080`p) + Pro (`2160`p) → **`2160`** |
| `"min"` | Keeps the **lowest** value | Lowest cooldown / rate limit across plans |

*(On `per_seat` plans, Keshier also automatically sums `subscription.quantity` into `limits.seats`.)*

---

## Aggregated Entitlements (`GET /entitlements`)

Your product's primary integration point is:

```http
GET /v1/products/{product}/customers/{customerId}/entitlements
```

Example response:

```json
{
  "customerId": "01J9ZQ3X8K4M2N7P5R6T0VWXYZ",
  "hasAccess": true,
  "validUntil": "2027-03-01T00:00:00Z",
  "subscriptions": [
    {
      "id": "3c1e7b44-9a2d-4c88-a76f-11b82f9d4c21",
      "plan": "b2b_team",
      "status": "active",
      "seats": 120,
      "currentPeriodEnd": "2027-03-01T00:00:00Z",
      "cancelAtPeriodEnd": false
    }
  ],
  "features": {
    "flags": {
      "team_dashboard": true,
      "export_hd": true
    },
    "limits": {
      "seats": 120,
      "extra_projects": 10
    }
  }
}
```

### Aggregation Rules

1. **Eligible subscriptions:** only subscriptions in `active`, `trialing`, or within `past_due_grace_days` of `past_due` contribute to entitlements.
2. **`hasAccess`:** `true` if at least one eligible subscription exists; otherwise `false`.
3. **`validUntil`:** the latest `current_period_end` across all eligible subscriptions.
4. **`features.flags`:** boolean union across all eligible plans (`true` if any active plan grants the flag).
5. **`features.limits`:** combined using each limit's declared `merge` rule (`sum`, `max`, or `min`).
6. **`seats`:** populated from `subscription.quantity` on `per_seat` plans.

---

## Managing Subscriptions via API

| Action | Endpoint | Notes |
| :--- | :--- | :--- |
| **Cancel** | `POST .../subscriptions/{id}/cancel` | Defaults to `{"atPeriodEnd": true}` so the customer keeps access until the end of the paid period. |
| **Resume** | `POST .../subscriptions/{id}/resume` | Reverts a scheduled end-of-period cancellation. |
| **Update seats** | `PATCH .../subscriptions/{id}` | Updates `quantity` (`>= 1`). Only allowed on `per_seat` plans when the provider supports `Capability.SEATS`. |

All mutating operations call the provider first, immediately fetch the updated snapshot, and synchronize Keshier's local mirror before returning the updated `SubscriptionDto`.

---

## Recommended Caching Strategy

!!! tip "Cache entitlements briefly in your product"
    In normal application traffic, cache the `GET /entitlements` response in your product's backend for **a few minutes** (e.g., 2–5 minutes in Redis or in-memory cache).

    **Exception:** on your post-checkout `successUrl` landing page, bypass the cache so your user sees their new access as soon as the webhook finishes processing.
