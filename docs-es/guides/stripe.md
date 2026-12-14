# Configuración de Stripe + Keshier

Esta guía paso a paso te lleva a través de la conexión de **Stripe** con **Keshier** — desde la creación de productos y webhooks en el Panel de Stripe hasta la ejecución de un checkout de prueba completo y el paso a producción.

---

## Cómo se dividen las responsabilidades

| Componente | Responsabilidad |
| :--- | :--- |
| **Tu producto** | Muestra los planes, llama a Keshier `/v1` desde su backend, redirige a los usuarios a la URL de checkout y consulta `GET /entitlements`. **Nunca** importa el SDK de Stripe, almacena claves de Stripe ni recibe webhooks de Stripe. |
| **Keshier** | Mapea planes/precios con Stripe, crea clientes y sesiones de Checkout de Stripe, valida `Stripe-Signature`, refleja suscripciones y calcula entitlements. |
| **Stripe** | Aloja **Stripe Checkout** (alcance PCI), almacena métodos de pago, ejecuta la facturación recurrente y **Smart Retries**, y envía webhooks firmados a Keshier. |

---

## Paso 1: Configura el Panel de Stripe

En el **Panel de Stripe** (usa el **Modo de prueba** para `local`/`staging` y el **Modo de producción** para `production`):

### 1.1 Crea productos y precios recurrentes

1. Ve a **Product catalog → Add product**.
2. Crea tu producto y añade uno o más precios **recurrentes** (por ejemplo, *Pro Monthly — USD \$19.90* y *Pro Yearly — USD \$199.00*).
3. Abre tu producto en **Product catalog**, baja hasta **Pricing** y copia el **API ID** (`price_...`) de cada precio recurrente.

!!! note "Solo necesitas `price_...` — nunca `prod_...`"
    Keshier nunca utiliza el Product ID de Stripe (`prod_...`). El único ID del catálogo de Stripe que pegarás en Keshier es el **Price ID** (`price_...`), en el Paso 3.

### 1.2 Obtén tu clave secreta de API de Stripe

1. Asegúrate de tener activo **Test mode / Sandbox** para pruebas (o **Live mode** para producción).
2. Ve a **Developers → API keys**.
3. **No** necesitas crear una clave nueva: copia directamente la **Secret key** predeterminada (`Full access`) en la primera fila (`sk_test_...` para pruebas o `sk_live_...` para producción).

### 1.3 Crea el destino de webhook

1. Ve a **Developers → Webhooks → Add destination** (o **Add endpoint**).
2. En **Select events**:
   - **Event destination scope:** mantén **`Your account`**.
   - **Payload style:** selecciona **`Snapshot`** *(obligatorio — **no** elijas `Thin`, ya que Keshier procesa el payload completo v1)*.
   - Selecciona estos **6 eventos**:
     - `checkout.session.completed`
     - `customer.subscription.created`
     - `customer.subscription.updated`
     - `customer.subscription.deleted`
     - `invoice.paid`
     - `invoice.payment_failed`
   - Pulsa **Continue**.
3. En **Choose destination type**, selecciona **`Webhook endpoint`** → **Continue**.
4. En **Configure your destination**, configura la **Endpoint URL** como:

    ```text
    https://billing.yourdomain.com/webhooks/stripe/main
    ```

    *(Formato de ruta: `/webhooks/{provider}/{accountKey}`. Consejo: usa `/webhooks/stripe/test` con Account Key `test` en modo prueba para que conviva sin conflictos con `/webhooks/stripe/main` en producción.)*

5. Pulsa **Create destination**, luego haz clic en **Reveal** en **Signing secret** y copia el valor **`whsec_...`**.

!!! tip "Habilita Smart Retries y correos de pagos fallidos"
    En **Settings → Billing → Subscriptions and emails**, habilita **Smart Retries** y los correos a clientes por pagos fallidos. Como Keshier no construye un portal de facturación propio, los enlaces de factura y pago alojados de Stripe permiten a los clientes actualizar tarjetas caducadas sin esfuerzo.

