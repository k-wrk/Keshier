---
hide:
  - navigation
  - toc
---

<div class="keshier-hero" markdown>

<span class="keshier-hero__eyebrow">Open-Source Billing & Subscriptions</span>

# Billing made easier for multi-product teams. {.keshier-hero__title}

<p class="keshier-hero__lead">Keshier is a standalone <strong>multi-product, multi-provider</strong> billing and subscription service. Your applications never talk to Stripe, PayPal, or PagSeguro directly — they talk only to Keshier.</p>

<div class="keshier-hero__actions" markdown>
[Get Started :lucide-arrow-right:](getting-started/quickstart.md){ .md-button .md-button--primary }
[API Reference](api/endpoints.md){ .md-button }
[GitHub Repository](https://github.com/k-wrk/Keshier){ .md-button }
</div>

</div>

---

## Why Keshier?

<div class="grid cards" markdown>

-   :lucide-layers:{ .lg .middle } **Provider-agnostic core**

    ---

    Integrate your apps once against `/v1`. Swap or add payment providers behind `BillingProvider` without touching product code.

-   :lucide-user-check:{ .lg .middle } **Single global customer (ULID)**

    ---

    One customer identity shared across all your products, while strict API Key isolation guarantees products only see their own subscriptions.

-   :lucide-shield-check:{ .lg .middle } **Snapshot-synced & idempotent**

    ---

    Webhooks are deduplicated in PostgreSQL and processed via `FOR UPDATE SKIP LOCKED` workers that sync full provider snapshots — immune to out-of-order events.

-   :lucide-container:{ .lg .middle } **Cloud-portable by design**

    ---

    Runs anywhere with Docker and standard PostgreSQL. No proprietary message brokers, no cloud lock-in, Flyway migrations from day one.

</div>

## Explore the documentation

<div class="grid cards" markdown>

-   :lucide-rocket:{ .lg .middle } **Getting Started**

    ---

    Run Keshier locally in 5 minutes with Docker Compose, seed your first plan, and execute your first API call.

    [:lucide-arrow-right: Quickstart guide](getting-started/quickstart.md)

-   :lucide-book-open:{ .lg .middle } **Core Concepts**

    ---

    Learn how API Keys, ULID customers, B2C/B2B catalogs, and aggregated entitlements work together.

    [:lucide-arrow-right: Explore concepts](concepts/authentication.md)

-   :lucide-code-2:{ .lg .middle } **Integration Guides**

    ---

    Step-by-step walkthroughs for hosted checkout, `successUrl` polling, Stripe setup, webhooks, and custom providers.

    [:lucide-arrow-right: Checkout integration](guides/checkout-flow.md)

-   :lucide-braces:{ .lg .middle } **API Reference**

    ---

    Complete `/v1` endpoint catalog with request/response payloads, conventions, and RFC 9457 error responses.

    [:lucide-arrow-right: Browse API reference](api/endpoints.md)

</div>
