# Integração de Checkout

Este guia mostra como integrar o fluxo de checkout hospedado do Keshier ao backend do seu produto — desde o clique em **"Assinar"** até a liberação segura de recursos.

---

## Sequência de Ponta a Ponta

![Sequência de Checkout de Ponta a Ponta](../assets/diagrams/checkout-sequence.svg)

---

## Passo 1: Garantir o ULID do Cliente

Antes de criar uma sessão de checkout, certifique-se de que o usuário possui um ULID de cliente do Keshier salvo na sua tabela `users`:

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

## Passo 2: Criar uma Sessão de Checkout

Chame `POST /v1/products/{product}/customers/{customerId}/checkout-sessions` a partir do seu backend e redirecione o navegador do usuário para a `url` retornada:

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

O Keshier incorpora automaticamente `customerId` como `client_reference_id` e anexa `keshier_plan_key` e `keshier_product_id` nos metadados do provedor, garantindo que o webhook recebido vincule a assinatura ao seu cliente com confiabilidade.

---

## Passo 3: Lidar Corretamente com a `successUrl`

!!! warning "Nunca libere acesso apenas porque o usuário chegou à `successUrl`"
    O redirecionamento para `successUrl` é puramente visual e pode ocorrer **1 a 3 segundos antes** de o webhook do provedor de pagamento terminar de ser processado no Keshier.

Em vez disso, siga este padrão na sua página de `successUrl`:

1. Exiba um estado de confirmação (*"Confirmando sua assinatura..."*).
2. Faça seu frontend consultar (polling) um endpoint leve no seu backend a cada **1 a 2 segundos** (por até ~15 segundos).
3. Esse endpoint do backend consulta `GET /v1/products/{product}/customers/{ulid}/entitlements` **sem cache**.
4. Assim que `hasAccess: true` for retornado, invalide qualquer cache de permissões desse usuário e redirecione-o para dentro da sua aplicação.

---

## Passo 4: Verificar Permissões na Sua Aplicação

Em requisições comuns, faça cache de `GET /entitlements` por alguns minutos e controle os recursos usando `hasAccess`, `features.flags` e `features.limits`:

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
