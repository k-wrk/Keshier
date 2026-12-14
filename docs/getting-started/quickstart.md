# Quickstart

Get Keshier running locally in under 5 minutes with **Docker Compose** and **Gradle**, seed a sample product and plan, and execute your first authenticated API calls.

---

## Prerequisites

- **Java 25** (JDK)
- **Docker** and **Docker Compose** (for PostgreSQL 17)
- *(Optional)* **Stripe CLI** if you want to test live checkout and webhooks locally

---

## 1. Clone and Start PostgreSQL

```bash
git clone https://github.com/k-wrk/Keshier.git
cd Keshier
docker compose up -d
```

This starts a local PostgreSQL 17 instance on port `5432` with database `keshier`, user `keshier`, and password `keshier_local_password`.

---

## 2. Configure Environment Variables

Copy the example environment file:

```bash
cp .env.example .env
```

For local development, the defaults in `.env.example` already point to your Docker Compose PostgreSQL instance:

```dotenv
SPRING_PROFILES_ACTIVE=local
KESHIER_DB_URL=jdbc:postgresql://localhost:5432/keshier
KESHIER_DB_USER=keshier
KESHIER_DB_PASSWORD=keshier_local_password
KESHIER_SECRETS_PREFIX=KESHIER_SECRET_
KESHIER_PUBLIC_BASE_URL=http://localhost:8080
KESHIER_WORKER_ENABLED=true
KESHIER_RECONCILE_CRON=0 0 4 * * *
KESHIER_ADMIN_API_KEY=ksh_admin_local_dev_key
```

!!! tip "Testing with Stripe locally"
    If you want to create real Stripe test checkouts, add your test-mode keys to `.env`:
    ```dotenv
    KESHIER_SECRET_STRIPE_MAIN_API_KEY=sk_test_...
    KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=whsec_...
    ```

---

## 3. Start Keshier

Run the application with the Gradle wrapper. Flyway automatically applies all database migrations on startup:

```bash
./gradlew bootRun
```

Verify the service is healthy:

```bash
curl http://localhost:8080/actuator/health
```

```json
{"status":"UP"}
```

---

## 4. Seed a Sample Product, API Key, and Plan

!!! tip "Use the built-in Admin Dashboard (`/admin/`)"
    You can perform this entire setup visually by copying `keshier-deploy.example.json` to `keshier-deploy.json`, starting Keshier with `KESHIER_DEPLOY_CONFIG=./keshier-deploy.json ./gradlew bootRun`, and opening **`http://localhost:8080/admin/`** (see [Admin Dashboard Guide](../guides/admin-dashboard.md)).

Or bootstrap via the Admin API with `KESHIER_ADMIN_API_KEY` (default `ksh_admin_local_dev_key`):

```bash
export ADMIN_KEY="ksh_admin_local_dev_key"

# 1. Register a Stripe provider account
curl -s -X POST http://localhost:8080/v1/admin/provider-accounts \
  -H "Authorization: Bearer $ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{
    "provider": "stripe",
    "key": "main",
    "displayName": "Stripe Main (Test)",
    "country": "US",
    "secretRef": "STRIPE_MAIN"
  }' | jq

# 2. Create a product
curl -s -X POST http://localhost:8080/v1/admin/products \
  -H "Authorization: Bearer $ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{"key": "acme-app", "name": "Acme App"}' | jq

# 3. Issue a product API key (returned once)
export API_KEY=$(curl -s -X POST http://localhost:8080/v1/admin/products/acme-app/api-clients \
  -H "Authorization: Bearer $ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{"name": "Local Dev Client"}' | jq -r .apiKey)

# 4. Create a plan with feature flags and limits
curl -s -X POST http://localhost:8080/v1/admin/products/acme-app/plans \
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

# 5. Attach a Stripe Price ID (price_... from your Stripe test dashboard)
curl -s -X POST http://localhost:8080/v1/admin/products/acme-app/plans/pro/prices \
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

## 5. Make Your First API Calls

### List active plans

```bash
curl -s http://localhost:8080/v1/products/acme-app/plans \
  -H "Authorization: Bearer $API_KEY" | jq
```

### Create (or retrieve) a customer

```bash
curl -s -X POST http://localhost:8080/v1/customers \
  -H "Authorization: Bearer $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"email": "jane@example.com", "name": "Jane Doe"}' | jq
```

Keshier returns a globally unique **ULID** (`id`). Save that ULID on your user record and use it for all subsequent calls.

### Check entitlements

```bash
curl -s http://localhost:8080/v1/products/acme-app/customers/<ULID>/entitlements \
  -H "Authorization: Bearer $API_KEY" | jq
```

```json
{
  "customerId": "01J9ZQ3X8K4M2N7P5R6T0VWXYZ",
  "hasAccess": false,
  "validUntil": null,
  "subscriptions": [],
  "features": {
    "flags": {},
    "limits": {}
  }
}
```

---

## 6. Run the Test Suite

Keshier includes unit tests, WireMock provider tests, and full PostgreSQL Testcontainers integration tests:

```bash
./gradlew check
```

---

## Next Steps

- Manage products, plans, API keys, webhooks, and reconciliation visually with the [Admin Dashboard Guide](../guides/admin-dashboard.md).
- Learn how to integrate hosted checkout and handle `successUrl` in the [Checkout Integration Guide](../guides/checkout-flow.md).
- Connect Stripe webhooks locally with the [Stripe Setup Guide](../guides/stripe.md).
