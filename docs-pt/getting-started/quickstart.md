# Início Rápido

Coloque o Keshier para rodar localmente em menos de 5 minutos com **Docker Compose** e **Gradle**, cadastre um produto e um plano de exemplo e faça suas primeiras chamadas autenticadas à API.

---

## Pré-requisitos

- **Java 25** (JDK)
- **Docker** e **Docker Compose** (para o PostgreSQL 17)
- *(Opcional)* **Stripe CLI** caso queira testar checkout real e webhooks localmente

---

## 1. Clone o repositório e inicie o PostgreSQL

```bash
git clone https://github.com/k-wrk/Keshier.git
cd Keshier
docker compose up -d
```

Isso inicia uma instância local do PostgreSQL 17 na porta `5432` com o banco `keshier`, usuário `keshier` e senha `keshier_local_password`.

---

## 2. Configure as Variáveis de Ambiente

Copie o arquivo de exemplo de variáveis de ambiente:

```bash
cp .env.example .env
```

Para desenvolvimento local, os valores padrão em `.env.example` já apontam para sua instância do PostgreSQL no Docker Compose:

```dotenv
SPRING_PROFILES_ACTIVE=local
KESHIER_DB_URL=jdbc:postgresql://localhost:5432/keshier
KESHIER_DB_USER=keshier
KESHIER_DB_PASSWORD=keshier_local_password
KESHIER_SECRETS_PREFIX=KESHIER_SECRET_
KESHIER_PUBLIC_BASE_URL=http://localhost:8080
KESHIER_WORKER_ENABLED=true
KESHIER_RECONCILE_CRON=0 0 4 * * *
KESHIER_ADMIN_API_KEY=ksh_admin_local_dev_key
```

!!! tip "Testando com o Stripe localmente"
    Se quiser criar checkouts de teste reais no Stripe, adicione suas chaves do modo de teste ao `.env`:
    ```dotenv
    KESHIER_SECRET_STRIPE_MAIN_API_KEY=sk_test_...
    KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=whsec_...
    ```

---

## 3. Inicie o Keshier

Execute a aplicação usando o wrapper do Gradle. O Flyway aplica automaticamente todas as migrações de banco de dados na inicialização:

```bash
./gradlew bootRun
```

Verifique se o serviço está saudável:

```bash
curl http://localhost:8080/actuator/health
```

```json
{"status":"UP"}
```

---

## 4. Cadastre um Produto, Chave de API e Plano de Exemplo

!!! tip "Use o Painel Administrativo embutido (`/admin/`)"
    Você pode fazer toda essa configuração visualmente copiando `keshier-deploy.example.json` para `keshier-deploy.json`, iniciando o Keshier com `KESHIER_DEPLOY_CONFIG=./keshier-deploy.json ./gradlew bootRun` e abrindo **`http://localhost:8080/admin/`** (veja o [Guia do Painel Administrativo](../guides/admin-dashboard.md)).

Ou inicialize pela Admin API com `KESHIER_ADMIN_API_KEY` (padrão `ksh_admin_local_dev_key`):

```bash
export ADMIN_KEY="ksh_admin_local_dev_key"

# 1. Registrar uma conta de provedor Stripe
curl -s -X POST http://localhost:8080/v1/admin/provider-accounts \
  -H "Authorization: Bearer $ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{
    "provider": "stripe",
    "key": "main",
    "displayName": "Stripe Main (Test)",
    "country": "US",
    "secretRef": "STRIPE_MAIN"
  }' | jq

# 2. Criar um produto
curl -s -X POST http://localhost:8080/v1/admin/products \
  -H "Authorization: Bearer $ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{"key": "acme-app", "name": "Acme App"}' | jq

# 3. Emitir uma chave de API do produto (retornada apenas uma vez)
export API_KEY=$(curl -s -X POST http://localhost:8080/v1/admin/products/acme-app/api-clients \
  -H "Authorization: Bearer $ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{"name": "Local Dev Client"}' | jq -r .apiKey)

# 4. Criar um plano com feature flags e limites
curl -s -X POST http://localhost:8080/v1/admin/products/acme-app/plans \
  -H "Authorization: Bearer $ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{
    "key": "pro",
    "name": "Pro Plan",
    "segment": "B2C",
    "billingModel": "flat",
    "features": {
      "flags": { "export_hd": true },
      "limits": { "extra_projects": { "value": 10, "merge": "sum" } }
    },
    "pastDueGraceDays": 7
  }' | jq

# 5. Vincular um Price ID do Stripe (price_... do seu painel de testes do Stripe)
curl -s -X POST http://localhost:8080/v1/admin/products/acme-app/plans/pro/prices \
  -H "Authorization: Bearer $ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{
    "provider": "stripe",
    "providerAccountKey": "main",
    "providerPriceId": "price_1234567890",
    "currency": "USD",
    "interval": "month",
    "intervalCount": 1,
    "amountMinor": 1990
  }' | jq
```

---

## 5. Faça suas Primeiras Chamadas à API

### Listar planos ativos

```bash
curl -s http://localhost:8080/v1/products/acme-app/plans \
  -H "Authorization: Bearer $API_KEY" | jq
```

### Criar (ou recuperar) um cliente

```bash
curl -s -X POST http://localhost:8080/v1/customers \
  -H "Authorization: Bearer $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"email": "jane@example.com", "name": "Jane Doe"}' | jq
```

O Keshier retorna um **ULID** globalmente único (`id`). Salve esse ULID no registro do seu usuário e utilize-o em todas as chamadas subsequentes.

### Consultar permissões (entitlements)

```bash
curl -s http://localhost:8080/v1/products/acme-app/customers/<ULID>/entitlements \
  -H "Authorization: Bearer $API_KEY" | jq
```

```json
{
  "customerId": "01J9ZQ3X8K4M2N7P5R6T0VWXYZ",
  "hasAccess": false,
  "validUntil": null,
  "subscriptions": [],
  "features": {
    "flags": {},
    "limits": {}
  }
}
```

---

## 6. Execute a Suíte de Testes

O Keshier inclui testes unitários, testes de provedor com WireMock e testes completos de integração com PostgreSQL via Testcontainers:

```bash
./gradlew check
```

---

## Próximos Passos

- Gerencie produtos, planos, API keys, webhooks e reconciliação visualmente no [Guia do Painel Administrativo](../guides/admin-dashboard.md).
- Aprenda a integrar o checkout hospedado e lidar com `successUrl` no [Guia de Integração de Checkout](../guides/checkout-flow.md).
- Conecte webhooks do Stripe localmente com o [Guia de Configuração do Stripe](../guides/stripe.md).