---

## Paso 2: Configura los secretos de Stripe y de administración en Keshier

Por seguridad, **los secretos de Stripe nunca se guardan en PostgreSQL ni se introducen en el Panel de Administración**. En su lugar, eliges un nombre lógico de **`Secret Ref`** (p. ej., `STRIPE_TEST` o `STRIPE_MAIN`) al registrar la cuenta en el Dashboard, y Keshier resuelve las claves reales en tiempo de ejecución desde variables de entorno (o archivos `file:`) con esta regla exacta:

```text
KESHIER_SECRET_ + <SECRET_REF> + _API_KEY
KESHIER_SECRET_ + <SECRET_REF> + _WEBHOOK_SECRET
```

Configura las variables necesarias en tu `.env`, entorno de contenedor, `keshier.json` (Konvey) o gestor de secretos:

=== "Variables de entorno"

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

=== "Archivos de secretos de Docker / Kubernetes"

    ```dotenv
    KESHIER_ADMIN_API_KEY=file:/run/secrets/keshier_admin_api_key
    KESHIER_SECRETS_PREFIX=KESHIER_SECRET_
    KESHIER_SECRET_STRIPE_MAIN_API_KEY=file:/run/secrets/stripe_main_api_key
    KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=file:/run/secrets/stripe_main_webhook_secret
    ```

!!! warning "Nunca mezcles claves de prueba y producción"
    Mantén `sk_test_...` estrictamente en cuentas de prueba (`STRIPE_TEST` / `local`/`staging`) y `sk_live_...` estrictamente en producción (`STRIPE_MAIN`).

---

## Paso 3: Registra cuenta, plan y precio

Puedes registrar tu cuenta de Stripe, producto, API key, plan y el ID `price_...` de forma visual en el **[Panel de Administración](admin-dashboard.md)** (`/admin/`) o automatizarlo mediante la Admin API (`cURL`) — **sin necesidad de acceso directo a la base de datos**:

=== "Panel de Administración (/admin/)"

    Abre `http://localhost:8080/admin/` (o `https://billing.yourdomain.com/admin/`) e inicia sesión con las credenciales de Superadmin:

    1. **Registra la cuenta del proveedor Stripe:**
       - Ve a **Provider Accounts → New Provider Account**.
       - Configura **Provider** como `stripe`, **Account Key** como `main` (o `test` para pruebas — debe coincidir con `/webhooks/stripe/<accountKey>`), **Display Name** como `Stripe Main`, **Secret Ref** como `STRIPE_MAIN` (o `STRIPE_TEST` — debe coincidir con `KESHIER_SECRET_<SECRET_REF>_*`) y **Country** como `US` (o tu país), y pulsa **Save**.
    2. **Crea tu producto:**
       - Ve a **Products & Plans → New Product**.
       - Introduce **Product Key** `acme-app` y **Display Name** `Acme App`, y pulsa **Create Product**.
       - **Importante:** **Product Key** es el slug de **tu aplicación** (solo minúsculas, números, `-` o `_` — **no** pegues el `prod_...` de Stripe aquí).
    3. **Genera una API Key para el producto:**
       - Pulsa **Manage catalog** en la tarjeta de `Acme App` y cambia a la pestaña **API Clients**.
       - Pulsa **Issue API Key**, introduce un nombre (p. ej., `Acme Backend`) y pulsa **Generate Key**.
       - Copia la clave `ksh_...` del modal (se muestra **una sola vez**) y guárdala en el gestor de secretos de tu producto.
    4. **Crea el plan y sus entitlements:**
       - Vuelve a la pestaña **Plans & Prices** y pulsa **New Plan**.
       - Rellena los campos del plan:
         - **Plan Key:** slug en minúsculas (p. ej., `pro`)
         - **Plan Name:** nombre visible (p. ej., `Pro Plan`)
         - **Segment:** `B2C` (usuarios individuales) o `B2B` (organizaciones/equipos)
         - **Billing Model:** `flat` (precio fijo recurrente) o `per_seat` (por asiento)
         - **Group Key:** déjalo vacío salvo que quieras agrupar planes mutuamente excluyentes para upgrades/downgrades
         - **Past Due Grace Days:** días manteniendo acceso si falla el cobro de renovación mientras Stripe reintenta (p. ej., `3` o `7`; `0` revoca de inmediato)
         - **Entitlements / Features (JSON):** permisos que desbloquea el plan — `flags` son interruptores booleanos (`true`/`false`) y `limits` son cuotas numéricas con regla `merge` (`sum`, `max` o `min`) si el cliente tiene varios planes (ver [Suscripciones y Entitlements](../concepts/subscriptions-entitlements.md)):
           ```json
           {
             "flags": { "export_hd": true },
             "limits": { "extra_projects": { "value": 10, "merge": "sum" } }
           }
           ```
       - Pulsa **Save Plan**.
    5. **Vincula tu Price ID de Stripe:**
       - En la tarjeta de `Pro Plan`, pulsa **Add Price**.
       - Selecciona `Stripe Main (stripe/main)`, pega tu **Provider Price ID** real de Stripe (`price_...` copiado en **Product catalog → Pricing**), define **Currency** `USD`, **Interval** `month`, **Count** `1` y **Amount (minor units)** `1990` (para USD \$19.90), y pulsa **Add Price**.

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

