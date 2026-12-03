---
title: Keshier — Multi-Product Billing & Subscriptions
hide:
  - navigation
  - toc
---

<div class="keshier-landing" markdown>

<div class="keshier-hero-center" markdown>
<img src="assets/keshier-mascot.png" alt="Keshier Mascot" class="keshier-mascot" />

<h1 class="keshier-hero-title">Billing made easier for multi-product teams.</h1>

<p class="keshier-hero-subtitle">
Keshier is a standalone <strong>multi-product, multi-provider</strong> billing and subscription service with a built-in Admin Dashboard. Your apps never talk to Stripe, PayPal, or PagSeguro directly — they talk only to Keshier.
</p>

<div class="keshier-install-box" markdown>
```bash
git clone https://github.com/k-wrk/keshier.git && cd keshier && docker compose up -d
```
</div>

<div class="keshier-cta-row" markdown>
[Get Started →](getting-started/quickstart.md){ .md-button .md-button--primary }
[Admin Dashboard](guides/admin-dashboard.md){ .md-button }
[API Reference](api/endpoints.md){ .md-button }
[GitHub](https://github.com/k-wrk/Keshier){ .md-button }
</div>
</div>

---

<div class="keshier-terminal" markdown>
<div class="keshier-terminal__bar">
  <span class="keshier-dot keshier-dot--red"></span>
  <span class="keshier-dot keshier-dot--yellow"></span>
  <span class="keshier-dot keshier-dot--green"></span>
  <span class="keshier-terminal__title">POST /v1/checkout-sessions  ·  Keshier v1.0</span>
</div>

```text
$ curl -X POST https://billing.example.com/v1/checkout-sessions \
  -H "Authorization: Bearer ksh_live_..." \
  -H "Idempotency-Key: chk_01J9X7Q2..." \
  -d '{"customerId":"cus_01J9...","priceId":"prc_pro_monthly","successUrl":"https://app.example.com/ok"}'

HTTP/1.1 200 OK
{
  "id": "cs_01J9X7Q5M8W2...",
  "status": "OPEN",
  "provider": "STRIPE",
  "checkoutUrl": "https://checkout.stripe.com/c/pay/cs_live_..."
}

✓ Webhook verified & deduplicated in PostgreSQL (FOR UPDATE SKIP LOCKED)
✓ Full subscription snapshot synced → status: ACTIVE
✓ GET /v1/customers/cus_01J9.../entitlements → ["pro", "seats:10"]
```
</div>

---

<h2 class="keshier-section-title">Why Keshier?</h2>

<div class="grid cards" markdown>

-   :lucide-layers: **Provider-agnostic core**

    ---

    Integrate your apps once against `/v1`. Swap or add payment providers behind `BillingProvider` without touching product code.

-   :lucide-layout-dashboard: **Built-in Admin Dashboard**

    ---

    Manage providers, products, plans, prices, API keys, customers, subscriptions, and webhook retries right from `/admin/` in the same container.

-   :lucide-user-check: **Single global customer (ULID)**

    ---

    One customer identity shared across all your products, while strict API Key isolation guarantees products only see their own subscriptions.

-   :lucide-shield-check: **Snapshot-synced & idempotent**

    ---

    Webhooks are deduplicated in PostgreSQL and processed via `FOR UPDATE SKIP LOCKED` workers that sync full provider snapshots — immune to out-of-order events.

</div>

---

<h2 class="keshier-section-title">Explore the documentation</h2>

<div class="grid cards" markdown>

-   :lucide-rocket: **Getting Started**

    ---

    Run Keshier locally in 5 minutes with Docker Compose, seed your first plan, and execute your first API call.

    [Quickstart guide →](getting-started/quickstart.md)

-   :lucide-book-open: **Core Concepts**

    ---

    Learn how API Keys, ULID customers, B2C/B2B catalogs, and aggregated entitlements work together.

    [Explore concepts →](concepts/authentication.md)

-   :lucide-code-2: **Integration Guides**

    ---

    Step-by-step walkthroughs for the Admin Dashboard, hosted checkout, Stripe setup, Docker deployment, and webhooks.

    [Admin Dashboard guide →](guides/admin-dashboard.md)

-   :lucide-braces: **API Reference**

    ---

    Complete `/v1` endpoint catalog with request/response payloads, conventions, and RFC 9457 error responses.

    [Browse API reference →](api/endpoints.md)

</div>

</div>
