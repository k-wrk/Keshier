# API Endpoints

All `/v1/**` endpoints require `Authorization: Bearer <api_key>`.

---

## Customers

Base path: `/v1/customers`

| Method | Path | Description |
| :--- | :--- | :--- |
| `POST` | `/v1/customers` | Create or retrieve a customer by email (**idempotent**). |
| `GET` | `/v1/customers?email={email}` | Look up a customer ULID by email. |
| `GET` | `/v1/customers/{id}` | Fetch customer profile by ULID. |
| `PATCH` | `/v1/customers/{id}` | Update `email`, `name`, `taxId`, or `country`. |

### `POST /v1/customers`

**Request body:**

```json
{
  "email": "jane@example.com",
  "name": "Jane Doe",
  "taxId": null,
  "country": "US"
}
```

**Response (`200 OK`):**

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

## Catalog

### `GET /v1/products/{product}/plans`

Returns active plans and their active prices for `{product}`.

**Query parameters (all optional):**

| Parameter | Values | Description |
| :--- | :--- | :--- |
| `segment` | `B2C`, `B2B` | Filter plans by segment. |
| `currency` | ISO-4217 (e.g., `USD`, `BRL`) | Filter prices by currency. |
| `interval` | `day`, `week`, `month`, `year` | Filter prices by billing interval. |

**Response (`200 OK`):**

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

## Checkout, Subscriptions & Entitlements

Base path: `/v1/products/{product}/customers/{customerId}`

| Method | Path | Description |
| :--- | :--- | :--- |
| `POST` | `/checkout-sessions` | Create a hosted checkout session and return `{ url }`. |
| `GET` | `/subscriptions` | List the customer's subscriptions for this product (optional `?status=` filter). |
| `POST` | `/subscriptions/{id}/cancel` | Cancel a subscription (`{"atPeriodEnd": true}` by default). |
| `POST` | `/subscriptions/{id}/resume` | Undo a scheduled end-of-period cancellation. |
| `PATCH` | `/subscriptions/{id}` | Update `quantity` (seats) on a `per_seat` subscription. |
| `GET` | `/entitlements` | Return aggregated access, `validUntil`, active subscriptions, flags, and limits. |

### `POST .../checkout-sessions`

**Request body:**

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

- `quantity` defaults to `1` (ignored and forced to `1` on `flat` plans).
- `provider` is optional; if omitted, Keshier selects the first matching active `plan_price`.

**Response (`200 OK`):**

```json
{
  "url": "https://checkout.stripe.com/c/pay/cs_test_..."
}
```

### `GET .../entitlements`

**Response (`200 OK`):**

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

**Request body (optional):**

```json
{
  "atPeriodEnd": true
}
```

Returns the updated `SubscriptionDto`.

### `PATCH .../subscriptions/{id}`

**Request body:**

```json
{
  "quantity": 25
}
```

Returns the updated `SubscriptionDto`. Returns `400 not_per_seat_plan` if the subscription's plan is not `per_seat`.

---

## Provider Webhooks

### `POST /webhooks/{provider}/{account}`

Public endpoint called by payment providers (e.g., `POST /webhooks/stripe/main`).

- **`200 OK`:** Signature valid and event recorded (or already received as duplicate).
- **`400 Bad Request`:** Invalid signature or malformed payload.
- **`5xx`:** Transient error persisting the event (the provider will retry).

---

## Admin API (`/v1/admin/**`)

Protected by `ROLE_ADMIN`, accepting either `Authorization: Bearer <KESHIER_ADMIN_API_KEY>` or a valid Admin Dashboard session cookie (`keshier_admin_session`, with `X-Requested-With: KeshierDashboard` required on cookie-authenticated mutations).

