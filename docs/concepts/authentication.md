# Authentication

Every product integrating with Keshier authenticates to the `/v1` API using a **Bearer API Key**.

---

## How API Keys Work

API clients are stored in the `api_client` table and belong to a single **product**. For security, Keshier never stores plaintext keys — only:

- `key_prefix` — a short non-secret prefix (e.g., `ksh_live`) for auditing and identification.
- `key_hash` — the **SHA-256 hex digest** of the raw API key.

Send the raw key in the `Authorization` header on every `/v1` request:

```http
Authorization: Bearer ksh_live_your_secret_key_here
```

---

## Product Isolation

Because Keshier is a **multi-product** service with a **shared global customer directory**, strict product isolation is enforced on every request:

- Each API key is bound to one `product_id`.
- Calling `/v1/products/{product}/...` with a `{product}` key that does **not** belong to the authenticated API client immediately returns **`403 Forbidden`**.
- Queries for `subscriptions` and `entitlements` are always scoped to the authenticated product — Product A can never inspect or modify subscriptions belonging to Product B, even when both products share the same customer ULID.

| Surface | Authentication Mechanism | Scope |
| :--- | :--- | :--- |
| `/v1/admin/**` | `Authorization: Bearer <KESHIER_ADMIN_API_KEY>` (`ROLE_ADMIN`) | Catalog & API client management (disabled unless `KESHIER_ADMIN_API_KEY` is set) |
| `/v1/customers/**` | `Authorization: Bearer <api_key>` (`ROLE_PRODUCT`) | Global customer profile (email, name, tax ID, country) |
| `/v1/products/{product}/**` | `Authorization: Bearer <api_key>` (`ROLE_PRODUCT`) | Strictly scoped to the API client's own `{product}` |
| `/webhooks/{provider}/{account}` | Provider cryptographic signature (e.g., `Stripe-Signature`) | Public endpoint validated against the raw request body |
| `/actuator/**` | Internal / infrastructure network | Health probes and Prometheus metrics |

---

## Generating and Rotating API Keys

Because a product can have **multiple active API keys**, you can rotate keys with zero downtime via the Admin API:

1. Issue a new API key (returned **once** in the response; only its SHA-256 hash is stored):

    ```bash
    curl -s -X POST https://billing.example.com/v1/admin/products/acme-app/api-clients \
      -H "Authorization: Bearer $KESHIER_ADMIN_API_KEY" \
      -H "Content-Type: application/json" \
      -d '{"name": "Acme Backend (2026-Q4)"}' | jq
    ```

2. Deploy the new `apiKey` to your product's secret manager.
3. Revoke the previous client by ID:

    ```bash
    curl -s -X DELETE https://billing.example.com/v1/admin/products/acme-app/api-clients/<OLD_CLIENT_ID> \
      -H "Authorization: Bearer $KESHIER_ADMIN_API_KEY"
    ```

!!! tip "Pluggable security layer"
    API key validation is isolated inside the `security` package (`ApiKeyAuth` and `SecurityConfig`). If your organization later adopts signed JWTs or platform-issued tokens, the authentication mechanism can be swapped without modifying domain services.
