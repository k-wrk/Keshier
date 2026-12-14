# Data Model

Keshier's PostgreSQL schema (`V1__init.sql`) uses standard SQL features (`text` + `CHECK` constraints instead of Postgres `ENUM`s for smoother migrations, `bigint` minor units for money, and partial unique indexes for domain invariants).

---

## Entity-Relationship Diagram

![Keshier Entity-Relationship Diagram](../assets/diagrams/data-model-er.svg)

---

## Package Architecture

| Package | Responsibility |
| :--- | :--- |
| `catalog` | Products, plans, prices, and provider accounts |
| `customers` | Global customer directory (ULID + email) and provider customer references |
| `subscriptions` | Subscription mirror, snapshot sync, and entitlement aggregation |
| `checkout` | Hosted checkout session orchestration |
| `providers` | `BillingProvider` interface, `ProviderRegistry`, and adapters (`stripe`, ...) |
| `ingest` | Inbound webhook controller, signature verification, queue repository, and worker |
| `reconcile` | Scheduled reconciliation job against active provider accounts |
| `security` | API key authentication filter and `ProductAccessGuard` |
| `common` | Shared properties, `SecretResolver`, and RFC 9457 exception handling |

Dependency rule: domain packages never import concrete provider adapters. Domain defines `BillingProvider`; adapters implement it.

---

## Tables Reference

All tables include `created_at`; mutable tables also include `updated_at`.

| Table | Key Columns | Constraints & Indexes |
| :--- | :--- | :--- |
| `product` | `id` (uuid), `key`, `name`, `active` | `UNIQUE (key)` |
| `provider_account` | `id` (uuid), `provider`, `key`, `display_name`, `country`, `secret_ref`, `active` | `UNIQUE (provider, key)`; `CHECK (provider IN (...))` |
| `plan` | `id` (uuid), `product_id`, `key`, `name`, `segment`, `billing_model`, `group_key?`, `features` (jsonb), `past_due_grace_days`, `active` | `UNIQUE (product_id, key)` |
| `plan_price` | `id` (uuid), `plan_id`, `provider_account_id`, `provider_price_id`, `currency`, `interval`, `interval_count`, `amount_minor`, `active` | `UNIQUE (provider_account_id, provider_price_id)` |
| `api_client` | `id` (uuid), `product_id`, `name`, `key_prefix`, `key_hash`, `active` | `UNIQUE (key_hash)` (SHA-256 hex) |
| `customer` | `id` (**ULID, 26 chars**), `email`, `name?`, `tax_id?`, `country?` | `UNIQUE (email)` (lowercase); ULID format validated |
| `customer_provider_ref` | `customer_id`, `provider_account_id`, `provider_customer_id` | `PK (customer_id, provider_account_id)`; `UNIQUE (provider_account_id, provider_customer_id)` |
| `subscription` | `id` (uuid), `customer_id`, `plan_id`, `plan_price_id`, `provider_account_id`, `provider_ref`, `status`, `quantity`, `collection_method`, `current_period_start/end`, `trial_end`, `cancel_at_period_end`, `canceled_at`, `ended_at`, `source_event_at` | `UNIQUE (provider_account_id, provider_ref)`; partial unique index on `(customer_id, plan_id)` for live statuses |
| `webhook_event` | `id` (bigint), `provider_account_id`, `event_id`, `event_type`, `kind`, `resource_ref?`, `payload` (jsonb), `provider_created_at`, `status`, `attempts`, `next_attempt_at`, `last_error`, `received_at`, `processed_at` | `UNIQUE (provider_account_id, event_id)`; partial index on `status = 'received'` |

---

## Integrity & Privacy (LGPD / GDPR)

| Guarantee | Mechanism |
| :--- | :--- |
| No duplicate webhook processing | `UNIQUE (provider_account_id, event_id)` |
| No duplicate mirrored subscriptions | `UNIQUE (provider_account_id, provider_ref)` |
| No duplicate live subscription to the same plan | Partial unique index on `(customer_id, plan_id)` |
| Single global customer per email | `UNIQUE (email)` (lowercase) |
| Delayed webhooks cannot regress state | `snapshot.providerUpdatedAt >= subscription.source_event_at` |

Keshier stores only minimal personal data (email, optional name and tax ID). Raw `webhook_event.payload` JSON should be purged after a retention window (e.g., 30–90 days) while preserving audit metadata.
