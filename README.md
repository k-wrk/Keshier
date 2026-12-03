<p align="center">
  <img src="docs/assets/keshier-mascot.png" alt="Keshier Mascot" width="140" />
</p>

# Keshier

Multi-product, multi-provider billing and subscription service, decoupled from your applications.

Products integrating with Keshier never talk directly to Stripe, PayPal, or PagSeguro — they talk only to Keshier.

- **Stack:** Kotlin + Spring Boot 4 (Java 25), PostgreSQL, Flyway, Spring Data JDBC, Vue 3 + Vite (built-in `/admin/` dashboard)
- **Deployment:** Single Docker container + managed PostgreSQL, with zero cloud lock-in
- **Status:** **MVP + Admin Dashboard implemented** (`/v1` API, `/v1/admin/**`, built-in `/admin/` dashboard with `keshier-deploy.json` Superadmin auth, API Key auth, `Idempotency-Key`, Stripe adapter, inbound webhook worker, entitlements, reconciliation, Prometheus metrics, OpenAPI 3 / Swagger UI)
- **Live Documentation:** [English](https://k-wrk.github.io/Keshier/) · [Português (BR)](https://k-wrk.github.io/Keshier/pt/) · [Español](https://k-wrk.github.io/Keshier/es/)
- **License:** [Apache License 2.0](LICENSE)

## Documentation

| Section | Guide |
| --- | --- |
| **Getting Started** | [Introduction](docs/getting-started/introduction.md) · [Quickstart](docs/getting-started/quickstart.md) · [Configuration](docs/getting-started/configuration.md) |
| **Core Concepts** | [Authentication](docs/concepts/authentication.md) · [Customers & ULID](docs/concepts/customers.md) · [Catalog](docs/concepts/catalog.md) · [Subscriptions & Entitlements](docs/concepts/subscriptions-entitlements.md) |
| **Guides** | [Admin Dashboard](docs/guides/admin-dashboard.md) · [Deploy with Docker](docs/guides/docker-deployment.md) · [Deploy with Konvey](docs/guides/konvey-deployment.md) · [Stripe + Keshier Setup](docs/guides/stripe.md) · [Checkout Integration](docs/guides/checkout-flow.md) · [Webhooks & Reconciliation](docs/guides/webhooks-reconciliation.md) · [Payment Providers & Roadmap](docs/guides/custom-providers.md) |
| **API Reference** | [Conventions & Errors](docs/api/overview.md) · [Endpoints](docs/api/endpoints.md) |
| **Architecture** | [Production Deployment](docs/architecture/deployment.md) · [Data Model](docs/architecture/data-model.md) · [Decisions (ADRs)](docs/architecture/decisions.md) |

## Contributing

Contributions are welcome! See [CONTRIBUTING.md](CONTRIBUTING.md).