| Method | Path | Description |
| :--- | :--- | :--- |
| `GET` | `/v1/admin/auth/status` | *(Public)* Check whether Admin Dashboard login is enabled. |
| `POST` | `/v1/admin/auth/login` | *(Public)* Authenticate Superadmin and set `HttpOnly` session cookie. |
| `POST` | `/v1/admin/auth/logout` | *(Public)* Revoke the current session and clear the session cookie. |
| `GET` | `/v1/admin/auth/me` | Return current authenticated admin identity (`email`, `role`, `authMethod`). |
| `GET` | `/v1/admin/overview` | Aggregated operational KPIs (products, plans, customers, subscriptions & webhooks by status). |
| `POST` | `/v1/admin/provider-accounts` | Register a payment provider account (`stripe`, `paypal`, `pagseguro`). |
| `GET` | `/v1/admin/provider-accounts` | List registered provider accounts. |
| `PATCH` | `/v1/admin/provider-accounts/{id}` | Update `displayName`, `country`, `secretRef`, or `active`. |
| `POST` | `/v1/admin/products` | Create a product (`key`, `name`). |
| `GET` | `/v1/admin/products` | List products. |
| `PATCH` | `/v1/admin/products/{productKey}` | Update `name` or deactivate (`active: false`). |
| `POST` | `/v1/admin/products/{productKey}/api-clients` | Issue a new product API key (plaintext `apiKey` is returned **once**). |
| `GET` | `/v1/admin/products/{productKey}/api-clients` | List API clients for a product (prefixes only, never hashes or raw keys). |
| `DELETE` | `/v1/admin/products/{productKey}/api-clients/{clientId}` | Revoke an active API client (`204 No Content`). |
| `POST` | `/v1/admin/products/{productKey}/plans` | Create a plan (`segment`, `billingModel`, `features`, `pastDueGraceDays`). |
| `GET` | `/v1/admin/products/{productKey}/plans` | List plans for a product (pass `?includeInactive=true` to include inactive plans). |
| `PATCH` | `/v1/admin/products/{productKey}/plans/{planKey}` | Update `name`, `features`, `pastDueGraceDays`, or `active`. |
| `GET` | `/v1/admin/products/{productKey}/plans/{planKey}/prices` | List all prices (active and inactive) for a plan. |
| `POST` | `/v1/admin/products/{productKey}/plans/{planKey}/prices` | Link a provider price (`providerPriceId`, `currency`, `interval`, `amountMinor`) to a plan. |
| `PATCH` | `/v1/admin/products/{productKey}/plans/{planKey}/prices/{priceId}` | Update `amountMinor` or deactivate (`active: false`). |
| `GET` | `/v1/admin/customers` | Search customers (`?q=&limit=&offset=`) by email, name, or ULID. |
| `GET` | `/v1/admin/customers/{customerId}` | Fetch customer detail with linked provider refs and subscriptions. |
| `GET` | `/v1/admin/subscriptions` | List subscriptions with optional `?productKey=`, `?status=`, and `?customerId=` filters. |
| `GET` | `/v1/admin/webhooks` | List inbound webhook events with optional `?status=` and `?providerAccountId=` filters. |
| `GET` | `/v1/admin/webhooks/{id}` | Inspect full webhook event detail (`payloadJson` and `lastError`). |
| `POST` | `/v1/admin/webhooks/{id}/retry` | Reset attempts and requeue a `failed` or `ignored` webhook event for processing. |
| `POST` | `/v1/admin/reconcile` | Trigger an on-demand reconciliation run and return the `ReconcileReport`. |

---

## Operational & OpenAPI Endpoints

| Method | Path | Description |
| :--- | :--- | :--- |
| `GET` | `/swagger-ui.html` | Interactive Swagger UI for exploring the API. |
| `GET` | `/v3/api-docs` | OpenAPI 3 JSON specification. |
| `GET` | `/actuator/health` | Service health (`liveness` and `readiness` probes enabled). |
| `GET` | `/actuator/prometheus` | Prometheus metrics (`keshier_webhooks_pending`, `keshier_webhooks_failed`, `keshier_webhooks_oldest_pending_age_seconds`, `keshier_reconcile_*`). |
