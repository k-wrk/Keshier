# PayPal + Keshier Setup

This guide walks through connecting a **PayPal** account (Sandbox or Live) to Keshier using the **PayPal Subscriptions API v1**.

---

## 1. Create a PayPal App

1. Sign in to the [PayPal Developer Dashboard](https://developer.paypal.com/dashboard/applications/sandbox).
2. Switch to **Sandbox** (for testing) or **Live** (for production) and click **Create App**.
3. Copy the **Client ID** and **Secret** generated for the app.

---

## 2. Create a PayPal Billing Plan

In PayPal, recurring subscriptions are tied to a **Billing Plan** (`P-...`):

1. Create a Product and a recurring Billing Plan in the PayPal Dashboard (or via `POST /v1/billing/plans`).
2. Copy the **Plan ID** (e.g., `P-5ML4271244454362WXNWU5NQ`). You will use this value as `providerPriceId` when creating a plan price in Keshier.

---

## 3. Configure Environment Variables

Choose a symbolic `secretRef` for your account (for example `PAYPAL_GLOBAL`) and expose the following secrets to Keshier:

```bash
# Required PayPal credentials for secretRef = PAYPAL_GLOBAL
KESHIER_SECRET_PAYPAL_GLOBAL_CLIENT_ID="AX...your-client-id"
KESHIER_SECRET_PAYPAL_GLOBAL_CLIENT_SECRET="EL...your-client-secret"
KESHIER_SECRET_PAYPAL_GLOBAL_WEBHOOK_ID="WH-...your-webhook-id"

# Optional: override API base URL per account (defaults to https://api-m.paypal.com)
# Use the sandbox URL for test accounts:
KESHIER_SECRET_PAYPAL_GLOBAL_API_BASE="https://api-m.sandbox.paypal.com"
```

!!! tip "Mixing Sandbox and Live accounts"
    Because `_API_BASE` can be set per `secretRef`, a single Keshier instance can connect to a PayPal Sandbox account and a Live account simultaneously.

---

## 4. Register the Provider Account in Keshier

Open the Admin Dashboard at `/admin/` → **Provider Accounts** → **New Provider Account**:

| Field | Example |
| :--- | :--- |
| **Provider** | `paypal` |
| **Account Key** | `global` |
| **Display Name** | `PayPal Global` |
| **Secret Ref** | `PAYPAL_GLOBAL` |
| **Country** | `US` (optional) |

Then link your PayPal Billing Plan ID (`P-...`) as a **Plan Price** under **Products & Plans**.

---

## 5. Configure the PayPal Webhook

1. In your PayPal App settings, scroll to **Webhooks** and click **Add Webhook**.
2. Set the **Webhook URL** to:

```text
https://billing.example.com/webhooks/paypal/global
```

*(Replace `global` with the `Account Key` you registered in Step 4.)*

3. Subscribe to the following event types:
   - `BILLING.SUBSCRIPTION.ACTIVATED`
   - `BILLING.SUBSCRIPTION.CREATED`
   - `BILLING.SUBSCRIPTION.UPDATED`
   - `BILLING.SUBSCRIPTION.CANCELLED`
   - `BILLING.SUBSCRIPTION.SUSPENDED`
   - `BILLING.SUBSCRIPTION.EXPIRED`
   - `BILLING.SUBSCRIPTION.RE-ACTIVATED`
   - `BILLING.SUBSCRIPTION.PAYMENT.FAILED`
   - `PAYMENT.SALE.COMPLETED`

4. Save the webhook, copy the **Webhook ID** (`WH-...`), and set it as `KESHIER_SECRET_PAYPAL_GLOBAL_WEBHOOK_ID`.

---

## Capabilities & Behavior Notes

| Capability | Supported | Notes |
| :--- | :---: | :--- |
| `HOSTED_CHECKOUT` | :lucide-check: | Returns PayPal's hosted `approve` URL (`user_action=SUBSCRIBE_NOW`). |
| `TRIAL` | :lucide-check: | Configured directly on the PayPal Billing Plan. |
| `SEATS` | :lucide-x: | PayPal quantity updates are not enabled; `updateQuantity` returns `400 unsupported_capability`. |
| **Webhook Verification** | :lucide-check: | Verified online via `POST /v1/notifications/verify-webhook-signature`. |
| **Reconciliation** | :lucide-check: | Refreshes every locally known live PayPal subscription via `GET /v1/billing/subscriptions/{id}`. |
