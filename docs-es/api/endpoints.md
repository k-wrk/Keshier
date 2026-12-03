# Endpoints de la API

Todos los endpoints `/v1/**` requieren `Authorization: Bearer <api_key>`.

---

## Clientes

Ruta base: `/v1/customers`

| Método | Ruta | Descripción |
| :--- | :--- | :--- |
| `POST` | `/v1/customers` | Crea o recupera un cliente por correo electrónico (**idempotente**). |
| `GET` | `/v1/customers?email={email}` | Busca el ULID de un cliente por correo electrónico. |
| `GET` | `/v1/customers/{id}` | Obtiene el perfil de un cliente por su ULID. |
| `PATCH` | `/v1/customers/{id}` | Actualiza `email`, `name`, `taxId` o `country`. |

### `POST /v1/customers`

**Cuerpo de la solicitud:**

```json
{
  "email": "jane@example.com",
  "name": "Jane Doe",
  "taxId": null,
  "country": "US"
}
```

**Respuesta (`200 OK`):**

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

Devuelve los planes activos y sus precios activos para `{product}`.

**Parámetros de consulta (todos opcionales):**

| Parámetro | Valores | Descripción |
| :--- | :--- | :--- |
| `segment` | `B2C`, `B2B` | Filtra planes por segmento. |
| `currency` | ISO-4217 (p. ej., `USD`, `BRL`) | Filtra precios por divisa. |
| `interval` | `day`, `week`, `month`, `year` | Filtra precios por intervalo de facturación. |

**Respuesta (`200 OK`):**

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

## Checkout, Suscripciones y Entitlements

Ruta base: `/v1/products/{product}/customers/{customerId}`

| Método | Ruta | Descripción |
| :--- | :--- | :--- |
| `POST` | `/checkout-sessions` | Crea una sesión de checkout alojado y devuelve `{ url }`. |
| `GET` | `/subscriptions` | Lista las suscripciones del cliente para este producto (filtro opcional `?status=`). |
| `POST` | `/subscriptions/{id}/cancel` | Cancela una suscripción (`{"atPeriodEnd": true}` por defecto). |
| `POST` | `/subscriptions/{id}/resume` | Revierte una cancelación programada para el final del período. |
| `PATCH` | `/subscriptions/{id}` | Actualiza `quantity` (asientos) en una suscripción `per_seat`. |
| `GET` | `/entitlements` | Devuelve acceso agregado, `validUntil`, suscripciones activas, banderas y límites. |

### `POST .../checkout-sessions`

**Cuerpo de la solicitud:**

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

- `quantity` toma `1` por defecto (se ignora y fuerza a `1` en planes `flat`).
- `provider` es opcional; si se omite, Keshier selecciona el primer `plan_price` activo coincidente.

**Respuesta (`200 OK`):**

```json
{
  "url": "https://checkout.stripe.com/c/pay/cs_test_..."
}
```

### `GET .../entitlements`

**Respuesta (`200 OK`):**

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

**Cuerpo de la solicitud (opcional):**

```json
{
  "atPeriodEnd": true
}
```

Devuelve el `SubscriptionDto` actualizado.

### `PATCH .../subscriptions/{id}`

**Cuerpo de la solicitud:**

```json
{
  "quantity": 25
}
```

Devuelve el `SubscriptionDto` actualizado. Devuelve `400 not_per_seat_plan` si el plan de la suscripción no es `per_seat`.

---

## Webhooks de Proveedores

### `POST /webhooks/{provider}/{account}`

Endpoint público invocado por los proveedores de pago (p. ej., `POST /webhooks/stripe/main`).

- **`200 OK`:** Firma válida y evento registrado (o ya recibido como duplicado).
- **`400 Bad Request`:** Firma inválida o payload mal formado.
- **`5xx`:** Error transitorio al persistir el evento (el proveedor reintentará).

---

## Admin API (`/v1/admin/**`)

Protegida por `ROLE_ADMIN`, aceptando `Authorization: Bearer <KESHIER_ADMIN_API_KEY>` **o** una cookie de sesión válida del Panel de Administración (`keshier_admin_session`, requiriendo la cabecera `X-Requested-With: KeshierDashboard` en peticiones mutables con cookie).

