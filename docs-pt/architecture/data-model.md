# Modelo de Dados

O esquema PostgreSQL do Keshier (`V1__init.sql`) utiliza recursos padrão de SQL (`text` + restrições `CHECK` em vez de `ENUM`s do Postgres para migrações mais suaves, `bigint` em unidades menores para valores monetários e índices únicos parciais para invariantes de domínio).

---

## Diagrama Entidade-Relacionamento

![Diagrama Entidade-Relacionamento do Keshier](../assets/diagrams/data-model-er.svg)

---

## Arquitetura de Pacotes

| Pacote | Responsabilidade |
| :--- | :--- |
| `catalog` | Produtos, planos, preços e contas de provedores |
| `customers` | Diretório global de clientes (ULID + e-mail) e referências de clientes nos provedores |
| `subscriptions` | Espelho de assinaturas, sincronização por snapshot e agregação de permissões |
| `checkout` | Orquestração de sessões de checkout hospedado |
| `providers` | Interface `BillingProvider`, `ProviderRegistry` e adaptadores (`stripe`, ...) |
| `ingest` | Controller de webhooks recebidos, verificação de assinatura, repositório de fila e worker |
| `reconcile` | Job agendado de reconciliação contra contas de provedores ativas |
| `security` | Filtro de autenticação por chave de API e `ProductAccessGuard` |
| `common` | Propriedades compartilhadas, `SecretResolver` e tratamento de exceções RFC 9457 |

Regra de dependência: os pacotes de domínio nunca importam adaptadores concretos de provedores. O domínio define `BillingProvider`; os adaptadores a implementam.

---

## Referência de Tabelas

Todas as tabelas incluem `created_at`; tabelas mutáveis também incluem `updated_at`.

| Tabela | Colunas-Chave | Restrições e Índices |
| :--- | :--- | :--- |
| `product` | `id` (uuid), `key`, `name`, `active` | `UNIQUE (key)` |
| `provider_account` | `id` (uuid), `provider`, `key`, `display_name`, `country`, `secret_ref`, `active` | `UNIQUE (provider, key)`; `CHECK (provider IN (...))` |
| `plan` | `id` (uuid), `product_id`, `key`, `name`, `segment`, `billing_model`, `group_key?`, `features` (jsonb), `past_due_grace_days`, `active` | `UNIQUE (product_id, key)` |
| `plan_price` | `id` (uuid), `plan_id`, `provider_account_id`, `provider_price_id`, `currency`, `interval`, `interval_count`, `amount_minor`, `active` | `UNIQUE (provider_account_id, provider_price_id)` |
| `api_client` | `id` (uuid), `product_id`, `name`, `key_prefix`, `key_hash`, `active` | `UNIQUE (key_hash)` (SHA-256 hex) |
| `customer` | `id` (**ULID, 26 chars**), `email`, `name?`, `tax_id?`, `country?` | `UNIQUE (email)` (minúsculas); formato ULID validado |
| `customer_provider_ref` | `customer_id`, `provider_account_id`, `provider_customer_id` | `PK (customer_id, provider_account_id)`; `UNIQUE (provider_account_id, provider_customer_id)` |
| `subscription` | `id` (uuid), `customer_id`, `plan_id`, `plan_price_id`, `provider_account_id`, `provider_ref`, `status`, `quantity`, `collection_method`, `current_period_start/end`, `trial_end`, `cancel_at_period_end`, `canceled_at`, `ended_at`, `source_event_at` | `UNIQUE (provider_account_id, provider_ref)`; índice único parcial em `(customer_id, plan_id)` para status vigentes |
| `webhook_event` | `id` (bigint), `provider_account_id`, `event_id`, `event_type`, `kind`, `resource_ref?`, `payload` (jsonb), `provider_created_at`, `status`, `attempts`, `next_attempt_at`, `last_error`, `received_at`, `processed_at` | `UNIQUE (provider_account_id, event_id)`; índice parcial em `status = 'received'` |

---

## Integridade e Privacidade (LGPD / GDPR)

| Garantia | Mecanismo |
| :--- | :--- |
| Sem processamento duplicado de webhooks | `UNIQUE (provider_account_id, event_id)` |
| Sem assinaturas espelhadas duplicadas | `UNIQUE (provider_account_id, provider_ref)` |
| Sem assinatura vigente duplicada para o mesmo plano | Índice único parcial em `(customer_id, plan_id)` |
| Cliente global único por e-mail | `UNIQUE (email)` (minúsculas) |
| Webhooks atrasados não podem regredir o estado | `snapshot.providerUpdatedAt >= subscription.source_event_at` |

O Keshier armazena apenas dados pessoais mínimos (e-mail, nome e documento fiscal opcionais). O JSON bruto de `webhook_event.payload` deve ser expurgado após uma janela de retenção (por exemplo, 30–90 dias), preservando os metadados de auditoria.
