# Painel Administrativo (Dashboard)

O Keshier já vem com um **Painel Administrativo** embutido e servido diretamente pelo Spring Boot em `/admin/` — mantendo o modelo de deploy **single-container**, sem precisar subir serviços extras.

Use o painel para gerenciar todo o catálogo de cobrança (contas de provedores, produtos, API keys, planos, entitlements e preços) e executar rotinas operacionais (buscar clientes, consultar assinaturas, inspecionar e reprocessar webhooks com falha e disparar reconciliação manual).

---

## 1. Configurando o Superadmin (`keshier-deploy.json`)

A forma recomendada de configurar o painel no deploy é através de um arquivo JSON apontado por `KESHIER_DEPLOY_CONFIG` (copie o template `keshier-deploy.example.json` da raiz do repositório):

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

Inicie o Keshier apontando para o arquivo:

```bash
KESHIER_DEPLOY_CONFIG=/etc/keshier/keshier-deploy.json
```

### Tratamento e Rotação de Senha

- **Texto puro ou hash BCrypt:** `superadmin.password` aceita tanto a senha em texto puro (hasheada automaticamente com **BCrypt** na inicialização) quanto um hash BCrypt já gerado (`$2a$` / `$2b$` / `$2y$`) para quem prefere nunca armazenar senhas em texto puro nos arquivos de deploy.
- **Suporte a arquivo de segredo:** `superadmin.password` também aceita o prefixo `file:/run/secrets/...`.
- **Rotação automática:** Ao alterar a senha no `keshier-deploy.json` e reiniciar o Keshier, o hash salvo no banco é atualizado e **todas as sessões anteriores do superadmin são invalidadas automaticamente**.
- **Desabilitado por padrão:** Se nem `KESHIER_DEPLOY_CONFIG` nem `KESHIER_SUPERADMIN_PASSWORD` forem informados (ou se `dashboard.enabled` for `false`), o login do painel permanece desabilitado.

!!! warning "Nunca faça commit do `keshier-deploy.json`"
    O arquivo `keshier-deploy.json` já está no `.gitignore`. Sempre injete-o no deploy via volume montado somente-leitura (`:ro`), Docker/Kubernetes Secrets ou gerenciador de segredos do seu CI/CD.

### Alternativa: Variáveis de Ambiente

Se preferir não montar um arquivo JSON, você pode configurar o superadmin diretamente via variáveis de ambiente:

```dotenv
KESHIER_DASHBOARD_ENABLED=true
KESHIER_DASHBOARD_SESSION_TTL_MINUTES=480
KESHIER_SUPERADMIN_EMAIL=admin@keshier.local
KESHIER_SUPERADMIN_PASSWORD=file:/run/secrets/keshier_superadmin_password
```

---

## 2. Modelo de Segurança

- **Sessões seguras para múltiplas réplicas:** O login cria um token opaco armazenado como hash SHA-256 no PostgreSQL (`admin_session`) e entregue via cookie `HttpOnly; SameSite=Lax` (`keshier_admin_session`, com flag `Secure` ativada automaticamente em HTTPS).
- **Proteção CSRF:** Requisições mutáveis (`POST`, `PATCH`, `DELETE`) autenticadas por cookie em `/v1/admin/**` exigem o header `X-Requested-With: KeshierDashboard` (enviado automaticamente pela interface).
- **Proteção contra força bruta:** Tentativas inválidas de login sofrem rate limit por IP e email (`429 Too Many Requests`).
- **Convivência com `KESHIER_ADMIN_API_KEY`:** Scripts de automação e pipelines de CI continuam podendo chamar `/v1/admin/**` com `Authorization: Bearer <KESHIER_ADMIN_API_KEY>` normalmente.

---

## 3. Como Utilizar o Painel

Acesse `https://seu-dominio-keshier/admin/` (ou `http://localhost:8080/admin/` localmente) e entre com o email e senha do Superadmin.

### Overview e Reconciliação Manual
- Acompanhe KPIs em tempo real: produtos e planos ativos, total de clientes canônicos, assinaturas vivas e saúde da fila de webhooks (falhos, pendentes e idade do evento pendente mais antigo).
- Clique em **Run Reconcile** para disparar uma reconciliação sob demanda (`POST /v1/admin/reconcile`) e visualizar o relatório imediatamente (`accountsChecked`, `subscriptionsScanned`, `divergencesCorrected`, `localOrphansDetected`).

### Contas de Provedores (Provider Accounts)
- Cadastre contas de gateways de pagamento (`stripe`, `paypal`, `pagseguro`) informando a referência simbólica `secretRef` (ex.: `STRIPE_MAIN`), nome de exibição e país.
- Edite dados ou ative/desative contas sem precisar executar SQL.

### Produtos, API Clients, Planos e Preços
1. **Crie um Produto** (ex.: `acme-app`) em **Products & Plans**.
2. Clique em **Manage catalog** no card do produto:
   - **Aba Plans & Prices:** Crie ou edite planos (`segment`, `billingModel`, `pastDueGraceDays` e JSON de `features` com flags/limites). Vincule preços por provedor (`providerPriceId`, `currency`, `interval`, `amountMinor`) e alterne o status ativo/inativo. Planos inativos continuam visíveis para gestão.
   - **Aba API Clients:** Gere novas chaves de API (`ksh_...`) para o backend do produto. A chave completa é exibida **uma única vez** em um modal com botão de cópia; revogue chaves antigas ou comprometidas com um clique.

### Clientes e Assinaturas
- **Customers:** Busque por email, nome ou ULID canônico. Abra o detalhe do cliente para inspecionar seus vínculos `customer_provider_ref` e o histórico completo de assinaturas.
- **Subscriptions:** Filtre assinaturas por produto e status (`active`, `trialing`, `past_due`, `paused`, `incomplete`, `canceled`, `expired`), conferindo valores, quantidade de assentos e datas de término do período.

### Webhooks
- Filtre eventos recebidos por status (`received`, `processed`, `failed`, `ignored`).
- Clique em **Inspect** para visualizar o payload JSON formatado (enquanto não expurgado pela política de retenção LGPD/GDPR) e a mensagem exata de `lastError`.
- Clique em **Retry** em qualquer evento `failed` ou `ignored` para zerar as tentativas e reenfileirá-lo imediatamente no `WebhookWorker`.

---

## 4. Testando Localmente

### Modo integrado (servidor único)
```bash
docker compose up -d
cp keshier-deploy.example.json keshier-deploy.json
KESHIER_DEPLOY_CONFIG=./keshier-deploy.json ./gradlew bootRun
```
Acesse **`http://localhost:8080/admin/`**.

### Modo desenvolvimento do frontend (Vite HMR)
Mantenha o `./gradlew bootRun` rodando em um terminal e suba o servidor Vue em outro:
```bash
cd dashboard
npm install
npm run dev
```
Acesse **`http://localhost:5173/admin/`** (o Vite faz proxy automático de `/v1/admin` para `http://localhost:8080`).
