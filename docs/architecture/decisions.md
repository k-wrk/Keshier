# Architectural Decisions (ADRs)

This page records the key architectural decisions made for Keshier, along with open questions and the future roadmap.

---

## Decided (ADRs)

| ID | Decision | Rationale |
| :--- | :--- | :--- |
| **D1** | **Standalone service** shared by multiple products | Centralizes billing without coupling to any single application. |
| **D2** | **Kotlin + Spring Boot** | Mature ecosystem (Flyway, Security, Actuator, Testcontainers) outweighs marginally lower memory usage of lighter frameworks. |
| **D3** | **PostgreSQL** (not NoSQL/Firestore) | Relational integrity, cross-product reporting, Flyway migrations, and cloud portability. |
| **D4** | **Portable deployment** (Docker + standard PostgreSQL) | Switch hosting providers without rewriting code. |
| **D5** | **Multi-provider** behind `BillingProvider` | Stripe first; PayPal, PagSeguro, and others later without touching products. |
| **D6** | **Provider is the source of truth**; Keshier mirrors | Eliminates billing ledger divergence. |
| **D7** | **Snapshot sync** instead of event diffs | Resilient to duplicated and out-of-order webhooks. |
| **D8** | **PostgreSQL-backed queues** (`FOR UPDATE SKIP LOCKED`) | No external broker dependency; runs identically anywhere. |
| **D9** | **Transactional outbox** for outbound notifications *(Phase 2, see D24)* | Atomicity between state changes and product notifications. |
| **D10** | **Independent, cumulative subscriptions** per customer | Customers can stack multiple subscription types with independent lifecycles. |
| **D11** | **Separated `plan` and `plan_price`** | Currency, interval, and provider variations do not proliferate plan types. |
| **D12** | **1:1 provider subscription per Keshier subscription** | Clean independent cancellation and simple mapping. |
| **D13** | ~~Customer per product~~ **Superseded by D21** | Replaced once single global customer account was established. |
| **D14** | **Unified B2C & B2B model** (`segment`, `billing_model`, `quantity`, `collection_method`) | Avoids maintaining two separate billing systems. |
| **D15** | **Entitlements aggregated in Keshier** with per-limit merge rules | Products only consume the final result. |
| **D16** | **`provider_account` entity** instead of bare provider strings | Supports single or multiple accounts per provider seamlessly. |
| **D17** | **`text` + `CHECK`** instead of PostgreSQL `ENUM` | Simplifies schema evolution in Flyway migrations. |
| **D18** | **Minor-unit integers** + ISO-4217 currency | Prevents floating-point rounding errors. |
| **D19** | **Dedicated repository** independent of products | Separate release lifecycle and CI/CD. |
| **D20** | **Isolated infrastructure** | Payment credentials never share servers or `.env` files with product apps. |
| **D21** | **Global customer with Keshier-generated ULID** and unique email | One customer and payment method shared across all products. |
| **D22** | **Strict product isolation** per API client | Shared customers never leak subscriptions across products. |
| **D23** | **"License" = access right** (no license keys) | Products query `GET /entitlements` and enforce locally. |
| **D24** | **MVP without outbound events** | Products pull `GET /entitlements` with short cache; outbox dispatcher comes in Phase 2. |
| **D25** | **Keshier owns ULID generation** | Guarantees a single canonical customer ID across all products. |
| **D26** | **No custom billing portal** | Cancellation via API; failed payment recovery handled by provider emails/Smart Retries. |
| **D27** | **Lean MVP scope** | No invoices table, no portal, no outbox, no `checkout_session` table (`client_reference_id` + metadata link webhooks directly). |

---

## Open Questions & Future Considerations

| ID | Topic | Impact | Current Direction |
| :--- | :--- | :--- | :--- |
| **Q1** | **Stripe account topology** (single vs. per-product/country) | Accounting, risk, tax | `provider_account` supports both; a single account is the natural default with global customers (D21). |
| **Q2** | **Tax invoicing (NF-e / NFS-e)** | Fiscal compliance | Keep outside Keshier; integrate a dedicated fiscal emitter via paid-invoice events. |
| **Q3** | **B2B seat vs. flat org pricing** | `quantity` handling | Both are supported via `billing_model`. |
| **Q4** | **Proration policy** | Charged amount on mid-cycle changes | Follow provider defaults and document clearly. |
| **Q5** | **Dunning** | Revenue recovery | Delegate to provider (e.g., Stripe Smart Retries); Keshier reflects `past_due` + grace days. |
| **Q6** | **Trials & coupons** | Catalog | Deferred; `trial_end` column already exists on `subscription`. |
| **Q7** | **Refunds** | Support workflows | Performed in provider dashboard; Keshier mirrors resulting state. |
| **Q8** | **Data retention / LGPD** | Compliance | Purge `webhook_event.payload` after 30–90 days while retaining metadata. |
| **Q9** | **API `Idempotency-Key` header** | Safe product retries | Post-MVP enhancement. |
| **Q10** | **Multiple webhook endpoints per product** | Phase 2 outbox delivery | Start with one endpoint per product; add `outbox_delivery` table if needed. |
| **Q14** | **Multi-currency conversion** | Reporting | No automatic conversion; each price stays in its native currency. |
| **Q15** | **Recurring Pix / Boleto** | Async confirmation states | Implement alongside PagSeguro / PagBank adapter. |
| **Q16** | **Production domain** (`billing.<domain>`) | Zero-downtime migrations | Finalize before registering production webhooks. |

---

## Roadmap

1. **MVP *(Completed)*:** Gradle/Spring Boot 4 foundation, Flyway migrations, API Key auth, Stripe adapter, inbound webhook worker, snapshot sync, aggregated entitlements, and scheduled reconciliation.
2. **Production Hardening:** Rehearsed backup/restore, Prometheus dashboards, queue & failure alerts, and operational runbooks.
3. **Second Payment Provider:** Implement PayPal or PagSeguro/PagBank to validate `BillingProvider` abstraction end-to-end.
4. **Phase 2 — Outbound Events:** Transactional `outbox_event` dispatcher with HMAC-signed webhooks (`entitlements.changed`) for instant access revocation.
