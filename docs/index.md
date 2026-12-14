---
title: Keshier — Multi-Product Billing & Subscriptions
hide:
  - navigation
  - toc
---

<div class="ksh-hero-split">
  <div class="ksh-hero-left">
    <div class="ksh-badge">v1.0 • Multi-Provider Billing</div>
    <h1>Billing decoupled for <span class="ksh-hero-accent">multi-product</span> teams.</h1>
    <p class="ksh-subtitle">
      <strong>Keshier</strong> is a standalone multi-product, multi-provider billing and subscription service with a built-in Admin Dashboard. Your apps never talk to Stripe or PayPal directly — they talk only to Keshier.
    </p>
    <div class="ksh-actions">
      <a class="ksh-btn ksh-btn-primary" href="getting-started/quickstart/">Get Started →</a>
      <a class="ksh-btn ksh-btn-secondary" href="api/endpoints/">API Reference</a>
    </div>
    <div class="ksh-hero-meta">
      <span>Single Docker container</span>
      <span>Zero PCI card scope</span>
      <span>Apache-2.0 open source</span>
    </div>
  </div>

  <div class="ksh-hero-code">
    <div class="ksh-hero-code-bar">
      <span>POST /v1/checkout-sessions</span>
      <span>Keshier v1.0</span>
    </div>
    <pre><code><span class="ksh-cm"># 1. Start hosted checkout without touching Stripe SDKs</span>
<span class="ksh-kw">POST</span> /v1/checkout-sessions
<span class="ksh-ty">Authorization:</span> Bearer ksh_live_...
<span class="ksh-ty">Idempotency-Key:</span> chk_01J9X7Q2...

{
  <span class="ksh-str">"customerId"</span>: <span class="ksh-str">"cus_01J9X7..."</span>,
  <span class="ksh-str">"priceId"</span>:    <span class="ksh-str">"prc_pro_monthly"</span>,
  <span class="ksh-str">"successUrl"</span>: <span class="ksh-str">"https://app.example.com/ok"</span>
}

<span class="ksh-cm"># 2. Check unified entitlements across all providers</span>
<span class="ksh-kw">GET</span> /v1/customers/cus_01J9X7.../entitlements
<span class="ksh-cm">→ { "hasAccess": true, "flags": ["pro"], "limits": { "seats": 10 } }</span></code></pre>
  </div>
</div>

### Run Keshier in seconds

=== "Docker Compose"

    ```bash
    git clone https://github.com/k-wrk/Keshier.git
    cd Keshier
    docker compose up -d
    ```

=== "Deploy with Konvey"

    ```bash
    # Zero-downtime SSH deployment to your own VPS
    konvey deploy
    ```

=== "From Source"

    ```bash
    git clone https://github.com/k-wrk/Keshier.git
    cd Keshier
    ./gradlew bootRun
    ```

---

<h2 class="ksh-section-title">One billing API. Any payment provider.</h2>
<p class="ksh-section-desc">
  Built with Kotlin, Spring Boot 4, PostgreSQL, and Vue 3 — designed to stay lightweight, auditable, and cloud-portable without reinventing a payment ledger.
</p>

<div class="ksh-grid">
  <a class="ksh-card" href="guides/custom-providers/">
    <span class="ksh-card-tag">Architecture</span>
    <h3>Provider-agnostic core</h3>
    <p>Integrate your apps once against <code>/v1</code>. Add or swap providers behind <code>BillingProvider</code> without changing product code.</p>
  </a>

  <a class="ksh-card" href="guides/admin-dashboard/">
    <span class="ksh-card-tag">Operations</span>
    <h3>Built-in Admin Dashboard</h3>
    <p>Manage provider accounts, products, plans, prices, API keys, customers, subscriptions, and webhook retries from <code>/admin/</code>.</p>
  </a>

  <a class="ksh-card" href="concepts/customers/">
    <span class="ksh-card-tag">Identity</span>
    <h3>Global customer (ULID)</h3>
    <p>One customer identity shared across all your products, while strict API Key isolation guarantees products only see their own data.</p>
  </a>

  <a class="ksh-card" href="guides/webhooks-reconciliation/">
    <span class="ksh-card-tag">Reliability</span>
    <h3>Snapshot-synced &amp; idempotent</h3>
    <p>Webhooks are deduplicated in PostgreSQL via <code>FOR UPDATE SKIP LOCKED</code> and always sync full provider snapshots — immune to out-of-order events.</p>
  </a>

  <a class="ksh-card" href="concepts/subscriptions-entitlements/">
    <span class="ksh-card-tag">Access</span>
    <h3>Aggregated entitlements</h3>
    <p>Answer <em>"what does this customer have access to?"</em> in a single call with merged flags, limits, and active subscription windows.</p>
  </a>

  <a class="ksh-card" href="api/endpoints/">
    <span class="ksh-card-tag">Reference</span>
    <h3>OpenAPI 3 &amp; RFC 9457 errors</h3>
    <p>Predictable REST endpoints with idempotency keys, Prometheus metrics, Swagger UI, and structured Problem Details errors.</p>
  </a>
</div>
