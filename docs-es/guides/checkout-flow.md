# Integración de Checkout

Esta guía te muestra cómo integrar el flujo de checkout alojado de Keshier en el backend de tu producto — desde que el usuario hace clic en **"Suscribirse"** hasta desbloquear funcionalidades de forma segura.

---

## Secuencia de extremo a extremo

![Secuencia de Checkout de extremo a extremo](../assets/diagrams/checkout-sequence.svg)

---

## Paso 1: Asegura el ULID del cliente

Antes de crear una sesión de checkout, asegúrate de que el usuario tenga un ULID de cliente de Keshier guardado en tu tabla `users`:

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

## Paso 2: Crea una sesión de Checkout

Llama a `POST /v1/products/{product}/customers/{customerId}/checkout-sessions` desde tu backend y redirige el navegador del usuario a la `url` devuelta:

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

Keshier incrusta automáticamente `customerId` como `client_reference_id` y adjunta `keshier_plan_key` y `keshier_product_id` en los metadatos del proveedor para que el webhook entrante vincule la suscripción de forma fiable con tu cliente.

---

## Paso 3: Gestiona `successUrl` correctamente

!!! warning "Nunca concedas acceso solo porque el usuario llegó a `successUrl`"
    La redirección a `successUrl` es puramente visual y puede llegar **1–3 segundos antes** de que el webhook del proveedor de pagos termine de procesarse en Keshier.

En su lugar, sigue este patrón en tu página `successUrl`:

1. Muestra un estado de confirmación (*"Confirmando tu suscripción..."*).
2. Haz que tu frontend realice polling a un endpoint ligero de tu backend cada **1–2 segundos** (durante un máximo de ~15 segundos).
3. Ese endpoint de backend consulta `GET /v1/products/{product}/customers/{ulid}/entitlements` **sin caché**.
4. En cuanto se devuelva `hasAccess: true`, invalida cualquier entitlement en caché para ese usuario y redirígelo dentro de tu aplicación.

---

## Paso 4: Comprueba los entitlements en tu aplicación

En solicitudes normales, almacena en caché `GET /entitlements` durante unos minutos y controla el acceso a las funcionalidades usando `hasAccess`, `features.flags` y `features.limits`:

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
