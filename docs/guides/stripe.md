# Stripe + Keshier Setup

This step-by-step guide walks through connecting **Stripe** to **Keshier** — from creating products and webhooks in the Stripe Dashboard to running a complete test checkout and going live in production.

---

## How Responsibilities Are Split

| Component | Responsibility |
| :--- | :--- |
| **Your Product** | Displays plans, calls Keshier `/v1` from its backend, redirects users to the checkout URL, and checks `GET /entitlements`. **Never** imports the Stripe SDK, stores Stripe keys, or receives Stripe webhooks. |
| **Keshier** | Maps plans/prices to Stripe, creates Stripe Customers and Checkout Sessions, validates `Stripe-Signature`, mirrors subscriptions, and calculates entitlements. |
| **Stripe** | Hosts **Stripe Checkout** (PCI scope), stores payment methods, runs recurring billing and **Smart Retries**, and sends signed webhooks to Keshier. |

---

## Step 1: Configure Stripe Dashboard

In the **Stripe Dashboard** (use **Test mode** for `local`/`staging` and **Live mode** for `production`):

### 1.1 Create Products & Recurring Prices

1. Go to **Product catalog → Add product**.
2. Create your product and add one or more **recurring** prices (for example, *Pro Monthly — USD \$19.90* and *Pro Yearly — USD \$199.00*).
3. Open your product in **Product catalog**, scroll to **Pricing**, and copy the **API ID** (`price_...`) for each recurring price.

!!! note "You only need `price_...` — never `prod_...`"
    Keshier never uses Stripe's Product ID (`prod_...`). You will only paste the **Price ID** (`price_...`) when linking a price in Step 3.

### 1.2 Get Your Stripe Secret API Key

1. Make sure **Test mode / Sandbox** is active for testing (or **Live mode** for production).
2. Go to **Developers → API keys**.
3. You do **not** need to create a new key: copy the default **Secret key** (`Full access`) on the first row (`sk_test_...` for testing or `sk_live_...` for production).

### 1.3 Create the Webhook Destination

1. Go to **Developers → Webhooks → Add destination** (or **Add endpoint**).
2. Under **Select events**:
   - **Event destination scope:** keep **`Your account`**.
   - **Payload style:** select **`Snapshot`** *(required — do **not** choose `Thin`, as Keshier parses full v1 event payloads)*.
   - Select these **6 events**:
     - `checkout.session.completed`
     - `customer.subscription.created`
     - `customer.subscription.updated`
     - `customer.subscription.deleted`
     - `invoice.paid`
     - `invoice.payment_failed`
   - Click **Continue**.
3. Under **Choose destination type**, select **`Webhook endpoint`** → **Continue**.
4. Under **Configure your destination**, set the **Endpoint URL** to:

    ```text
    https://billing.yourdomain.com/webhooks/stripe/main
    ```

    *(Path format: `/webhooks/{provider}/{accountKey}`. Tip: use `/webhooks/stripe/test` with Account Key `test` for Test Mode so it can coexist cleanly with `/webhooks/stripe/main` for Live Mode.)*

5. Click **Create destination**, then click **Reveal** under **Signing secret** and copy the **`whsec_...`** value.

!!! tip "Enable Smart Retries & Failed Payment Emails"
    Under **Settings → Billing → Subscriptions and emails**, enable **Smart Retries** and customer emails for failed payments. Because Keshier does not build a custom billing portal, Stripe's hosted invoice/payment links let customers update expired cards effortlessly.

---

## Step 2: Configure Stripe & Admin Secrets in Keshier

For security, **Stripe secrets are never stored in PostgreSQL or entered in the Admin Dashboard**. Instead, you choose a logical **`Secret Ref`** name (for example, `STRIPE_TEST` or `STRIPE_MAIN`) when registering the account in the Dashboard, and Keshier resolves the actual keys at runtime from environment variables (or `file:` secrets) using this exact naming rule:

```text
KESHIER_SECRET_ + <SECRET_REF> + _API_KEY
KESHIER_SECRET_ + <SECRET_REF> + _WEBHOOK_SECRET
```

Set the required variables in your `.env`, container environment, `keshier.json` (Konvey), or secret manager:

=== "Environment Variables"

    ```dotenv
    KESHIER_ADMIN_API_KEY=ksh_admin_change_me
    KESHIER_SECRETS_PREFIX=KESHIER_SECRET_
    KESHIER_SECRET_STRIPE_MAIN_API_KEY=sk_test_...
    KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=whsec_...
    ```

=== "Konvey (`keshier.json`)"

    ```json
    "secrets": {
      "KESHIER_SECRET_STRIPE_TEST_API_KEY": "sk_test_...",
      "KESHIER_SECRET_STRIPE_TEST_WEBHOOK_SECRET": "whsec_..."
    }
    ```

