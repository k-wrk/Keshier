# Panel de Administración (Dashboard)

Keshier incluye un **Panel de Administración** integrado servido directamente por la aplicación Spring Boot en `/admin/`, manteniendo el modelo de despliegue en **un solo contenedor** sin servicios adicionales.

Úsalo para gestionar el catálogo de facturación (cuentas de proveedores, productos, claves de API, planes, entitlements y precios) y operar el día a día (buscar clientes, consultar suscripciones, inspeccionar y reintentar webhooks fallidos, y ejecutar reconciliación manual).

---

## 1. Configuración del Superadmin (`keshier-deploy.json`)

La forma recomendada de configurar el panel en despliegue es mediante un archivo JSON indicado por `KESHIER_DEPLOY_CONFIG` (copia `keshier-deploy.example.json` de la raíz del repositorio):

```json title="keshier-deploy.json"
{
  "dashboard": {
    "enabled": true,
    "sessionTtlMinutes": 480
  },
  "superadmin": {
    "email": "admin@keshier.local",
    "password": "change-me-strong-password"
  }
}
```

Inicia Keshier apuntando al archivo:

```bash
KESHIER_DEPLOY_CONFIG=/etc/keshier/keshier-deploy.json
```

### Gestión y rotación de contraseñas

- **Texto plano o hash BCrypt:** `superadmin.password` acepta tanto texto plano (hasheado automáticamente con **BCrypt** al arrancar) como un hash BCrypt existente (`$2a$` / `$2b$` / `$2y$`) si prefieres no almacenar contraseñas en claro.
- **Archivos de secretos:** `superadmin.password` también admite el prefijo `file:/run/secrets/...`.
- **Rotación automática:** Al cambiar la contraseña en `keshier-deploy.json` y reiniciar Keshier, el hash se actualiza y **todas las sesiones anteriores del superadmin se invalidan automáticamente**.
- **Deshabilitado por defecto:** Si no se configura `KESHIER_DEPLOY_CONFIG` ni `KESHIER_SUPERADMIN_PASSWORD` (o si `dashboard.enabled` es `false`), el inicio de sesión del panel permanece deshabilitado.

!!! warning "Nunca hagas commit de `keshier-deploy.json`"
    `keshier-deploy.json` está en `.gitignore`. Inyéctalo siempre en el despliegue mediante volúmenes de solo lectura (`:ro`), Docker/Kubernetes Secrets o tu gestor de secretos de CI/CD.

### Alternativa: Variables de entorno

Si prefieres no montar un archivo JSON, puedes configurar el superadmin directamente mediante variables de entorno:

```dotenv
KESHIER_DASHBOARD_ENABLED=true
KESHIER_DASHBOARD_SESSION_TTL_MINUTES=480
KESHIER_SUPERADMIN_EMAIL=admin@keshier.local
KESHIER_SUPERADMIN_PASSWORD=file:/run/secrets/keshier_superadmin_password
```

---

## 2. Modelo de seguridad

- **Sesiones seguras para múltiples réplicas:** El inicio de sesión genera un token opaco almacenado como hash SHA-256 en PostgreSQL (`admin_session`) y enviado mediante una cookie `HttpOnly; SameSite=Lax` (`keshier_admin_session`, con `Secure` automático bajo HTTPS).
- **Protección CSRF:** Las solicitudes mutables (`POST`, `PATCH`, `DELETE`) autenticadas por cookie en `/v1/admin/**` requieren la cabecera `X-Requested-With: KeshierDashboard` (enviada automáticamente por la interfaz).
- **Protección contra fuerza bruta:** Los intentos fallidos de inicio de sesión tienen límite de tasa por IP y correo (`429 Too Many Requests`).
- **Convivencia con `KESHIER_ADMIN_API_KEY`:** Los scripts de automatización y pipelines de CI pueden seguir usando `Authorization: Bearer <KESHIER_ADMIN_API_KEY>` en `/v1/admin/**`.

---

## 3. Cómo usar el panel

Abre `https://tu-dominio-keshier/admin/` (o `http://localhost:8080/admin/` en local) e inicia sesión con el correo y contraseña del Superadmin.

### Resumen (Overview) y reconciliación manual
- Consulta métricas en tiempo real: productos y planes activos, clientes canónicos, suscripciones activas y estado de la cola de webhooks (fallidos, pendientes y antigüedad del evento pendiente más antiguo).
- Pulsa **Run Reconcile** para ejecutar una reconciliación bajo demanda (`POST /v1/admin/reconcile`) y ver el informe al instante (`accountsChecked`, `subscriptionsScanned`, `divergencesCorrected`, `localOrphansDetected`).

### Cuentas de proveedores (Provider Accounts)
- Registra cuentas de pasarelas de pago (`stripe`, `paypal`, `pagseguro`) con su referencia simbólica `secretRef` (p. ej., `STRIPE_MAIN`), nombre y país.
- Edita metadatos o activa/desactiva cuentas sin tocar SQL.

### Productos, API Clients, Planes y Precios
1. **Crea un Producto** (p. ej., `acme-app`) en **Products & Plans**.
2. Abre **Manage catalog** en la tarjeta del producto:
   - **Pestaña Plans & Prices:** Crea o edita planes (`segment`, `billingModel`, `pastDueGraceDays` y el JSON de `features`). Añade precios por proveedor (`providerPriceId`, `currency`, `interval`, `amountMinor`) y activa o desactiva precios y planes.
   - **Pestaña API Clients:** Genera nuevas claves de API (`ksh_...`). La clave completa se muestra **una sola vez** con botón para copiar; revoca claves comprometidas en cualquier momento.

### Clientes y Suscripciones
- **Customers:** Busca por correo, nombre o ULID canónico. Abre el detalle para ver sus `customer_provider_ref` y suscripciones asociadas.
- **Subscriptions:** Filtra por producto y estado (`active`, `trialing`, `past_due`, `paused`, `incomplete`, `canceled`, `expired`) e inspecciona importes, asientos y fechas de fin de período.

### Webhooks
- Filtra eventos entrantes por estado (`received`, `processed`, `failed`, `ignored`).
- Pulsa **Inspect** para ver el payload JSON formateado (mientras no haya sido purgado por la política de retención LGPD/GDPR) y el detalle de `lastError`.
- Pulsa **Retry** en cualquier evento `failed` o `ignored` para reiniciar sus intentos y volver a encolarlo en el `WebhookWorker`.

---

## 4. Pruebas en local

### Modo integrado (servidor único)
```bash
docker compose up -d
cp keshier-deploy.example.json keshier-deploy.json
KESHIER_DEPLOY_CONFIG=./keshier-deploy.json ./gradlew bootRun
```
Abre **`http://localhost:8080/admin/`**.

### Modo desarrollo frontend (Vite HMR)
Mantén `./gradlew bootRun` en una terminal y arranca el servidor Vue en otra:
```bash
cd dashboard
npm install
npm run dev
```
Abre **`http://localhost:5173/admin/`** (Vite redirige automáticamente `/v1/admin` a `http://localhost:8080`).