| Método | Ruta | Descripción |
| :--- | :--- | :--- |
| `GET` | `/v1/admin/auth/status` | *(Público)* Comprueba si el inicio de sesión del Panel de Administración está habilitado. |
| `POST` | `/v1/admin/auth/login` | *(Público)* Autentica al Superadmin y establece la cookie de sesión `HttpOnly`. |
| `POST` | `/v1/admin/auth/logout` | *(Público)* Revoca la sesión actual y elimina la cookie. |
| `GET` | `/v1/admin/auth/me` | Devuelve la identidad del administrador autenticado (`email`, `role`, `authMethod`). |
| `GET` | `/v1/admin/overview` | Métricas operativas agregadas (productos, planes, clientes, suscripciones y webhooks por estado). |
| `POST` | `/v1/admin/provider-accounts` | Registra una cuenta de proveedor de pagos (`stripe`, `paypal`, `pagseguro`). |
| `GET` | `/v1/admin/provider-accounts` | Lista las cuentas de proveedores registradas. |
| `PATCH` | `/v1/admin/provider-accounts/{id}` | Actualiza `displayName`, `country`, `secretRef` o `active`. |
| `POST` | `/v1/admin/products` | Crea un producto (`key`, `name`). |
| `GET` | `/v1/admin/products` | Lista los productos. |
| `PATCH` | `/v1/admin/products/{productKey}` | Actualiza `name` o desactiva (`active: false`). |
| `POST` | `/v1/admin/products/{productKey}/api-clients` | Emite una nueva API Key de producto (`apiKey` en texto plano se devuelve **una sola vez**). |
| `GET` | `/v1/admin/products/{productKey}/api-clients` | Lista los clientes de API de un producto (solo prefijos, nunca hashes ni claves originales). |
| `DELETE` | `/v1/admin/products/{productKey}/api-clients/{clientId}` | Revoca un cliente de API activo (`204 No Content`). |
| `POST` | `/v1/admin/products/{productKey}/plans` | Crea un plan (`segment`, `billingModel`, `features`, `pastDueGraceDays`). |
| `GET` | `/v1/admin/products/{productKey}/plans` | Lista los planes de un producto (usa `?includeInactive=true` para incluir inactivos). |
| `PATCH` | `/v1/admin/products/{productKey}/plans/{planKey}` | Actualiza `name`, `features`, `pastDueGraceDays` o `active`. |
| `GET` | `/v1/admin/products/{productKey}/plans/{planKey}/prices` | Lista todos los precios (activos e inactivos) de un plan. |
| `POST` | `/v1/admin/products/{productKey}/plans/{planKey}/prices` | Vincula un precio de proveedor (`providerPriceId`, `currency`, `interval`, `amountMinor`) a un plan. |
| `PATCH` | `/v1/admin/products/{productKey}/plans/{planKey}/prices/{priceId}` | Actualiza `amountMinor` o desactiva (`active: false`). |
| `GET` | `/v1/admin/customers` | Busca clientes (`?q=&limit=&offset=`) por correo, nombre o ULID. |
| `GET` | `/v1/admin/customers/{customerId}` | Detalle del cliente con referencias de proveedor y suscripciones. |
| `GET` | `/v1/admin/subscriptions` | Lista suscripciones con filtros opcionales `?productKey=`, `?status=` y `?customerId=`. |
| `GET` | `/v1/admin/webhooks` | Lista eventos de webhook con filtros opcionales `?status=` y `?providerAccountId=`. |
| `GET` | `/v1/admin/webhooks/{id}` | Inspecciona el detalle completo del webhook (`payloadJson` y `lastError`). |
| `POST` | `/v1/admin/webhooks/{id}/retry` | Reinicia los intentos y vuelve a encolar un webhook `failed` o `ignored`. |
| `POST` | `/v1/admin/reconcile` | Lanza una reconciliación bajo demanda y devuelve el `ReconcileReport`. |

---

## Endpoints Operativos y OpenAPI

| Método | Ruta | Descripción |
| :--- | :--- | :--- |
| `GET` | `/swagger-ui.html` | Swagger UI interactivo para explorar la API. |
| `GET` | `/v3/api-docs` | Especificación OpenAPI 3 en formato JSON. |
| `GET` | `/actuator/health` | Estado de salud del servicio (sondas `liveness` y `readiness` habilitadas). |
| `GET` | `/actuator/prometheus` | Métricas de Prometheus (`keshier_webhooks_pending`, `keshier_webhooks_failed`, `keshier_webhooks_oldest_pending_age_seconds`, `keshier_reconcile_*`). |
