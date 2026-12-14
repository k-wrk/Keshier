# Endpoints da API

Todos os endpoints `/v1/**` exigem `Authorization: Bearer <api_key>`.

---

## Clientes

Caminho base: `/v1/customers`

| Método | Caminho | Descrição |
| :--- | :--- | :--- |
| `POST` | `/v1/customers` | Cria ou recupera um cliente por e-mail (**idempotente**). |
| `GET` | `/v1/customers?email={email}` | Busca o ULID de um cliente pelo e-mail. |
| `GET` | `/v1/customers/{id}` | Obtém o perfil do cliente pelo ULID. |
| `PATCH` | `/v1/customers/{id}` | Atualiza `email`, `name`, `taxId` ou `country`. |

### `POST /v1/customers`

**Corpo da requisição:**

```json
{
  "email": "jane@example.com",
  "name": "Jane Doe",
  "taxId": null,
  "country": "US"
}
```

**Resposta (`200 OK`):**

```json
{
  "id": "01J9ZQ3X8K4M2N7P5R6T0VWXYZ",
  "email": "jane@example.com",
  "name": "Jane Doe",
  "taxId": null,
  "country": "US",
  "createdAt": "2026-11-28T18:00:00Z",
  "updatedAt": "2026-11-28T18:00:00Z"
}
```

---

## Catálogo

### `GET /v1/products/{product}/plans`

Retorna os planos ativos e seus respectivos preços ativos para `{product}`.

**Parâmetros de consulta (todos opcionais):**

| Parâmetro | Valores | Descrição |
| :--- | :--- | :--- |
| `segment` | `B2C`, `B2B` | Filtra planos por segmento. |
| `currency` | ISO-4217 (ex.: `USD`, `BRL`) | Filtra preços por moeda. |
| `interval` | `day`, `week`, `month`, `year` | Filtra preços por intervalo de cobrança. |

**Resposta (`200 OK`):**

```json
{
  "plans": [
    {
      "key": "b2c_pro",
      "name": "Pro",
      "segment": "B2C",
      "billingModel": "flat",
      "features": {
        "flags": { "export_hd": true },
        "limits": {
          "extra_projects": { "value": 10, "merge": "sum" }
        }
      },
      "prices": [
        {
          "id": "8e3b9f10-4c1a-4b92-9f0a-7e3c5b2a1d44",
          "currency": "USD",
          "interval": "month",
          "intervalCount": 1,
          "amountMinor": 1990,
          "provider": "stripe"
        }
      ]
    }
  ]
}
```

---

## Checkout, Assinaturas e Permissões

Caminho base: `/v1/products/{product}/customers/{customerId}`

| Método | Caminho | Descrição |
| :--- | :--- | :--- |
| `POST` | `/checkout-sessions` | Cria uma sessão de checkout hospedado e retorna `{ url }`. |
| `GET` | `/subscriptions` | Lista as assinaturas do cliente neste produto (filtro opcional `?status=`). |
| `POST` | `/subscriptions/{id}/cancel` | Cancela uma assinatura (`{"atPeriodEnd": true}` por padrão). |
| `POST` | `/subscriptions/{id}/resume` | Desfaz um cancelamento agendado para o fim do período. |
| `PATCH` | `/subscriptions/{id}` | Atualiza `quantity` (assentos) em uma assinatura `per_seat`. |
| `GET` | `/entitlements` | Retorna acesso agregado, `validUntil`, assinaturas ativas, flags e limites. |

### `POST .../checkout-sessions`

**Corpo da requisição:**

```json
{
  "planKey": "b2b_team",
  "interval": "month",
  "currency": "USD",
  "quantity": 10,
  "successUrl": "https://app.example.com/billing/success",
  "cancelUrl": "https://app.example.com/pricing",
  "provider": "stripe"
}
```

- `quantity` tem padrão `1` (ignorado e forçado para `1` em planos `flat`).
- `provider` é opcional; se omitido, o Keshier seleciona o primeiro `plan_price` ativo correspondente.

**Resposta (`200 OK`):**

```json
{
  "url": "https://checkout.stripe.com/c/pay/cs_test_..."
}
```

### `GET .../entitlements`

**Resposta (`200 OK`):**

```json
{
  "customerId": "01J9ZQ3X8K4M2N7P5R6T0VWXYZ",
  "hasAccess": true,
  "validUntil": "2027-03-01T00:00:00Z",
  "subscriptions": [
    {
      "id": "3c1e7b44-9a2d-4c88-a76f-11b82f9d4c21",
      "plan": "b2b_team",
      "status": "active",
      "seats": 10,
      "currentPeriodEnd": "2027-03-01T00:00:00Z",
      "cancelAtPeriodEnd": false
    }
  ],
  "features": {
    "flags": { "team_dashboard": true },
    "limits": { "seats": 10, "extra_projects": 10 }
  }
}
```

### `POST .../subscriptions/{id}/cancel`

**Corpo da requisição (opcional):**

```json
{
  "atPeriodEnd": true
}
```

Retorna o `SubscriptionDto` atualizado.

### `PATCH .../subscriptions/{id}`

**Corpo da requisição:**

```json
{
  "quantity": 25
}
```

Retorna o `SubscriptionDto` atualizado. Retorna `400 not_per_seat_plan` se o plano da assinatura não for `per_seat`.

---

