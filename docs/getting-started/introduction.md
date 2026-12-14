# Introduction

**Keshier** is an independent, multi-product, multi-provider billing and subscription service built with **Kotlin**, **Spring Boot 4 (Java 25)**, and **PostgreSQL**.

Its core goal is simple: **decouple your applications from payment providers**. Products that integrate with Keshier never import Stripe, PayPal, or PagSeguro SDKs, never store payment provider API keys, and never parse provider webhooks. They talk exclusively to Keshier's `/v1` API.

---

## What Keshier Does

- **Manages your billing catalog** — products, plans, and prices across multiple providers, currencies, and billing intervals.
- **Maintains a global customer directory** — generates a single **ULID** per person/organization identified by email, shared across all your products.
- **Creates hosted checkout sessions** — delegates card collection to the provider and returns a redirect URL to your application.
- **Ingests and normalizes webhooks** — validates provider signatures, deduplicates events in PostgreSQL, and synchronizes subscription state asynchronously.
- **Mirrors subscription state** — keeps a queryable, auditable mirror of subscriptions while treating the payment provider as the source of truth.
- **Computes aggregated entitlements** — answers *"what does this customer have access to in this product?"* via `GET /entitlements`.
- **Reconciles periodically** — runs scheduled background syncs to catch any missed webhooks or state drift.

---

## What Keshier Does Not Do

Keeping responsibilities narrow makes Keshier predictable and safe to operate:

- **No card storage (PCI scope stays with the provider):** checkout is always hosted by the provider (e.g., Stripe Checkout).
- **No user authentication or passwords:** Keshier stores only a minimal billing profile (ULID, email, optional name/tax ID). Login, sessions, and internal RBAC belong to each product.
- **No license keys:** "licensing" in Keshier means **access rights**. Your application queries `GET /entitlements` and enforces the returned flags and limits.
- **No tax invoicing (NF-e / NFS-e):** fiscal invoicing is out of scope and should be handled by a dedicated fiscal emitter consuming paid-invoice events.
- **No feature enforcement:** Keshier returns `hasAccess`, `validUntil`, `flags`, and `limits`; your product decides how to enforce them in its UI and backend.

---

## Core Design Principles

1. **The provider is the source of truth.** Keshier's database is a reliable, queryable mirror — never a competing ledger.
2. **Snapshot synchronization, not event diffs.** Webhooks arrive duplicated and out of order. Keshier treats webhooks as *signals* to fetch the latest subscription snapshot from the provider.
3. **Idempotency everywhere.** Customer creation, webhook ingestion, snapshot application, and reconciliation are all safe to retry.
4. **Provider-neutral domain.** Domain packages never import provider SDKs. Provider-specific details live behind the `BillingProvider` interface.
5. **Cloud-portable by default.** Standard PostgreSQL, Docker container, environment-based configuration, and database-backed queues (`FOR UPDATE SKIP LOCKED`) — zero proprietary cloud dependencies.

---

## High-Level Architecture

![Keshier High-Level Architecture](../assets/diagrams/architecture-overview.svg)

Keshier ships as a **modular monolith** (a single deployable container). The HTTP API, webhook worker, and scheduled reconciler run in the same process out of the box, and can be scaled horizontally or split into separate processes without code changes because all coordination happens through PostgreSQL.

---

## Next Steps

- Ready to run Keshier locally? Jump into the [Quickstart](quickstart.md).
- Want to see all environment variables and secret resolution rules? Check [Configuration](configuration.md).
