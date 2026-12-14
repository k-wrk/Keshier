# Contributing to Keshier

Thank you for your interest in contributing to **Keshier**! We welcome bug reports, documentation improvements, new payment provider adapters, and feature pull requests.

## Prerequisites

- **Java 25** (JDK)
- **Docker** (used for local PostgreSQL and Testcontainers integration tests)
- *(Optional)* Python 3 + `pip install zensical` for previewing documentation locally

## Local Development Setup

```bash
git clone https://github.com/k-wrk/Keshier.git
cd Keshier
docker compose up -d
cp .env.example .env
./gradlew bootRun
```

Run the full test suite (unit, WireMock, and PostgreSQL Testcontainers):

```bash
./gradlew check
```

Preview the documentation site locally:

```bash
pip install zensical
zensical serve
```

## Architecture Guidelines

- **Keep the domain provider-neutral:** never import payment provider SDKs outside `com.keshier.providers.<name>`.
- **Use Flyway migrations:** all database schema changes must be added as new versioned migrations (`V2__...`, `V3__...`) under `src/main/resources/db/migration/`. Never modify an already-released migration.
- **Stay cloud-portable:** rely on standard PostgreSQL and environment-based configuration — avoid cloud-specific SDKs or managed brokers.
- **Write tests:** every new endpoint, domain rule, or provider adapter should include unit or Testcontainers/WireMock tests.

## Pull Request Process

1. Fork the repository and create a feature branch from `main` (e.g., `feat/paypal-provider` or `fix/webhook-retry`).
2. Follow [Conventional Commits](https://www.conventionalcommits.org/) (`feat:`, `fix:`, `docs:`, `refactor:`, `test:`).
3. Ensure `./gradlew check` passes cleanly.
4. Update the relevant documentation under `docs/` if you change APIs, configuration, or behavior.
5. Open a Pull Request describing the motivation and changes.

## License

By contributing to Keshier, you agree that your contributions will be licensed under the [Apache License 2.0](LICENSE).