## Webhooks de Provedores

### `POST /webhooks/{provider}/{account}`

Endpoint público chamado pelos provedores de pagamento (por exemplo, `POST /webhooks/stripe/main`).

- **`200 OK`:** Assinatura válida e evento registrado (ou já recebido anteriormente como duplicata).
- **`400 Bad Request`:** Assinatura inválida ou payload malformado.
- **`5xx`:** Erro transitório ao persistir o evento (o provedor fará nova tentativa).

---

## Admin API (`/v1/admin/**`)

Protegida por `ROLE_ADMIN`, aceitando `Authorization: Bearer <KESHIER_ADMIN_API_KEY>` **ou** um cookie de sessão válido do Painel Administrativo (`keshier_admin_session`, exigindo o header `X-Requested-With: KeshierDashboard` em requisições mutáveis por cookie).

| Método | Caminho | Descrição |
| :--- | :--- | :--- |
| `GET` | `/v1/admin/auth/status` | *(Público)* Verifica se o login do Painel Administrativo está habilitado. |
| `POST` | `/v1/admin/auth/login` | *(Público)* Autentica o Superadmin e define o cookie de sessão `HttpOnly`. |
| `POST` | `/v1/admin/auth/logout` | *(Público)* Revoga a sessão atual e limpa o cookie. |
| `GET` | `/v1/admin/auth/me` | Retorna a identidade do admin autenticado (`email`, `role`, `authMethod`). |
| `GET` | `/v1/admin/overview` | KPIs operacionais agregados (produtos, planos, clientes, assinaturas e webhooks por status). |
| `POST` | `/v1/admin/provider-accounts` | Registra uma conta de provedor de pagamento (`stripe`, `paypal`, `pagseguro`). |
| `GET` | `/v1/admin/provider-accounts` | Lista as contas de provedores registradas. |
| `PATCH` | `/v1/admin/provider-accounts/{id}` | Atualiza `displayName`, `country`, `secretRef` ou `active`. |
| `POST` | `/v1/admin/products` | Cria um produto (`key`, `name`). |
| `GET` | `/v1/admin/products` | Lista produtos. |
| `PATCH` | `/v1/admin/products/{productKey}` | Atualiza `name` ou desativa (`active: false`). |
| `POST` | `/v1/admin/products/{productKey}/api-clients` | Emite uma nova chave de API de produto (`apiKey` em texto puro retornada **uma única vez**). |
| `GET` | `/v1/admin/products/{productKey}/api-clients` | Lista clientes de API de um produto (apenas prefixos, nunca hashes ou chaves brutas). |
| `DELETE` | `/v1/admin/products/{productKey}/api-clients/{clientId}` | Revoga um cliente de API ativo (`204 No Content`). |
| `POST` | `/v1/admin/products/{productKey}/plans` | Cria um plano (`segment`, `billingModel`, `features`, `pastDueGraceDays`). |
| `GET` | `/v1/admin/products/{productKey}/plans` | Lista planos de um produto (passe `?includeInactive=true` para incluir inativos). |
| `PATCH` | `/v1/admin/products/{productKey}/plans/{planKey}` | Atualiza `name`, `features`, `pastDueGraceDays` ou `active`. |
| `GET` | `/v1/admin/products/{productKey}/plans/{planKey}/prices` | Lista todos os preços (ativos e inativos) de um plano. |
| `POST` | `/v1/admin/products/{productKey}/plans/{planKey}/prices` | Vincula um preço do provedor (`providerPriceId`, `currency`, `interval`, `amountMinor`) a um plano. |
| `PATCH` | `/v1/admin/products/{productKey}/plans/{planKey}/prices/{priceId}` | Atualiza `amountMinor` ou desativa (`active: false`). |
| `GET` | `/v1/admin/customers` | Busca clientes (`?q=&limit=&offset=`) por email, nome ou ULID. |
| `GET` | `/v1/admin/customers/{customerId}` | Detalhe do cliente com referências de provedor e assinaturas. |
| `GET` | `/v1/admin/subscriptions` | Lista assinaturas com filtros opcionais `?productKey=`, `?status=` e `?customerId=`. |
| `GET` | `/v1/admin/webhooks` | Lista eventos de webhook com filtros opcionais `?status=` e `?providerAccountId=`. |
| `GET` | `/v1/admin/webhooks/{id}` | Inspeciona o detalhe completo de um webhook (`payloadJson` e `lastError`). |
| `POST` | `/v1/admin/webhooks/{id}/retry` | Zera tentativas e reenfileira um webhook `failed` ou `ignored`. |
| `POST` | `/v1/admin/reconcile` | Dispara uma reconciliação sob demanda e retorna o `ReconcileReport`. |

---

## Endpoints Operacionais e OpenAPI

| Método | Caminho | Descrição |
| :--- | :--- | :--- |
| `GET` | `/swagger-ui.html` | Swagger UI interativo para explorar a API. |
| `GET` | `/v3/api-docs` | Especificação OpenAPI 3 em JSON. |
| `GET` | `/actuator/health` | Saúde do serviço (sondas `liveness` e `readiness` habilitadas). |
| `GET` | `/actuator/prometheus` | Métricas do Prometheus (`keshier_webhooks_pending`, `keshier_webhooks_failed`, `keshier_webhooks_oldest_pending_age_seconds`, `keshier_reconcile_*`). |
