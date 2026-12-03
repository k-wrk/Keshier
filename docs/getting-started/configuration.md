# Configuration

Keshier follows the twelve-factor methodology: **all runtime configuration is supplied via environment variables** (or mounted secret files), with sensible defaults for local development in `application.yml`.

---

## Environment Variables

| Variable | Default | Description |
| :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | `local` | Active Spring profile (`local`, `staging`, `production`). Enabling `production` switches console logs to structured JSON (`logstash` format). |
| `KESHIER_DB_URL` | `jdbc:postgresql://localhost:5432/keshier` | JDBC connection URL for PostgreSQL. |
| `KESHIER_DB_USER` | `keshier` | PostgreSQL username. |
| `KESHIER_DB_PASSWORD` | `keshier_local_password` | PostgreSQL password. |
| `KESHIER_SECRETS_PREFIX` | `KESHIER_SECRET_` | Prefix used by `EnvSecretResolver` to look up provider secrets. |
| `KESHIER_ADMIN_API_KEY` | *(empty — disabled)* | Master Bearer key for `/v1/admin/**` (supports `file:/path` for mounted secrets). Leave empty to disable Bearer admin access. |
| `KESHIER_DEPLOY_CONFIG` | *(empty)* | Path to `keshier-deploy.json` configuring the `/admin/` dashboard and Superadmin credentials (supports `file:/path`). See [Admin Dashboard](../guides/admin-dashboard.md). |
| `KESHIER_DASHBOARD_ENABLED` | *(auto)* | Enables or disables login on `/admin/`. Defaults to `true` when Superadmin credentials are provided. |
| `KESHIER_DASHBOARD_SESSION_TTL_MINUTES` | `480` | Dashboard session cookie lifetime in minutes (8 hours by default; range `5` to `43200`). |
| `KESHIER_SUPERADMIN_EMAIL` | *(empty)* | Fallback Superadmin email when not using `keshier-deploy.json`. |
| `KESHIER_SUPERADMIN_PASSWORD` | *(empty)* | Fallback Superadmin password (plaintext, BCrypt hash, or `file:/path`) when not using `keshier-deploy.json`. |
| `KESHIER_PUBLIC_BASE_URL` | `http://localhost:8080` | Public base URL of the Keshier service (e.g., `https://billing.example.com`). |
| `KESHIER_WORKER_ENABLED` | `true` | Enables or disables the background webhook processing worker. |
| `KESHIER_RECONCILE_CRON` | `0 0 4 * * *` | Spring cron expression for the scheduled reconciliation job (default: 04:00 daily). |
| `KESHIER_RETENTION_ENABLED` | `true` | Enables scheduled LGPD/GDPR cleanup of old `webhook_event.payload` JSON and expired idempotency keys. |
| `KESHIER_WEBHOOK_PAYLOAD_RETENTION_DAYS` | `60` | Days to retain raw `webhook_event.payload` after processing before setting it to `NULL`. |
| `KESHIER_RETENTION_CRON` | `0 30 3 * * *` | Cron expression for the retention purge job (default: 03:30 daily). |
| `KESHIER_IDEMPOTENCY_TTL_HOURS` | `24` | Hours to cache `Idempotency-Key` responses before expiration. |

---

## Provider Secret Resolution

Keshier **never stores provider credentials in the database or in Git**. Instead, each `provider_account` row stores only a symbolic reference in `secret_ref` (for example, `STRIPE_MAIN`).

At runtime, `EnvSecretResolver` resolves secrets using:

```text
{KESHIER_SECRETS_PREFIX}{NORMALIZED_SECRET_REF}_{SUFFIX}
```

Any non-alphanumeric characters in `secret_ref` are normalized to underscores (`_`) and uppercased.

### Example for `secret_ref = "STRIPE_MAIN"`

| Required Secret | Suffix | Resolved Environment Variable |
| :--- | :--- | :--- |
| Stripe API key | `API_KEY` | `KESHIER_SECRET_STRIPE_MAIN_API_KEY` |
| Stripe webhook signing secret | `WEBHOOK_SECRET` | `KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET` |

### Mounted Secret Files (`file:` prefix)

If your platform mounts secrets as files (such as Docker Secrets, Kubernetes Secrets, or Vault Agent), prefix the value with `file:` and Keshier will read and trim the file contents automatically:

```dotenv
KESHIER_SECRET_STRIPE_MAIN_API_KEY=file:/run/secrets/stripe_main_api_key
KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=file:/run/secrets/stripe_main_webhook_secret
```

!!! warning "Never mix test and production credentials"
    Always keep Stripe test keys (`sk_test_...`, `whsec_...`) strictly isolated to `local` and `staging` environments. Never load live and test keys into the same Keshier instance.

---

## Environments

| Environment | Database | Providers | Logging |
| :--- | :--- | :--- | :--- |
| `local` | PostgreSQL via Docker Compose (Testcontainers for tests) | Provider test/sandbox mode + Stripe CLI | Human-readable console |
| `staging` | Dedicated staging PostgreSQL | Provider test/sandbox mode | Structured or console |
| `production` | Managed PostgreSQL with automated backups and PITR | Live production accounts | JSON (`logstash`) to `stdout` |

---

## Observability & Health Endpoints

Keshier exposes Spring Boot Actuator endpoints out of the box:

| Endpoint | Purpose |
| :--- | :--- |
| `GET /actuator/health` | Overall service health check. |
| `GET /actuator/health/liveness` | Kubernetes / container orchestrator liveness probe. |
| `GET /actuator/health/readiness` | Readiness probe (verifies database connectivity). |
| `GET /actuator/prometheus` | Prometheus-formatted metrics (JVM, HTTP, database pool). |

!!! tip "Database Migrations"
    Flyway is enabled by default (`spring.flyway.validate-on-migrate: true`) and automatically runs migrations located in `classpath:db/migration` when Keshier starts.
