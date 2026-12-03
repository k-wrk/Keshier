# Configuração do Stripe + Keshier

Este guia passo a passo mostra como conectar o **Stripe** ao **Keshier** — desde a criação de produtos e webhooks no painel do Stripe até a execução de um checkout de teste completo e a entrada em produção.

---

## Como as Responsabilidades São Divididas

| Componente | Responsabilidade |
| :--- | :--- |
| **Seu Produto** | Exibe os planos, chama a API `/v1` do Keshier pelo backend, redireciona usuários para a URL de checkout e consulta `GET /entitlements`. **Nunca** importa o SDK do Stripe, armazena chaves do Stripe ou recebe webhooks do Stripe. |
| **Keshier** | Mapeia planos/preços para o Stripe, cria Clientes e Sessões de Checkout no Stripe, valida `Stripe-Signature`, espelha assinaturas e calcula permissões. |
| **Stripe** | Hospeda o **Stripe Checkout** (escopo PCI), armazena métodos de pagamento, executa cobranças recorrentes e **Smart Retries**, e envia webhooks assinados para o Keshier. |

---

## Passo 1: Configurar o Painel do Stripe

No **Stripe Dashboard** (use o **Modo de teste** para `local`/`staging` e o **Modo de produção** para `production`):

### 1.1 Criar Produtos e Preços Recorrentes

1. Acesse **Product catalog → Add product**.
2. Crie seu produto e adicione um ou mais preços **recorrentes** (por exemplo, *Pro Monthly — USD \$19.90* e *Pro Yearly — USD \$199.00*).
3. Copie cada **Price ID** gerado (`price_...`) — você vai mapeá-los na tabela `plan_price` do Keshier.

### 1.2 Obter sua Chave Secreta de API do Stripe

1. Acesse **Developers → API keys**.
2. Copie a **Secret key** (`sk_test_...` para testes ou `sk_live_...` para produção).

### 1.3 Criar o Endpoint de Webhook

1. Acesse **Developers → Webhooks → Add endpoint**.
2. Defina a **Endpoint URL** como:

    ```text
    https://billing.yourdomain.com/webhooks/stripe/main
    ```

    *(O formato do caminho é `/webhooks/{provider}/{account}`, correspondendo a `provider_account.provider` e `provider_account.key`.)*

3. Selecione estes **6 eventos**:
   - `checkout.session.completed`
   - `customer.subscription.created`
   - `customer.subscription.updated`
   - `customer.subscription.deleted`
   - `invoice.paid`
   - `invoice.payment_failed`

4. Clique em **Add endpoint** e copie o **Signing secret** (`whsec_...`).

!!! tip "Habilite Smart Retries e E-mails de Pagamento Falho"
    Em **Settings → Billing → Subscriptions and emails**, habilite **Smart Retries** e os e-mails ao cliente para falhas de pagamento. Como o Keshier não constrói um portal de cobrança próprio, os links hospedados de fatura/pagamento do Stripe permitem que os clientes atualizem cartões vencidos sem esforço.

---

## Passo 2: Configurar os Segredos do Stripe e do Admin no Keshier

O Keshier resolve segredos de provedores usando `provider_account.secret_ref` (ex.: `STRIPE_MAIN`) via `EnvSecretResolver`, e protege `/v1/admin/**` com `KESHIER_ADMIN_API_KEY`.

Defina as variáveis necessárias no seu `.env`, ambiente do contêiner ou gerenciador de segredos:

=== "Variáveis de Ambiente"

    ```dotenv
    KESHIER_ADMIN_API_KEY=ksh_admin_change_me
    KESHIER_SECRETS_PREFIX=KESHIER_SECRET_
    KESHIER_SECRET_STRIPE_MAIN_API_KEY=sk_test_...
    KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=whsec_...
    ```

=== "Arquivos de Segredos no Docker / Kubernetes"

    ```dotenv
    KESHIER_ADMIN_API_KEY=file:/run/secrets/keshier_admin_api_key
    KESHIER_SECRETS_PREFIX=KESHIER_SECRET_
    KESHIER_SECRET_STRIPE_MAIN_API_KEY=file:/run/secrets/stripe_main_api_key
    KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=file:/run/secrets/stripe_main_webhook_secret
    ```

