# Configuración

Keshier sigue la metodología *twelve-factor*: **toda la configuración en tiempo de ejecución se proporciona mediante variables de entorno** (o archivos de secretos montados), con valores predeterminados razonables para desarrollo local en `application.yml`.

---

## Variables de entorno

| Variable | Valor por defecto | Descripción |
| :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | `local` | Perfil de Spring activo (`local`, `staging`, `production`). Activar `production` cambia los registros de consola a JSON estructurado (formato `logstash`). |
| `KESHIER_DB_URL` | `jdbc:postgresql://localhost:5432/keshier` | URL de conexión JDBC para PostgreSQL. |
| `KESHIER_DB_USER` | `keshier` | Usuario de PostgreSQL. |
| `KESHIER_DB_PASSWORD` | `keshier_local_password` | Contraseña de PostgreSQL. |
| `KESHIER_SECRETS_PREFIX` | `KESHIER_SECRET_` | Prefijo utilizado por `EnvSecretResolver` para buscar secretos de proveedores. |
| `KESHIER_ADMIN_API_KEY` | *(vacío — deshabilitado)* | Clave Bearer maestra para `/v1/admin/**` (admite `file:/path` para secretos montados). Déjala vacía para deshabilitar el acceso admin vía Bearer. |
| `KESHIER_DEPLOY_CONFIG` | *(vacío)* | Ruta al archivo `keshier-deploy.json` que configura el panel `/admin/` y las credenciales del Superadmin (admite `file:/path`). Consulta [Panel de Administración](../guides/admin-dashboard.md). |
| `KESHIER_DASHBOARD_ENABLED` | *(automático)* | Habilita o deshabilita el inicio de sesión en `/admin/`. Por defecto `true` si se configuran credenciales de Superadmin. |
| `KESHIER_DASHBOARD_SESSION_TTL_MINUTES` | `480` | Duración de la sesión del panel en minutos (8 horas por defecto; rango `5` a `43200`). |
| `KESHIER_SUPERADMIN_EMAIL` | *(vacío)* | Correo del Superadmin mediante variable de entorno cuando no se usa `keshier-deploy.json`. |
| `KESHIER_SUPERADMIN_PASSWORD` | *(vacío)* | Contraseña del Superadmin (texto plano, hash BCrypt o `file:/path`) cuando no se usa `keshier-deploy.json`. |
| `KESHIER_PUBLIC_BASE_URL` | `http://localhost:8080` | URL base pública del servicio Keshier (p. ej., `https://billing.example.com`). |
| `KESHIER_WORKER_ENABLED` | `true` | Habilita o deshabilita el worker en segundo plano que procesa webhooks. |
| `KESHIER_RECONCILE_CRON` | `0 0 4 * * *` | Expresión cron de Spring para la tarea programada de reconciliación (por defecto: todos los días a las 04:00). |
| `KESHIER_RETENTION_ENABLED` | `true` | Habilita la limpieza programada (LGPD/GDPR) de JSON antiguos en `webhook_event.payload` y claves de idempotencia expiradas. |
| `KESHIER_WEBHOOK_PAYLOAD_RETENTION_DAYS` | `60` | Días para conservar el `webhook_event.payload` sin procesar tras su procesamiento antes de establecerlo a `NULL`. |
| `KESHIER_RETENTION_CRON` | `0 30 3 * * *` | Expresión cron para la tarea de purga de retención (por defecto: todos los días a las 03:30). |
| `KESHIER_IDEMPOTENCY_TTL_HOURS` | `24` | Horas durante las cuales se almacenan en caché las respuestas de `Idempotency-Key` antes de expirar. |

---

## Resolución de secretos de proveedores

Keshier **nunca almacena credenciales de proveedores en la base de datos ni en Git**. En su lugar, cada fila de `provider_account` guarda únicamente una referencia simbólica en `secret_ref` (por ejemplo, `STRIPE_MAIN`).

En tiempo de ejecución, `EnvSecretResolver` resuelve los secretos usando:

```text
{KESHIER_SECRETS_PREFIX}{NORMALIZED_SECRET_REF}_{SUFFIX}
```

Cualquier carácter no alfanumérico en `secret_ref` se normaliza a guiones bajos (`_`) y se convierte a mayúsculas.

### Ejemplo para `secret_ref = "STRIPE_MAIN"`

| Secreto requerido | Sufijo | Variable de entorno resuelta |
| :--- | :--- | :--- |
| Clave de API de Stripe | `API_KEY` | `KESHIER_SECRET_STRIPE_MAIN_API_KEY` |
| Secreto de firma de webhook de Stripe | `WEBHOOK_SECRET` | `KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET` |

### Archivos de secretos montados (prefijo `file:`)

Si tu plataforma monta secretos como archivos (como Docker Secrets, Kubernetes Secrets o Vault Agent), antepón `file:` al valor y Keshier leerá y recortará el contenido del archivo automáticamente:

```dotenv
KESHIER_SECRET_STRIPE_MAIN_API_KEY=file:/run/secrets/stripe_main_api_key
KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=file:/run/secrets/stripe_main_webhook_secret
```

!!! warning "Nunca mezcles credenciales de prueba y producción"
    Mantén siempre las claves de prueba de Stripe (`sk_test_...`, `whsec_...`) estrictamente aisladas en los entornos `local` y `staging`. Nunca cargues claves de producción y de prueba en la misma instancia de Keshier.

---

## Entornos

| Entorno | Base de datos | Proveedores | Registros (Logging) |
| :--- | :--- | :--- | :--- |
| `local` | PostgreSQL mediante Docker Compose (Testcontainers para pruebas) | Modo prueba/sandbox del proveedor + Stripe CLI | Consola legible para humanos |
| `staging` | PostgreSQL dedicado de staging | Modo prueba/sandbox del proveedor | Estructurado o consola |
| `production` | PostgreSQL gestionado con copias de seguridad automáticas y PITR | Cuentas reales de producción | JSON (`logstash`) en `stdout` |

---

## Observabilidad y endpoints de salud

Keshier expone los endpoints de Spring Boot Actuator de serie:

| Endpoint | Propósito |
| :--- | :--- |
| `GET /actuator/health` | Comprobación general del estado de salud del servicio. |
| `GET /actuator/health/liveness` | Sonda de actividad (liveness probe) para Kubernetes / orquestadores de contenedores. |
| `GET /actuator/health/readiness` | Sonda de disponibilidad (readiness probe; verifica la conectividad con la base de datos). |
| `GET /actuator/prometheus` | Métricas en formato Prometheus (JVM, HTTP, pool de base de datos). |

!!! tip "Migraciones de base de datos"
    Flyway está habilitado por defecto (`spring.flyway.validate-on-migrate: true`) y ejecuta automáticamente las migraciones ubicadas en `classpath:db/migration` cuando se inicia Keshier.
