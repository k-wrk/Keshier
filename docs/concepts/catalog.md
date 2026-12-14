# Catalog (Plans & Prices)

Keshier separates **what a subscriber receives** (`plan`) from **how they pay for it** (`plan_price`). This keeps your domain clean when adding currencies, billing intervals, or payment providers.

---

## Core Catalog Entities

| Entity | Role | Example |
| :--- | :--- | :--- |
| **Product** | An application or service selling subscriptions. | `acme-app`, `studio-pro` |
| **Plan** | *What the customer gets*: segment, billing model, and feature entitlements. | `b2c_pro`, `b2b_team` |
| **Plan Price** | *How the customer pays*: currency, interval, minor-unit amount, and provider price ID. | USD \$19.90/month on `stripe/main` |
| **Provider Account** | A configured account at a payment provider (credentials resolved via `secret_ref`). | `stripe/main`, `paypal/global` |

!!! tip "Monthly and annual are two prices, not two plans"
    If your **Pro** plan is available monthly and annually in both USD and BRL, create **one `plan`** (`pro`) and attach **four `plan_price` rows** to it. Your entitlement logic never needs to care which interval or currency the customer chose.

---

## B2C and B2B in One Unified Model

Keshier supports both individual (B2C) and team/organization (B2B) subscriptions without duplicating tables or workflows:

| Field | B2C (Individuals) | B2B (Organizations) |
| :--- | :--- | :--- |
| **Customer** | The individual person | The organization's billing owner |
| `plan.segment` | `B2C` | `B2B` |
| `plan.billing_model` | `flat` | `flat` or `per_seat` |
| `subscription.quantity` | Always `1` | Number of seats (when `per_seat`) |
| `subscription.collection_method` | `charge_automatically` | `charge_automatically` or `send_invoice` |
| `customer.tax_id` | Optional | Company tax ID (e.g., CNPJ / VAT) |

Seat assignment (which specific users belong to an organization) remains inside your product. Keshier simply tells your product how many seats the organization has paid for.

---

## Modeling Plan Features (`features` JSONB)

Every `plan` stores a `features` JSONB payload describing boolean **flags** and numeric **limits**. Because a customer can hold multiple active subscriptions simultaneously, each limit declares its **merge strategy** (`sum`, `max`, or `min`):

```json
{
  "flags": {
    "export_hd": true,
    "priority_support": true
  },
  "limits": {
    "extra_projects": { "value": 10,   "merge": "sum" },
    "max_resolution": { "value": 1080, "merge": "max" }
  }
}
```

| Merge Strategy | Behavior across multiple active subscriptions | Typical Use Case |
| :--- | :--- | :--- |
| `sum` | Adds values together | Extra projects, storage GB, monthly credits |
| `max` | Takes the highest value | Max video resolution, rate limit tier |
| `min` | Takes the lowest value | Minimum SLA response time |

---

## Querying the Catalog from Your Product

Fetch active plans and prices to render your pricing page dynamically:

```bash
curl -s "http://localhost:8080/v1/products/acme-app/plans?segment=B2C&currency=USD&interval=month" \
  -H "Authorization: Bearer $API_KEY" | jq
```

```json
{
  "plans": [
    {
      "key": "pro",
      "name": "Pro Plan",
      "segment": "B2C",
      "billingModel": "flat",
      "features": {
        "flags": { "export_hd": true },
        "limits": {
          "extra_projects": { "value": 10, "merge": "sum" }
        }
      },
      "prices": [
        {
          "id": "8e3b9f10-4c1a-4b92-9f0a-7e3c5b2a1d44",
          "currency": "USD",
          "interval": "month",
          "intervalCount": 1,
          "amountMinor": 1990,
          "provider": "stripe"
        }
      ]
    }
  ]
}
```

All monetary amounts are represented as integers in **minor units** (`amountMinor = 1990` with `currency = "USD"` means \$19.90) to eliminate floating-point rounding errors.