=== "Docker / Kubernetes Secret Files"

    ```dotenv
    KESHIER_ADMIN_API_KEY=file:/run/secrets/keshier_admin_api_key
    KESHIER_SECRETS_PREFIX=KESHIER_SECRET_
    KESHIER_SECRET_STRIPE_MAIN_API_KEY=file:/run/secrets/stripe_main_api_key
    KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=file:/run/secrets/stripe_main_webhook_secret
    ```

!!! warning "Never mix test and live keys"
    Keep `sk_test_...` strictly in test accounts (`STRIPE_TEST` / `local`/`staging`) and `sk_live_...` strictly in production (`STRIPE_MAIN`).

---

## Step 3: Register Account, Plan & Price

You can register your Stripe account, product, API key, plan, and Stripe `price_...` ID visually in the built-in **[Admin Dashboard](admin-dashboard.md)** (`/admin/`) or automate it via the Admin API (`cURL`) — **no direct database access required**:

=== "Admin Dashboard (/admin/)"

    Open `http://localhost:8080/admin/` (or `https://billing.yourdomain.com/admin/`) and sign in with your Superadmin credentials:

    1. **Register the Stripe provider account:**
       - Go to **Provider Accounts → New Provider Account**.
       - Set **Provider** to `stripe`, **Account Key** to `main` (or `test` for Test Mode — must match your webhook URL `/webhooks/stripe/<accountKey>`), **Display Name** to `Stripe Main`, **Secret Ref** to `STRIPE_MAIN` (or `STRIPE_TEST` — must match `KESHIER_SECRET_<SECRET_REF>_*`), and **Country** to `US` (or `BR`), then click **Save**.
    2. **Create your product:**
       - Go to **Products & Plans → New Product**.
       - Enter **Product Key** `acme-app` and **Display Name** `Acme App`, then click **Create Product**.
       - **Note:** **Product Key** is your own application slug (lowercase alphanumeric, `-`, `_` only — **not** Stripe's `prod_...` ID).
    3. **Generate a product API key:**
       - Click **Manage catalog** on the `Acme App` card and switch to the **API Clients** tab.
       - Click **Issue API Key**, enter a name (e.g., `Acme Backend`), and click **Generate Key**.
       - Copy the generated `ksh_...` key from the modal (it is shown **only once**) and store it in your product's secret manager.
    4. **Create the plan and its entitlements:**
       - Switch back to the **Plans & Prices** tab and click **New Plan**.
       - Fill in the plan fields:
         - **Plan Key:** lowercase slug (e.g., `pro`)
         - **Plan Name:** display name (e.g., `Pro Plan`)
         - **Segment:** `B2C` (individual users) or `B2B` (organizations/teams)
         - **Billing Model:** `flat` (fixed recurring price) or `per_seat` (quantity-based seats)
         - **Group Key:** leave blank unless grouping mutually exclusive plans for upgrades/downgrades
         - **Past Due Grace Days:** days to keep access active if a renewal payment fails while Stripe retries (e.g., `3` or `7`; `0` revokes immediately)
         - **Entitlements / Features (JSON):** permissions unlocked by this plan — `flags` are boolean on/off switches and `limits` are numeric quotas with a `merge` rule (`sum`, `max`, or `min`) when a customer holds multiple plans (see [Subscriptions & Entitlements](../concepts/subscriptions-entitlements.md)):
           ```json
           {
             "flags": { "export_hd": true },
             "limits": { "extra_projects": { "value": 10, "merge": "sum" } }
           }
           ```
       - Click **Save Plan**.
    5. **Link your Stripe Price ID:**
       - On the `Pro Plan` card, click **Add Price**.
       - Select `Stripe Main (stripe/main)`, paste your real Stripe **Provider Price ID** (`price_...` copied from Stripe's **Product catalog → Pricing**), set **Currency** `USD` (or `BRL`), **Interval** `month`, **Count** `1`, and **Amount (minor units)** `1990` (for \$19.90), then click **Add Price**.

=== "Admin API (cURL)"

    ```bash
    export KESHIER_URL="http://localhost:8080"
    export ADMIN_KEY="ksh_admin_change_me"

    # 1. Register the Stripe provider account
    curl -s -X POST "$KESHIER_URL/v1/admin/provider-accounts" \
      -H "Authorization: Bearer $ADMIN_KEY" \
      -H "Content-Type: application/json" \
      -d '{
        "provider": "stripe",
        "key": "main",
        "displayName": "Stripe Main",
        "country": "US",
        "secretRef": "STRIPE_MAIN"
      }' | jq

    # 2. Create your product
    curl -s -X POST "$KESHIER_URL/v1/admin/products" \
      -H "Authorization: Bearer $ADMIN_KEY" \
      -H "Content-Type: application/json" \
      -d '{"key": "acme-app", "name": "Acme App"}' | jq

    # 3. Generate a product API key (returned once — save it in your product's secret manager)
    export API_KEY=$(curl -s -X POST "$KESHIER_URL/v1/admin/products/acme-app/api-clients" \
      -H "Authorization: Bearer $ADMIN_KEY" \
      -H "Content-Type: application/json" \
      -d '{"name": "Acme Backend"}' | jq -r .apiKey)

    echo "Product API key: $API_KEY"

    # 4. Create the plan and its entitlements
    curl -s -X POST "$KESHIER_URL/v1/admin/products/acme-app/plans" \
      -H "Authorization: Bearer $ADMIN_KEY" \
      -H "Content-Type: application/json" \
      -d '{
        "key": "pro",
        "name": "Pro Plan",
        "segment": "B2C",
        "billingModel": "flat",
        "features": {
          "flags": { "export_hd": true },
          "limits": { "extra_projects": { "value": 10, "merge": "sum" } }
        },
        "pastDueGraceDays": 7
      }' | jq

    # 5. Link your Stripe Price ID (replace price_1234567890 with your real Stripe Price ID)
    curl -s -X POST "$KESHIER_URL/v1/admin/products/acme-app/plans/pro/prices" \
      -H "Authorization: Bearer $ADMIN_KEY" \
      -H "Content-Type: application/json" \
      -d '{
        "provider": "stripe",
        "providerAccountKey": "main",
        "providerPriceId": "price_1234567890",
        "currency": "USD",
        "interval": "month",
        "intervalCount": 1,
        "amountMinor": 1990
      }' | jq
    ```

---

## Step 4: Test End-to-End Locally with Stripe CLI

1. Install the [Stripe CLI](https://docs.stripe.com/stripe-cli) and sign in with `stripe login`.
2. Start forwarding Stripe test webhooks to your local Keshier instance:

    ```bash
    stripe listen --forward-to http://localhost:8080/webhooks/stripe/main
    ```

3. Copy the temporary `whsec_...` printed by the CLI into `KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET` and start Keshier.
4. Run a complete checkout flow:

    ```bash
    # Use the API_KEY generated in Step 3
    export API_KEY="<your-product-api-key>"

    # 1. Create or fetch customer ULID
    ULID=$(curl -s -X POST http://localhost:8080/v1/customers \
      -H "Authorization: Bearer $API_KEY" \
      -H "Content-Type: application/json" \
      -d '{"email":"test@example.com","name":"Test User"}' | jq -r .id)

    # 2. Create a Stripe Checkout session
    curl -s -X POST "http://localhost:8080/v1/products/acme-app/customers/$ULID/checkout-sessions" \
      -H "Authorization: Bearer $API_KEY" \
      -H "Content-Type: application/json" \
      -d '{
        "planKey": "pro",
        "interval": "month",
        "currency": "USD",
        "successUrl": "http://localhost:3000/billing/success",
        "cancelUrl": "http://localhost:3000/pricing"
      }' | jq
    ```

5. Open the returned `https://checkout.stripe.com/...` URL in your browser and pay with Stripe's test card (`4242 4242 4242 4242`, any future expiry, any 3-digit CVC).
6. Verify Keshier received the webhook and synced the subscription:

    ```bash
    curl -s "http://localhost:8080/v1/products/acme-app/customers/$ULID/entitlements" \
      -H "Authorization: Bearer $API_KEY" | jq
    ```

    You should see `"hasAccess": true`, `validUntil`, and your plan's `flags` and `limits`.

---

## Step 5: Production Checklist & Lifecycle Behavior

Before switching to live traffic:

- Stripe Dashboard is in **Live mode** with live `price_...` IDs mapped in `plan_price`.
- Webhook endpoint points to `https://billing.yourdomain.com/webhooks/stripe/main` over valid HTTPS.
- `KESHIER_SECRET_STRIPE_MAIN_API_KEY` (`sk_live_...`) and `KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET` (`whsec_...`) are loaded from your secret manager.
- `SPRING_PROFILES_ACTIVE=production` and `KESHIER_WORKER_ENABLED=true`.

### How Ongoing Events Work

- **Renewals:** Automatic in Stripe; webhooks update `current_period_end` in Keshier.
- **Failed payments:** Stripe retries via Smart Retries; Keshier sets `status = past_due` and preserves access for `plan.past_due_grace_days`.
- **Cancellations:** Calling `POST .../subscriptions/{id}/cancel` (default `atPeriodEnd: true`) updates Stripe and immediately syncs `cancel_at_period_end = true` in Keshier.
- **Seat updates (B2B):** Calling `PATCH .../subscriptions/{id}` with a new `quantity` updates the Stripe subscription item quantity and syncs the snapshot.
