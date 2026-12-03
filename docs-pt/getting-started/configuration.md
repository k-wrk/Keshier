# Configuração

O Keshier segue a metodologia twelve-factor: **toda a configuração em tempo de execução é fornecida via variáveis de ambiente** (ou arquivos de segredos montados), com padrões adequados para desenvolvimento local em `application.yml`.

---

## Variáveis de Ambiente

| Variável | Padrão | Descrição |
| :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | `local` | Perfil ativo do Spring (`local`, `staging`, `production`). Ativar `production` alterna os logs do console para JSON estruturado (formato `logstash`). |
| `KESHIER_DB_URL` | `jdbc:postgresql://localhost:5432/keshier` | URL de conexão JDBC para o PostgreSQL. |
| `KESHIER_DB_USER` | `keshier` | Usuário do PostgreSQL. |
| `KESHIER_DB_PASSWORD` | `keshier_local_password` | Senha do PostgreSQL. |
| `KESHIER_SECRETS_PREFIX` | `KESHIER_SECRET_` | Prefixo usado pelo `EnvSecretResolver` para localizar segredos de provedores. |
| `KESHIER_ADMIN_API_KEY` | *(vazio — desabilitado)* | Chave Bearer mestra para `/v1/admin/**` (suporta `file:/path` para segredos montados). Deixe vazio para desabilitar acesso admin via Bearer. |
| `KESHIER_DEPLOY_CONFIG` | *(vazio)* | Caminho para o arquivo `keshier-deploy.json` que configura o painel `/admin/` e as credenciais do Superadmin (suporta `file:/path`). Veja [Painel Administrativo](../guides/admin-dashboard.md). |
| `KESHIER_DASHBOARD_ENABLED` | *(automático)* | Habilita ou desabilita o login em `/admin/`. Padrão `true` quando credenciais de Superadmin são fornecidas. |
| `KESHIER_DASHBOARD_SESSION_TTL_MINUTES` | `480` | Tempo de vida da sessão do painel em minutos (padrão: 8 horas; faixa `5` a `43200`). |
| `KESHIER_SUPERADMIN_EMAIL` | *(vazio)* | Email do Superadmin via variável de ambiente quando não usar `keshier-deploy.json`. |
| `KESHIER_SUPERADMIN_PASSWORD` | *(vazio)* | Senha do Superadmin (texto puro, hash BCrypt ou `file:/path`) quando não usar `keshier-deploy.json`. |
| `KESHIER_PUBLIC_BASE_URL` | `http://localhost:8080` | URL base pública do serviço Keshier (por exemplo, `https://billing.example.com`). |
| `KESHIER_WORKER_ENABLED` | `true` | Habilita ou desabilita o worker de processamento de webhooks em segundo plano. |
| `KESHIER_RECONCILE_CRON` | `0 0 4 * * *` | Expressão cron do Spring para o job agendado de reconciliação (padrão: 04:00 diariamente). |
| `KESHIER_RETENTION_ENABLED` | `true` | Habilita a limpeza agendada (LGPD/GDPR) de JSONs antigos em `webhook_event.payload` e chaves de idempotência expiradas. |
| `KESHIER_WEBHOOK_PAYLOAD_RETENTION_DAYS` | `60` | Dias de retenção do `webhook_event.payload` bruto após o processamento antes de defini-lo como `NULL`. |
| `KESHIER_RETENTION_CRON` | `0 30 3 * * *` | Expressão cron para o job de expurgo de retenção (padrão: 03:30 diariamente). |
| `KESHIER_IDEMPOTENCY_TTL_HOURS` | `24` | Horas de cache para respostas de `Idempotency-Key` antes da expiração. |

---

## Resolução de Segredos de Provedores

O Keshier **nunca armazena credenciais de provedores no banco de dados nem no Git**. Em vez disso, cada registro em `provider_account` armazena apenas uma referência simbólica em `secret_ref` (por exemplo, `STRIPE_MAIN`).

Em tempo de execução, o `EnvSecretResolver` resolve os segredos usando o padrão:

```text
{KESHIER_SECRETS_PREFIX}{NORMALIZED_SECRET_REF}_{SUFFIX}
```

Quaisquer caracteres não alfanuméricos em `secret_ref` são normalizados para sublinhados (`_`) e convertidos para maiúsculas.

### Exemplo para `secret_ref = "STRIPE_MAIN"`

| Segredo Necessário | Sufixo | Variável de Ambiente Resolvida |
| :--- | :--- | :--- |
| Chave de API do Stripe | `API_KEY` | `KESHIER_SECRET_STRIPE_MAIN_API_KEY` |
| Segredo de assinatura de webhook do Stripe | `WEBHOOK_SECRET` | `KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET` |

### Arquivos de Segredos Montados (prefixo `file:`)

Se sua plataforma monta segredos como arquivos (como Docker Secrets, Kubernetes Secrets ou Vault Agent), adicione o prefixo `file:` ao valor e o Keshier lerá e removerá espaços extras do conteúdo do arquivo automaticamente:

```dotenv
KESHIER_SECRET_STRIPE_MAIN_API_KEY=file:/run/secrets/stripe_main_api_key
KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=file:/run/secrets/stripe_main_webhook_secret
```

!!! warning "Nunca misture credenciais de teste e produção"
    Mantenha sempre as chaves de teste do Stripe (`sk_test_...`, `whsec_...`) estritamente isoladas nos ambientes `local` e `staging`. Nunca carregue chaves de produção e de teste na mesma instância do Keshier.

---

## Ambientes

| Ambiente | Banco de Dados | Provedores | Logging |
| :--- | :--- | :--- | :--- |
| `local` | PostgreSQL via Docker Compose (Testcontainers para testes) | Modo teste/sandbox do provedor + Stripe CLI | Console legível por humanos |
| `staging` | PostgreSQL dedicado de staging | Modo teste/sandbox do provedor | Estruturado ou console |
| `production` | PostgreSQL gerenciado com backups automáticos e PITR | Contas de produção ativas | JSON (`logstash`) para `stdout` |

---

## Observabilidade e Endpoints de Saúde

O Keshier expõe endpoints do Spring Boot Actuator prontos para uso:

| Endpoint | Finalidade |
| :--- | :--- |
| `GET /actuator/health` | Verificação geral de saúde do serviço. |
| `GET /actuator/health/liveness` | Sonda de liveness para Kubernetes / orquestrador de contêineres. |
| `GET /actuator/health/readiness` | Sonda de readiness (verifica a conectividade com o banco de dados). |
| `GET /actuator/prometheus` | Métricas no formato Prometheus (JVM, HTTP, pool de banco de dados). |

!!! tip "Migrações de Banco de Dados"
    O Flyway vem habilitado por padrão (`spring.flyway.validate-on-migrate: true`) e executa automaticamente as migrações localizadas em `classpath:db/migration` quando o Keshier inicia.
