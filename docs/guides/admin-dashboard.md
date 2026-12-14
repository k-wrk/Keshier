# Admin Dashboard

Keshier ships with a built-in **Admin Dashboard** served directly by the Spring Boot application at `/admin/` — keeping the **single-container** deployment model with zero extra services.

Use it to manage your billing catalog (provider accounts, products, API keys, plans, entitlements, and prices) and run daily operations (search customers, inspect subscriptions, debug and retry failed webhooks, and trigger manual reconciliation).

---

## 1. Configuring Superadmin Access (`keshier-deploy.json`)

The recommended way to configure the dashboard in deployment is via a JSON file referenced by `KESHIER_DEPLOY_CONFIG` (copy `keshier-deploy.example.json` from the repository root):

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

Start Keshier pointing to the file:

```bash
KESHIER_DEPLOY_CONFIG=/etc/keshier/keshier-deploy.json
```

### Password Handling & Rotation

- **Plaintext or pre-hashed BCrypt:** `superadmin.password` accepts either a plaintext password (automatically hashed with **BCrypt** on startup) or an existing BCrypt hash (`$2a$` / `$2b$` / `$2y$`) if you prefer never storing plaintext passwords in deploy files.
- **Secret file indirection:** `superadmin.password` also supports the `file:/run/secrets/...` prefix.
- **Automatic rotation:** Updating the password in `keshier-deploy.json` and restarting Keshier updates the stored hash and **automatically invalidates all previous sessions** for the superadmin.
- **Disabled by default:** If neither `KESHIER_DEPLOY_CONFIG` nor `KESHIER_SUPERADMIN_PASSWORD` is configured (or `dashboard.enabled` is `false`), dashboard login stays disabled.

!!! warning "Never commit `keshier-deploy.json`"
    `keshier-deploy.json` is listed in `.gitignore`. Always inject it at deploy time via mounted read-only volumes, Docker/Kubernetes secrets, or your CI/CD secret store.

### Alternative: Environment Variables

If you prefer not to mount a JSON file, you can configure the superadmin directly with environment variables:

```dotenv
KESHIER_DASHBOARD_ENABLED=true
KESHIER_DASHBOARD_SESSION_TTL_MINUTES=480
KESHIER_SUPERADMIN_EMAIL=admin@keshier.local
KESHIER_SUPERADMIN_PASSWORD=file:/run/secrets/keshier_superadmin_password
```

---

## 2. Security Model

- **Multi-replica safe sessions:** Signing in creates an opaque session token stored as a SHA-256 hash in PostgreSQL (`admin_session`) and delivered via an `HttpOnly; SameSite=Lax` cookie (`keshier_admin_session`, with `Secure` automatically enabled over HTTPS).
- **CSRF protection:** Cookie-authenticated mutating requests (`POST`, `PATCH`, `DELETE`) on `/v1/admin/**` require the `X-Requested-With: KeshierDashboard` header (sent automatically by the dashboard UI).
- **Brute-force protection:** Failed login attempts are rate-limited per IP and email (`429 Too Many Requests`).
- **Coexistence with `KESHIER_ADMIN_API_KEY`:** Automation scripts and CI pipelines can continue calling `/v1/admin/**` using `Authorization: Bearer <KESHIER_ADMIN_API_KEY>` independently of dashboard sessions.

---

## 3. Using the Dashboard

Open `https://your-keshier-host/admin/` (or `http://localhost:8080/admin/` locally) and sign in with the Superadmin email and password.

### Overview & Manual Reconciliation
- View live KPIs across all products: active products and plans, canonical customers, live subscriptions, and webhook queue health (failed count, pending count, and oldest pending event age).
- Click **Run Reconcile** to execute an on-demand reconciliation cycle (`POST /v1/admin/reconcile`) and immediately inspect the report (`accountsChecked`, `subscriptionsScanned`, `divergencesCorrected`, `localOrphansDetected`).

### Provider Accounts
- Register payment gateway accounts (`stripe`, `paypal`, `pagseguro`) with their symbolic `secretRef` (e.g., `STRIPE_MAIN`), display name, and country.
- Edit display metadata or toggle an account active/inactive without touching the database.

### Products, API Clients, Plans & Prices
1. **Create a Product** (e.g., `acme-app`) under **Products & Plans**.
2. Open **Manage catalog** on the product card:
   - **Plans & Prices tab:** Create or edit plans (`segment`, `billingModel`, `pastDueGraceDays`, and `features` JSON for flags/limits). Attach provider prices (`providerPriceId`, `currency`, `interval`, `amountMinor`) and toggle active/inactive status. Inactive plans remain visible so you can manage or re-enable them.
   - **API Clients tab:** Issue new product API keys (`ksh_...`). The raw key is displayed **only once** in a confirmation modal with a copy button; revoke compromised or unused keys at any time.

### Customers & Subscriptions
- **Customers:** Search by email, name, or canonical ULID. Click any customer to inspect their linked `customer_provider_ref` records and full subscription history.
- **Subscriptions:** Filter synced subscriptions by product and status (`active`, `trialing`, `past_due`, `paused`, `incomplete`, `canceled`, `expired`), inspect billing amounts, seat quantities, and period end dates.

### Webhooks
- Filter inbound provider events by status (`received`, `processed`, `failed`, `ignored`).
- Click **Inspect** to view the formatted raw JSON payload (until purged by the LGPD/GDPR retention policy) and the exact `lastError` message.
- Click **Retry** on any `failed` or `ignored` event to reset its attempts and requeue it for the background `WebhookWorker`.

---

## 4. Running Locally

### Single-server mode (embedded build)
```bash
docker compose up -d
cp keshier-deploy.example.json keshier-deploy.json
KESHIER_DEPLOY_CONFIG=./keshier-deploy.json ./gradlew bootRun
```
Open **`http://localhost:8080/admin/`**.

### Frontend development mode (Vite HMR)
Keep `./gradlew bootRun` running in one terminal, then start the Vue dev server in another:
```bash
cd dashboard
npm install
npm run dev
```
Open **`http://localhost:5173/admin/`** (Vite proxies `/v1/admin` to `http://localhost:8080` automatically).
