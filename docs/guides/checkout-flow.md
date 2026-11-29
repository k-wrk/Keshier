# Checkout Integration

This guide walks through integrating Keshier's hosted checkout flow into your product backend — from clicking **"Subscribe"** to unlocking features safely.

---

## End-to-End Sequence

![End-to-End Checkout Sequence](../assets/diagrams/checkout-sequence.svg)

---

## Step 1: Ensure the Customer ULID

Before creating a checkout session, ensure the user has a Keshier customer ULID stored on your `users` table:

=== "cURL"

    ```bash
    curl -s -X POST https://billing.example.com/v1/customers \
      -H "Authorization: Bearer $KESHIER_API_KEY" \
      -H "Content-Type: application/json" \
      -d '{
        "email": "jane@example.com",
        "name": "Jane Doe"
      }'
    ```

=== "TypeScript"

    ```ts
    const res = await fetch(`${KESHIER_URL}/v1/customers`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${KESHIER_API_KEY}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ email: user.email, name: user.name }),
    });
    const customer = await res.json(); // { id: "01J9ZQ3X...", email: ... }
    ```

=== "PHP (Laravel)"

    ```php
    $customer = Http::withToken(config('services.keshier.key'))
        ->post(config('services.keshier.url') . '/v1/customers', [
            'email' => $user->email,
            'name'  => $user->name,
        ])
        ->throw()
        ->json();

    $user->update(['keshier_customer_id' => $customer['id']]);
    ```

=== "Kotlin"

    ```kotlin
    val customer = keshierClient.post()
        .uri("/v1/customers")
        .header("Authorization", "Bearer $apiKey")
        .body(mapOf("email" to user.email, "name" to user.name))
        .retrieve()
        .body(CustomerResponse::class.java)!!
    ```

---

## Step 2: Create a Checkout Session

Call `POST /v1/products/{product}/customers/{customerId}/checkout-sessions` from your backend and redirect the user's browser to the returned `url`:

=== "cURL"

    ```bash
    curl -s -X POST https://billing.example.com/v1/products/acme-app/customers/$ULID/checkout-sessions \
      -H "Authorization: Bearer $KESHIER_API_KEY" \
      -H "Content-Type: application/json" \
      -d '{
        "planKey": "pro",
        "interval": "month",
        "currency": "USD",
        "quantity": 1,
        "successUrl": "https://app.example.com/billing/success",
        "cancelUrl": "https://app.example.com/pricing"
      }'
    ```

=== "TypeScript"

    ```ts
    const res = await fetch(
      `${KESHIER_URL}/v1/products/acme-app/customers/${user.keshierId}/checkout-sessions`,
      {
        method: "POST",
        headers: {
          Authorization: `Bearer ${KESHIER_API_KEY}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          planKey: "pro",
          interval: "month",
          currency: "USD",
          quantity: 1,
          successUrl: "https://app.example.com/billing/success",
          cancelUrl: "https://app.example.com/pricing",
        }),
      }
    );
    const { url } = await res.json();
    // Redirect user to `url`
    ```

=== "PHP (Laravel)"

    ```php
    $session = Http::withToken(config('services.keshier.key'))
        ->post(config('services.keshier.url') . "/v1/products/acme-app/customers/{$user->keshier_customer_id}/checkout-sessions", [
            'planKey'    => 'pro',
            'interval'   => 'month',
            'currency'   => 'USD',
            'quantity'   => 1,
            'successUrl' => route('billing.success'),
            'cancelUrl'  => route('pricing'),
        ])
        ->throw()
        ->json();

    return redirect()->away($session['url']);
    ```

=== "Kotlin"

    ```kotlin
    val session = keshierClient.post()
        .uri("/v1/products/acme-app/customers/{id}/checkout-sessions", user.keshierId)
        .header("Authorization", "Bearer $apiKey")
        .body(
            mapOf(
                "planKey" to "pro",
                "interval" to "month",
                "currency" to "USD",
                "quantity" to 1,
                "successUrl" to "https://app.example.com/billing/success",
                "cancelUrl" to "https://app.example.com/pricing",
            )
        )
        .retrieve()
        .body(CheckoutSessionResponse::class.java)!!
    ```

Keshier automatically embeds `customerId` as `client_reference_id` and attaches `keshier_plan_key` and `keshier_product_id` in provider metadata so the incoming webhook reliably links the subscription back to your customer.

---

## Step 3: Handle `successUrl` Properly

!!! warning "Never grant access just because the user landed on `successUrl`"
    The redirect to `successUrl` is purely visual and can arrive **1–3 seconds before** the payment provider's webhook finishes processing in Keshier.

Instead, follow this pattern on your `successUrl` page:

1. Show a confirmation state (*"Confirming your subscription..."*).
2. Have your frontend poll a lightweight endpoint on your backend every **1–2 seconds** (for up to ~15 seconds).
3. That backend endpoint queries `GET /v1/products/{product}/customers/{ulid}/entitlements` **without cache**.
4. As soon as `hasAccess: true` is returned, invalidate any cached entitlements for that user and redirect them into your app.

---

## Step 4: Check Entitlements in Your App

In regular requests, cache `GET /entitlements` for a few minutes and gate features using `hasAccess`, `features.flags`, and `features.limits`:

```json
{
  "customerId": "01J9ZQ3X8K4M2N7P5R6T0VWXYZ",
  "hasAccess": true,
  "validUntil": "2027-03-01T00:00:00Z",
  "subscriptions": [
    {
      "id": "3c1e7b44-9a2d-4c88-a76f-11b82f9d4c21",
      "plan": "pro",
      "status": "active",
      "seats": null,
      "currentPeriodEnd": "2027-03-01T00:00:00Z",
      "cancelAtPeriodEnd": false
    }
  ],
  "features": {
    "flags": { "export_hd": true },
    "limits": { "extra_projects": 10 }
  }
}
```