!!! warning "Nunca misture chaves de teste e de produção"
    Mantenha `sk_test_...` estritamente em `local`/`staging` e `sk_live_...` estritamente em `production`.

---

## Passo 3: Registrar Conta, Plano e Preço

Você pode cadastrar sua conta do Stripe, produto, API key, plano e o `price_...` visualmente no **[Painel Administrativo](admin-dashboard.md)** (`/admin/`) ou automatizar tudo pela Admin API (`cURL`) — **sem precisar de acesso direto ao banco de dados**:

=== "Painel Administrativo (/admin/)"

    Abra `http://localhost:8080/admin/` (ou `https://billing.yourdomain.com/admin/`) e entre com as credenciais de Superadmin definidas no `keshier-deploy.json`:

    1. **Cadastre a conta do provedor Stripe:**
       - Acesse **Provider Accounts → New Provider Account**.
       - Preencha **Provider** como `stripe`, **Account Key** como `main`, **Display Name** como `Stripe Main`, **Secret Ref** como `STRIPE_MAIN` e **Country** como `BR` (ou `US`), e clique em **Save**.
    2. **Crie seu produto:**
       - Acesse **Products & Plans → New Product**.
       - Informe **Product Key** `acme-app` e **Display Name** `Acme App`, e clique em **Create Product**.
    3. **Gere uma API Key para o produto:**
       - Clique em **Manage catalog** no card do produto `Acme App` e abra a aba **API Clients**.
       - Clique em **Issue API Key**, dê um nome (ex.: `Acme Backend`) e clique em **Generate Key**.
       - Copie a chave `ksh_...` exibida no modal (ela aparece **uma única vez**) e salve no gerenciador de segredos do seu produto.
    4. **Crie o plano e seus entitlements:**
       - Volte para a aba **Plans & Prices** e clique em **New Plan**.
       - Preencha **Plan Key** `pro`, **Plan Name** `Pro Plan`, **Segment** `B2C`, **Billing Model** `flat`, **Past Due Grace Days** `7` e configure **Features (JSON)**:
         ```json
         {
           "flags": { "export_hd": true },
           "limits": { "extra_projects": { "value": 10, "merge": "sum" } }
         }
         ```
       - Clique em **Save Plan**.
    5. **Vincule o Price ID do Stripe:**
       - No card do `Pro Plan`, clique em **Add Price**.
       - Selecione `Stripe Main (stripe/main)`, cole o **Provider Price ID** real do Stripe (`price_...`), informe **Currency** `USD` (ou `BRL`), **Interval** `month`, **Count** `1` e **Amount (minor units)** `1990` (para 19,90), e clique em **Add Price**.