## Paso 4: Prueba de extremo a extremo en local con Stripe CLI

1. Instala [Stripe CLI](https://docs.stripe.com/stripe-cli) e inicia sesión con `stripe login`.
2. Empieza a reenviar los webhooks de prueba de Stripe a tu instancia local de Keshier:

    ```bash
    stripe listen --forward-to http://localhost:8080/webhooks/stripe/main
    ```

3. Copia el `whsec_...` temporal que muestra la CLI en `KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET` e inicia Keshier.
4. Ejecuta un flujo de checkout completo:

    ```bash
    # Usa la API_KEY generada en el Paso 3
    export API_KEY="<tu-product-api-key>"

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

5. Abre la URL `https://checkout.stripe.com/...` devuelta en tu navegador y paga con la tarjeta de prueba de Stripe (`4242 4242 4242 4242`, cualquier fecha futura y cualquier CVC de 3 dígitos).
6. Verifica que Keshier recibió el webhook y sincronizó la suscripción:

    ```bash
    curl -s "http://localhost:8080/v1/products/acme-app/customers/$ULID/entitlements" \
      -H "Authorization: Bearer $API_KEY" | jq
    ```

    Deberías ver `"hasAccess": true`, `validUntil`, y las `flags` y `limits` de tu plan.

---

## Paso 5: Lista de verificación para producción y comportamiento del ciclo de vida

Antes de cambiar a tráfico real:

- El Panel de Stripe está en **Modo de producción** con IDs reales `price_...` mapeados en `plan_price`.
- El endpoint de webhook apunta a `https://billing.yourdomain.com/webhooks/stripe/main` sobre HTTPS válido.
- `KESHIER_SECRET_STRIPE_MAIN_API_KEY` (`sk_live_...`) y `KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET` (`whsec_...`) se cargan desde tu gestor de secretos.
- `SPRING_PROFILES_ACTIVE=production` y `KESHIER_WORKER_ENABLED=true`.

### Cómo funcionan los eventos continuos

- **Renovaciones:** automáticas en Stripe; los webhooks actualizan `current_period_end` en Keshier.
- **Pagos fallidos:** Stripe reintenta mediante Smart Retries; Keshier establece `status = past_due` y conserva el acceso durante `plan.past_due_grace_days`.
- **Cancelaciones:** llamar a `POST .../subscriptions/{id}/cancel` (por defecto `atPeriodEnd: true`) actualiza Stripe y sincroniza inmediatamente `cancel_at_period_end = true` en Keshier.
- **Actualización de asientos (B2B):** llamar a `PATCH .../subscriptions/{id}` con una nueva `quantity` actualiza la cantidad del ítem de suscripción en Stripe y sincroniza la instantánea.
