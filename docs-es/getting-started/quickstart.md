# Inicio rápido

Pon en marcha Keshier en local en menos de 5 minutos con **Docker Compose** y **Gradle**, crea un producto y un plan de ejemplo, y ejecuta tus primeras llamadas autenticadas a la API.

---

## Requisitos previos

- **Java 25** (JDK)
- **Docker** y **Docker Compose** (para PostgreSQL 17)
- *(Opcional)* **Stripe CLI** si deseas probar checkouts y webhooks reales en local

---

## 1. Clona e inicia PostgreSQL

```bash
git clone https://github.com/k-wrk/Keshier.git
cd Keshier
docker compose up -d
```

Esto inicia una instancia local de PostgreSQL 17 en el puerto `5432` con la base de datos `keshier`, el usuario `keshier` y la contraseña `keshier_local_password`.

---

## 2. Configura las variables de entorno

Copia el archivo de variables de entorno de ejemplo:

```bash
cp .env.example .env
```

Para desarrollo local, los valores por defecto en `.env.example` ya apuntan a tu instancia de PostgreSQL de Docker Compose:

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

!!! tip "Pruebas con Stripe en local"
    Si quieres crear checkouts reales en modo de prueba de Stripe, añade tus claves de prueba a `.env`:
    ```dotenv
    KESHIER_SECRET_STRIPE_MAIN_API_KEY=sk_test_...
    KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=whsec_...
    ```

---

## 3. Inicia Keshier

Ejecuta la aplicación con el wrapper de Gradle. Flyway aplica automáticamente todas las migraciones de base de datos al iniciar:

```bash
./gradlew bootRun
```

Verifica que el servicio esté saludable:

```bash
curl http://localhost:8080/actuator/health
```

```json
{"status":"UP"}
```

---

## 4. Crea un producto, API Key y plan de ejemplo

!!! tip "Usa el Panel de Administración integrado (`/admin/`)"
    Puedes completar toda esta configuración de forma visual copiando `keshier-deploy.example.json` a `keshier-deploy.json`, iniciando Keshier con `KESHIER_DEPLOY_CONFIG=./keshier-deploy.json ./gradlew bootRun` y abriendo **`http://localhost:8080/admin/`** (consulta la [Guía del Panel de Administración](../guides/admin-dashboard.md)).

O inicialízalo mediante la Admin API con `KESHIER_ADMIN_API_KEY` (por defecto `ksh_admin_local_dev_key`):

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

## 5. Realiza tus primeras llamadas a la API

### Listar planes activos

```bash
curl -s http://localhost:8080/v1/products/acme-app/plans \
  -H "Authorization: Bearer $API_KEY" | jq
```

### Crear (o recuperar) un cliente

```bash
curl -s -X POST http://localhost:8080/v1/customers \
  -H "Authorization: Bearer $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"email": "jane@example.com", "name": "Jane Doe"}' | jq
```

Keshier devuelve un **ULID** único a nivel global (`id`). Guarda ese ULID en el registro de tu usuario y utilízalo en todas las llamadas posteriores.

### Consultar entitlements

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

## 6. Ejecuta la suite de pruebas

Keshier incluye pruebas unitarias, pruebas de proveedores con WireMock y pruebas completas de integración con PostgreSQL mediante Testcontainers:

```bash
./gradlew check
```

---

## Próximos pasos

- Gestiona productos, planes, claves de API, webhooks y reconciliación visualmente en la [Guía del Panel de Administración](../guides/admin-dashboard.md).
- Aprende cómo integrar el checkout alojado y gestionar `successUrl` en la [Guía de integración de Checkout](../guides/checkout-flow.md).
- Conecta los webhooks de Stripe en local con la [Guía de configuración de Stripe](../guides/stripe.md).