=== "Admin API (cURL)"

    ```bash
    export KESHIER_URL="http://localhost:8080"
    export ADMIN_KEY="ksh_admin_change_me"

    # 1. Registrar a conta de provedor Stripe
    curl -s -X POST "$KESHIER_URL/v1/admin/provider-accounts" \
      -H "Authorization: Bearer $ADMIN_KEY" \
      -H "Content-Type: application/json" \
      -d '{
        "provider": "stripe",
        "key": "main",
        "displayName": "Stripe Main",
        "country": "US",
        "secretRef": "STRIPE_MAIN"
      }' | jq

    # 2. Criar seu produto
    curl -s -X POST "$KESHIER_URL/v1/admin/products" \
      -H "Authorization: Bearer $ADMIN_KEY" \
      -H "Content-Type: application/json" \
      -d '{"key": "acme-app", "name": "Acme App"}' | jq

    # 3. Gerar uma chave de API do produto (retornada uma única vez — salve no gerenciador de segredos do seu produto)
    export API_KEY=$(curl -s -X POST "$KESHIER_URL/v1/admin/products/acme-app/api-clients" \
      -H "Authorization: Bearer $ADMIN_KEY" \
      -H "Content-Type: application/json" \
      -d '{"name": "Acme Backend"}' | jq -r .apiKey)

    echo "Product API key: $API_KEY"

    # 4. Criar o plano e suas permissões
    curl -s -X POST "$KESHIER_URL/v1/admin/products/acme-app/plans" \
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

    # 5. Vincular seu Price ID do Stripe (substitua price_1234567890 pelo seu Price ID real do Stripe)
    curl -s -X POST "$KESHIER_URL/v1/admin/products/acme-app/plans/pro/prices" \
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

## Passo 4: Testar de Ponta a Ponta Localmente com a Stripe CLI

1. Instale a [Stripe CLI](https://docs.stripe.com/stripe-cli) e faça login com `stripe login`.
2. Inicie o encaminhamento de webhooks de teste do Stripe para sua instância local do Keshier:

    ```bash
    stripe listen --forward-to http://localhost:8080/webhooks/stripe/main
    ```

3. Copie o `whsec_...` temporário exibido pela CLI para `KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET` e inicie o Keshier.
4. Execute um fluxo completo de checkout:

    ```bash
    # Use a API_KEY gerada no Passo 3
    export API_KEY="<sua-product-api-key>"

    # 1. Criar ou recuperar o ULID do cliente
    ULID=$(curl -s -X POST http://localhost:8080/v1/customers \
      -H "Authorization: Bearer $API_KEY" \
      -H "Content-Type: application/json" \
      -d '{"email":"test@example.com","name":"Test User"}' | jq -r .id)

    # 2. Criar uma sessão do Stripe Checkout
    curl -s -X POST "http://localhost:8080/v1/products/acme-app/customers/$ULID/checkout-sessions" \
      -H "Authorization: Bearer $API_KEY" \
      -H "Content-Type: application/json" \
      -d '{
        "planKey": "pro",
        "interval": "month",
        "currency": "USD",
        "successUrl": "http://localhost:3000/billing/success",
        "cancelUrl": "http://localhost:3000/pricing"
      }' | jq
    ```

5. Abra a URL `https://checkout.stripe.com/...` retornada no navegador e pague usando o cartão de teste do Stripe (`4242 4242 4242 4242`, qualquer validade futura e qualquer CVC de 3 dígitos).
6. Confirme que o Keshier recebeu o webhook e sincronizou a assinatura:

    ```bash
    curl -s "http://localhost:8080/v1/products/acme-app/customers/$ULID/entitlements" \
      -H "Authorization: Bearer $API_KEY" | jq
    ```

    Você deverá ver `"hasAccess": true`, `validUntil` e as `flags` e `limits` do seu plano.

---

## Passo 5: Checklist de Produção e Comportamento do Ciclo de Vida

Antes de migrar para tráfego real:

- [ ] O Stripe Dashboard está em **Live mode** com IDs `price_...` de produção mapeados em `plan_price`.
- [ ] O endpoint de webhook aponta para `https://billing.yourdomain.com/webhooks/stripe/main` sobre HTTPS válido.
- [ ] `KESHIER_SECRET_STRIPE_MAIN_API_KEY` (`sk_live_...`) e `KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET` (`whsec_...`) são carregados do seu gerenciador de segredos.
- [ ] `SPRING_PROFILES_ACTIVE=production` e `KESHIER_WORKER_ENABLED=true`.

### Como Funcionam os Eventos Contínuos

- **Renovações:** automáticas no Stripe; os webhooks atualizam `current_period_end` no Keshier.
- **Pagamentos falhos:** o Stripe tenta novamente via Smart Retries; o Keshier define `status = past_due` e preserva o acesso por `plan.past_due_grace_days`.
- **Cancelamentos:** chamar `POST .../subscriptions/{id}/cancel` (padrão `atPeriodEnd: true`) atualiza o Stripe e sincroniza imediatamente `cancel_at_period_end = true` no Keshier.
- **Atualização de assentos (B2B):** chamar `PATCH .../subscriptions/{id}` com uma nova `quantity` atualiza a quantidade do item da assinatura no Stripe e sincroniza o snapshot.
