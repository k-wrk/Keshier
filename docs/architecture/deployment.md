# Production Deployment

Keshier is built to run **anywhere** that provides Docker and PostgreSQL — AWS, GCP, Fly.io, Railway, DigitalOcean, Render, or bare metal — with zero cloud lock-in.

---

## Infrastructure Requirements

| Component | Requirement |
| :--- | :--- |
| **Application** | Docker container (`Dockerfile` included). Allocate at least **1 GB RAM** for the JVM (**2 GB** recommended). Supports 1 or more replicas. |
| **Database** | Managed PostgreSQL 16+ with **automated backups** and **Point-in-Time Recovery (PITR)** in the same region/network as the app. |
| **Secrets** | Provider API keys, webhook signing secrets, and DB password injected via env vars or mounted files (`file:/path`). Never baked into images or committed to Git. |
| **TLS** | Terminated at your load balancer or reverse proxy with a valid certificate. |
| **Domain** | Stable dedicated hostname (e.g., `billing.example.com`) used by both products and provider webhook configurations. |
| **Logs** | Structured JSON (`logstash`) written to `stdout` when `SPRING_PROFILES_ACTIVE=production`. |
| **Health Checks** | Configure liveness/readiness probes on `GET /actuator/health/liveness` and `GET /actuator/health/readiness`. |

---

## Security Isolation

!!! warning "Run Keshier on dedicated infrastructure"
    Keshier should run in its own isolated container/service and database — never sharing servers, databases, or `.env` files with product applications. Payment provider secrets stay strictly confined to Keshier.

---

## Multi-Instance Scaling

Running multiple replicas of Keshier behind a load balancer is safe out of the box:

- **HTTP API:** completely stateless.
- **Webhook worker:** uses PostgreSQL `FOR UPDATE SKIP LOCKED`, so multiple replicas process different rows without contention.
- **Scheduled reconciler:** uses a PostgreSQL advisory lock (`pg_try_advisory_lock`) so only one replica executes each reconciliation cycle.

---

## Portability Rules

| Rule | Benefit |
| :--- | :--- |
| Containerized + env-var configuration | Runs identically on any container platform |
| Standard PostgreSQL (no proprietary extensions) | Migrate via `pg_dump`/restore or logical replication |
| Flyway migrations from day one | Reproducible schema on any environment |
| PostgreSQL-backed queue (`webhook_event`) | No dependency on SQS, Pub/Sub, or managed Kafka |
| `EnvSecretResolver` (env + `file:`) | Plugs into any secret manager without code changes |
| Isolated `security` layer | Swap API Keys for JWT or platform tokens cleanly |

---

## Migrating Hosting Providers

Because both your products and payment providers point to `billing.example.com`:

1. Provision PostgreSQL on the new host, restore a test dump, and verify Flyway (`flyway validate`).
2. Start Keshier on the new host pointing to the new database (not yet receiving webhooks).
3. During a brief cutover window: pause the worker on the old host, run the final `pg_dump` / logical replication sync, and restore.
4. Switch DNS for `billing.example.com` to the new host.
5. Keep the old host warm for a few days; scheduled reconciliation automatically covers any edge-case gap.
