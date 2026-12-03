# Deploy with Konvey

**[Konvey](https://k-wrk.github.io/Konvey/)** is our native, stack-agnostic SSH + Docker TUI/CLI deployer. It automates deploying Keshier to any VPS (DigitalOcean, Hetzner, AWS EC2, etc.) with preflight checks, managed or Docker PostgreSQL, Nginx + TLS reverse proxy, Cloudflare DNS, non-root file secrets, healthcheck verification, and automatic rollbacks.

---

## 1. Install Konvey

Install the native binary via Homebrew:

```bash
brew tap k-wrk/tap
brew install konvey
```

Verify the installation:

```bash
konvey --help
```

> See the [Konvey Installation Guide](https://k-wrk.github.io/Konvey/get-started/installation/) for building from source.

---

## 2. Generate a Deployment Config

You can start from the interactive TUI wizard or the Spring Boot preset:

```bash
konvey --init keshier --stack spring -y
```

Then edit `keshier.json` for your Keshier production environment. Below is a complete example using a **managed PostgreSQL** database, **Nginx + Cloudflare**, and `env:` secret references (so secrets are never committed to disk):

```json
{
  "app": {
    "name": "keshier",
    "repoUrl": "https://github.com/k-wrk/Keshier.git",
    "branch": "main",
    "port": 8080,
    "healthPath": "/actuator/health/readiness"
  },
  "ssh": {
    "host": "your.vps.ip.address",
    "user": "root",
    "port": 22
  },
  "database": {
    "mode": "managed",
    "engine": "postgres",
    "envFormat": "jdbc",
    "host": "your-managed-postgres.db.ondigitalocean.com",
    "port": 25060,
    "name": "keshier",
    "user": "keshier_app",
    "password": "env:KESHIER_DB_PASSWORD",
    "sslMode": "require"
  },
  "proxy": {
    "domain": "billing.example.com",
    "enableNginx": true,
    "enableTls": true,
    "cloudflareToken": "env:CLOUDFLARE_API_TOKEN",
    "cloudflareProxied": true
  },
  "env": {
    "KESHIER_PUBLIC_BASE_URL": "https://billing.example.com",
    "KESHIER_ADMIN_API_KEY": "env:KESHIER_ADMIN_API_KEY",
    "KESHIER_ENCRYPTION_KEY": "env:KESHIER_ENCRYPTION_KEY",
    "KESHIER_SUPERADMIN_EMAIL": "admin@example.com",
    "KESHIER_SUPERADMIN_PASSWORD": "env:KESHIER_SUPERADMIN_PASSWORD"
  }
}
```

!!! tip "Mounting `keshier-deploy.json` via `fileSecrets`"
    If you prefer configuring Superadmin credentials with `keshier-deploy.json`, add a `fileSecrets` section to `keshier.json` and point `KESHIER_DEPLOY_CONFIG` to `/run/secrets/keshier-deploy.json`. Konvey streams secret files over SSH `stdin` with `chmod 444` inside a `chmod 700` directory so Keshier's non-root container user (`keshier`) can read them safely.

!!! warning "Keep `keshier.json` out of Git"
    Add `keshier.json` to `.gitignore` and prefer `env:VAR_NAME` references instead of plaintext passwords.

---

## 3. Dry-Run and Deploy

Export your environment secrets in the shell (or CI) and run a dry-run first to inspect every command Konvey will execute:

```bash
konvey -c ./keshier.json --dry-run
```

Launch the interactive deployment TUI:

```bash
konvey -c ./keshier.json
```

Or run headlessly in CI/CD pipelines:

```bash
konvey -c ./keshier.json --ci
```

During deployment, Konvey automatically:

1. Runs SSH preflight checks (Docker, Compose, disk space, swap, ports).
2. Syncs the Git branch and builds/starts Keshier via `docker compose up -d --build`.
3. Configures Nginx for `billing.example.com` and blocks public access to `/actuator/prometheus`.
4. Waits for `GET /actuator/health/readiness` to return HTTP `200`, rolling back automatically if startup fails.

---

## 4. Day-2 Operations

Konvey includes built-in operational commands for your running Keshier instance:

```bash
# Check container & health status
konvey status -c ./keshier.json

# Follow live application logs
konvey logs -c ./keshier.json -f

# Roll back to the previous release
konvey rollback -c ./keshier.json

# Clean unused Docker images and build cache
konvey prune -c ./keshier.json --all
```

Once deployed, open **`https://billing.example.com/admin/`** to sign in to the [Admin Dashboard](admin-dashboard.md).
