# Deploy with Docker

Keshier ships with a production-ready multi-stage `Dockerfile` based on **Eclipse Temurin 25 (Alpine JRE)**, running as a non-root user (`keshier`) on port `8080` with container-aware JVM memory sizing (`-XX:MaxRAMPercentage=75.0`).

---

## 1. Build the Docker Image

From the repository root:

```bash
docker build -t keshier:latest .
```

The multi-stage build compiles the built-in Vue 3 Admin Dashboard in a Node 22 stage, embeds it into the Spring Boot fat JAR in a JDK 25 stage, and copies only `app.jar` into a minimal JRE 25 Alpine runtime image (no Node.js in production).

---

## 2. Run with `docker run`

If you already have a managed PostgreSQL instance (RDS, Cloud SQL, Neon, Supabase, DigitalOcean, etc.), you can start Keshier directly:

```bash
docker run -d \
  --name keshier \
  --restart unless-stopped \
  -p 8080:8080 \
  --memory="1536m" \
  -e SPRING_PROFILES_ACTIVE=production \
  -e KESHIER_DB_URL="jdbc:postgresql://db.internal:5432/keshier?sslmode=require" \
  -e KESHIER_DB_USER="keshier" \
  -e KESHIER_DB_PASSWORD="your-strong-db-password" \
  -e KESHIER_PUBLIC_BASE_URL="https://billing.yourdomain.com" \
  -e KESHIER_SECRETS_PREFIX="KESHIER_SECRET_" \
  -e KESHIER_ADMIN_API_KEY="ksh_admin_your_strong_secret" \
  -e KESHIER_WORKER_ENABLED="true" \
  -e KESHIER_RECONCILE_CRON="0 0 4 * * *" \
  -e KESHIER_SECRET_STRIPE_MAIN_API_KEY="sk_live_..." \
  -e KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET="whsec_..." \
  keshier:latest
```

!!! tip "Use `--env-file` or mounted secret files in production"
    Avoid passing live secrets directly in shell history. Pass `--env-file /etc/keshier/keshier.env` or mount secret files and reference them with the `file:` prefix (see below).

---

## 3. Production Docker Compose Example

For a self-hosted VPS or Docker host (with PostgreSQL 17 and automatic HTTPS via Caddy):

```yaml title="docker-compose.prod.yml"
services:
  postgres:
    image: postgres:17-alpine
    restart: unless-stopped
    environment:
      POSTGRES_DB: keshier
      POSTGRES_USER: keshier
      POSTGRES_PASSWORD: ${KESHIER_DB_PASSWORD}
    volumes:
      - keshier_pgdata:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U keshier -d keshier"]
      interval: 5s
      timeout: 5s
      retries: 10

  keshier:
    build: .
    image: keshier:latest
    restart: unless-stopped
    depends_on:
      postgres:
        condition: service_healthy
    deploy:
      resources:
        limits:
          memory: 1536M
    environment:
      SPRING_PROFILES_ACTIVE: production
      KESHIER_DB_URL: jdbc:postgresql://postgres:5432/keshier
      KESHIER_DB_USER: keshier
      KESHIER_DB_PASSWORD: ${KESHIER_DB_PASSWORD}
      KESHIER_PUBLIC_BASE_URL: https://billing.yourdomain.com
      KESHIER_SECRETS_PREFIX: KESHIER_SECRET_
      KESHIER_WORKER_ENABLED: "true"
      KESHIER_RECONCILE_CRON: "0 0 4 * * *"
      # Admin Dashboard (/admin/) deploy JSON with Superadmin credentials
      KESHIER_DEPLOY_CONFIG: /run/secrets/keshier-deploy.json
      # Option A: read secrets from mounted files (recommended)
      KESHIER_SECRET_STRIPE_MAIN_API_KEY: file:/run/secrets/stripe_main_api_key
      KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET: file:/run/secrets/stripe_main_webhook_secret
    volumes:
      - ./secrets/keshier-deploy.json:/run/secrets/keshier-deploy.json:ro
      - ./secrets/stripe_main_api_key:/run/secrets/stripe_main_api_key:ro
      - ./secrets/stripe_main_webhook_secret:/run/secrets/stripe_main_webhook_secret:ro
    healthcheck:
      test: ["CMD-SHELL", "wget -qO- http://localhost:8080/actuator/health/readiness | grep -q '\"status\":\"UP\"'"]
      interval: 15s
      timeout: 5s
      retries: 5
      start_period: 30s
    ports:
      - "127.0.0.1:8080:8080"

  caddy:
    image: caddy:2-alpine
    restart: unless-stopped
    depends_on:
      keshier:
        condition: service_healthy
    ports:
      - "80:80"
      - "443:443"
    volumes:
      - ./Caddyfile:/etc/caddy/Caddyfile:ro
      - caddy_data:/data
      - caddy_config:/config

volumes:
  keshier_pgdata:
  caddy_data:
  caddy_config:
```

Minimal `Caddyfile` for automatic Let's Encrypt TLS:

```caddyfile title="Caddyfile"
billing.yourdomain.com {
    reverse_proxy keshier:8080
}
```

Start the stack:

```bash
docker compose -f docker-compose.prod.yml up -d --build
```

---

## 4. Verify the Deployment

1. **Check health probes:**

    ```bash
    curl -s https://billing.yourdomain.com/actuator/health
    ```

    ```json
    {"status":"UP"}
    ```

2. **Inspect structured JSON logs** (enabled automatically under `SPRING_PROFILES_ACTIVE=production`):

    ```bash
    docker logs -f keshier
    ```

    Confirm Flyway applied all migrations (`V1`–`V3`) cleanly with no errors.

3. **Access the Admin Dashboard** (if `KESHIER_DEPLOY_CONFIG` or `KESHIER_SUPERADMIN_PASSWORD` is configured):

    Open `https://billing.yourdomain.com/admin/` and sign in with your Superadmin credentials. See the [Admin Dashboard Guide](admin-dashboard.md) for full details.

4. **Verify Prometheus metrics** (keep `/actuator/prometheus` restricted to your internal network if exposed via reverse proxy):

    ```bash
    curl -s http://127.0.0.1:8080/actuator/prometheus | head -n 20
    ```

---

## 5. Updating & Scaling

- **Rolling updates:** build/pull the new image and recreate the `keshier` container. Flyway migrations run automatically on startup before the readiness probe turns `UP`.
- **Multiple replicas:** running 2+ `keshier` containers behind a load balancer is safe out of the box — the webhook worker uses `FOR UPDATE SKIP LOCKED` and the reconciler uses `pg_try_advisory_lock`.
- **Backups:** for production workloads, always prefer a managed PostgreSQL service with automated daily backups and Point-in-Time Recovery (PITR). See [Production Deployment](../architecture/deployment.md) for full operational guidelines.
