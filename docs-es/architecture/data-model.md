# Modelo de Datos

El esquema PostgreSQL de Keshier (`V1__init.sql`) utiliza características estándar de SQL (`text` + restricciones `CHECK` en lugar de `ENUM`s de Postgres para migraciones más fluidas, unidades mínimas `bigint` para dinero e índices únicos parciales para invariantes de dominio).

---

## Diagrama Entidad-Relación

![Diagrama Entidad-Relación de Keshier](../assets/diagrams/data-model-er.svg)

---

## Arquitectura de paquetes

| Paquete | Responsabilidad |
| :--- | :--- |
| `catalog` | Productos, planes, precios y cuentas de proveedores |
| `customers` | Directorio global de clientes (ULID + correo electrónico) y referencias de clientes en proveedores |
| `subscriptions` | Espejo de suscripciones, sincronización por instantáneas y agregación de entitlements |
| `checkout` | Orquestación de sesiones de checkout alojado |
| `providers` | Interfaz `BillingProvider`, `ProviderRegistry` y adaptadores (`stripe`, ...) |
| `ingest` | Controlador de webhooks entrantes, verificación de firma, repositorio de cola y worker |
| `reconcile` | Tarea programada de reconciliación contra cuentas de proveedores activas |
| `security` | Filtro de autenticación por API Key y `ProductAccessGuard` |
| `common` | Propiedades compartidas, `SecretResolver` y manejo de excepciones RFC 9457 |

Regla de dependencia: los paquetes de dominio nunca importan adaptadores concretos de proveedores. El dominio define `BillingProvider`; los adaptadores la implementan.

---

## Referencia de tablas

Todas las tablas incluyen `created_at`; las tablas mutables también incluyen `updated_at`.

| Tabla | Columnas clave | Restricciones e índices |
| :--- | :--- | :--- |
| `product` | `id` (uuid), `key`, `name`, `active` | `UNIQUE (key)` |
| `provider_account` | `id` (uuid), `provider`, `key`, `display_name`, `country`, `secret_ref`, `active` | `UNIQUE (provider, key)`; `CHECK (provider IN (...))` |
| `plan` | `id` (uuid), `product_id`, `key`, `name`, `segment`, `billing_model`, `group_key?`, `features` (jsonb), `past_due_grace_days`, `active` | `UNIQUE (product_id, key)` |
| `plan_price` | `id` (uuid), `plan_id`, `provider_account_id`, `provider_price_id`, `currency`, `interval`, `interval_count`, `amount_minor`, `active` | `UNIQUE (provider_account_id, provider_price_id)` |
| `api_client` | `id` (uuid), `product_id`, `name`, `key_prefix`, `key_hash`, `active` | `UNIQUE (key_hash)` (SHA-256 hex) |
| `customer` | `id` (**ULID, 26 caracteres**), `email`, `name?`, `tax_id?`, `country?` | `UNIQUE (email)` (minúsculas); formato ULID validado |
| `customer_provider_ref` | `customer_id`, `provider_account_id`, `provider_customer_id` | `PK (customer_id, provider_account_id)`; `UNIQUE (provider_account_id, provider_customer_id)` |
| `subscription` | `id` (uuid), `customer_id`, `plan_id`, `plan_price_id`, `provider_account_id`, `provider_ref`, `status`, `quantity`, `collection_method`, `current_period_start/end`, `trial_end`, `cancel_at_period_end`, `canceled_at`, `ended_at`, `source_event_at` | `UNIQUE (provider_account_id, provider_ref)`; índice único parcial sobre `(customer_id, plan_id)` para estados activos |
| `webhook_event` | `id` (bigint), `provider_account_id`, `event_id`, `event_type`, `kind`, `resource_ref?`, `payload` (jsonb), `provider_created_at`, `status`, `attempts`, `next_attempt_at`, `last_error`, `received_at`, `processed_at` | `UNIQUE (provider_account_id, event_id)`; índice parcial sobre `status = 'received'` |

---

## Integridad y privacidad (LGPD / GDPR)

| Garantía | Mecanismo |
| :--- | :--- |
| Sin procesamiento duplicado de webhooks | `UNIQUE (provider_account_id, event_id)` |
| Sin suscripciones reflejadas duplicadas | `UNIQUE (provider_account_id, provider_ref)` |
| Sin suscripciones activas duplicadas al mismo plan | Índice único parcial sobre `(customer_id, plan_id)` |
| Único cliente global por correo electrónico | `UNIQUE (email)` (minúsculas) |
| Los webhooks retrasados no pueden retroceder el estado | `snapshot.providerUpdatedAt >= subscription.source_event_at` |

Keshier almacena solo los datos personales mínimos (correo electrónico, nombre e identificación fiscal opcionales). El JSON sin procesar de `webhook_event.payload` debe purgarse tras una ventana de retención (p. ej., 30–90 días) conservando los metadatos de auditoría.
