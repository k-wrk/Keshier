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
2. Crie seu produto e adicione um ou mais preços **recorrentes** (por exemplo, *Pro Monthly — R\$ 49,90* e *Pro Yearly — R\$ 499,00*).
3. Abra seu produto em **Product catalog**, vá até a seção **Pricing** e copie o **API ID** (`price_...`) de cada preço recorrente.

!!! note "Você só precisa do `price_...` — nunca do `prod_...`"
    O Keshier não usa o Product ID do Stripe (`prod_...`). O único ID do catálogo do Stripe que você vai colar no Keshier é o **Price ID** (`price_...`), no Passo 3.

### 1.2 Obter sua Chave Secreta de API do Stripe

1. Confirme que o **Test mode / Sandbox** está ativo para testes (ou **Live mode** para produção).
2. Acesse **Developers → API keys**.
3. Você **não** precisa criar uma chave nova: basta copiar a **Secret key** padrão (`Full access`) na primeira linha (`sk_test_...` para testes ou `sk_live_...` para produção).

### 1.3 Criar o Destino de Webhook

1. Acesse **Developers → Webhooks → Add destination** (ou **Add endpoint**).
2. Em **Select events**:
   - **Event destination scope:** mantenha **`Your account`**.
   - **Payload style:** selecione **`Snapshot`** *(obrigatório — **não** use `Thin`, pois o Keshier processa o payload completo v1)*.
   - Marque estes **6 eventos**:
     - `checkout.session.completed`
     - `customer.subscription.created`
     - `customer.subscription.updated`
     - `customer.subscription.deleted`
     - `invoice.paid`
     - `invoice.payment_failed`
   - Clique em **Continue**.
3. Em **Choose destination type**, selecione **`Webhook endpoint`** → **Continue**.
4. Em **Configure your destination**, defina a **Endpoint URL** como:

    ```text
    https://billing.yourdomain.com/webhooks/stripe/main
    ```

    *(Formato do caminho: `/webhooks/{provider}/{accountKey}`. Dica: use `/webhooks/stripe/test` com Account Key `test` no Modo de Teste para coexistir sem conflito com `/webhooks/stripe/main` em produção.)*

5. Clique em **Create destination**, depois clique em **Reveal** em **Signing secret** e copie o valor **`whsec_...`**.

!!! tip "Habilite Smart Retries e E-mails de Pagamento Falho"
    Em **Settings → Billing → Subscriptions and emails**, habilite **Smart Retries** e os e-mails ao cliente para falhas de pagamento. Como o Keshier não constrói um portal de cobrança próprio, os links hospedados de fatura/pagamento do Stripe permitem que os clientes atualizem cartões vencidos sem esforço.

---

## Passo 2: Configurar os Segredos do Stripe e do Admin no Keshier

Por segurança, **os segredos do Stripe nunca são salvos no PostgreSQL nem digitados no Painel Administrativo**. Em vez disso, você escolhe um nome lógico para **`Secret Ref`** (ex.: `STRIPE_TEST` ou `STRIPE_MAIN`) ao cadastrar a conta no Dashboard, e o Keshier resolve as chaves reais em tempo de execução a partir de variáveis de ambiente (ou arquivos `file:`) seguindo exatamente esta regra:

```text
KESHIER_SECRET_ + <SECRET_REF> + _API_KEY
KESHIER_SECRET_ + <SECRET_REF> + _WEBHOOK_SECRET
```

Defina as variáveis necessárias no seu `.env`, ambiente do contêiner, `keshier.json` (Konvey) ou gerenciador de segredos:

=== "Variáveis de Ambiente"

    ```dotenv
    KESHIER_ADMIN_API_KEY=ksh_admin_change_me
    KESHIER_SECRETS_PREFIX=KESHIER_SECRET_
    KESHIER_SECRET_STRIPE_MAIN_API_KEY=sk_test_...
    KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=whsec_...
    ```

=== "Konvey (`keshier.json`)"

    ```json
    "secrets": {
      "KESHIER_SECRET_STRIPE_TEST_API_KEY": "sk_test_...",
      "KESHIER_SECRET_STRIPE_TEST_WEBHOOK_SECRET": "whsec_..."
    }
    ```

=== "Arquivos de Segredos no Docker / Kubernetes"

    ```dotenv
    KESHIER_ADMIN_API_KEY=file:/run/secrets/keshier_admin_api_key
    KESHIER_SECRETS_PREFIX=KESHIER_SECRET_
    KESHIER_SECRET_STRIPE_MAIN_API_KEY=file:/run/secrets/stripe_main_api_key
    KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET=file:/run/secrets/stripe_main_webhook_secret
    ```

!!! warning "Nunca misture chaves de teste e de produção"
    Mantenha `sk_test_...` estritamente em contas de teste (`STRIPE_TEST` / `local`/`staging`) e `sk_live_...` estritamente em produção (`STRIPE_MAIN`).

---

## Passo 3: Registrar Conta, Plano e Preço

Você pode cadastrar sua conta do Stripe, produto, API key, plano e o `price_...` visualmente no **[Painel Administrativo](admin-dashboard.md)** (`/admin/`) ou automatizar tudo pela Admin API (`cURL`) — **sem precisar de acesso direto ao banco de dados**:

=== "Painel Administrativo (/admin/)"

    Abra `http://localhost:8080/admin/` (ou `https://billing.yourdomain.com/admin/`) e entre com as credenciais de Superadmin:

    1. **Cadastre a conta do provedor Stripe:**
       - Acesse **Provider Accounts → New Provider Account**.
       - Preencha **Provider** como `stripe`, **Account Key** como `main` (ou `test` para testes — precisa bater com a URL `/webhooks/stripe/<accountKey>`), **Display Name** como `Stripe Main`, **Secret Ref** como `STRIPE_MAIN` (ou `STRIPE_TEST` — precisa bater com `KESHIER_SECRET_<SECRET_REF>_*`) e **Country** como `BR` (ou `US`), e clique em **Save**.
    2. **Crie seu produto:**
       - Acesse **Products & Plans → New Product**.
       - Informe **Product Key** `acme-app` e **Display Name** `Acme App`, e clique em **Create Product**.
       - **Importante:** **Product Key** é o slug do **seu aplicativo** (apenas letras minúsculas, números, `-` ou `_` — **não** cole o `prod_...` do Stripe aqui).
    3. **Gere uma API Key para o produto:**
       - Clique em **Manage catalog** no card do produto `Acme App` e abra a aba **API Clients**.
       - Clique em **Issue API Key**, dê um nome (ex.: `Acme Backend`) e clique em **Generate Key**.
       - Copie a chave `ksh_...` exibida no modal (ela aparece **uma única vez**) e salve no gerenciador de segredos do seu produto.
    4. **Crie o plano e seus entitlements:**
       - Volte para a aba **Plans & Prices** e clique em **New Plan**.
       - Preencha os campos do plano:
         - **Plan Key:** slug minúsculo (ex.: `pro`)
         - **Plan Name:** nome de exibição (ex.: `Pro Plan`)
         - **Segment:** `B2C` (usuários finais) ou `B2B` (empresas/organizações)
         - **Billing Model:** `flat` (preço fixo recorrente) ou `per_seat` (cobrança por assento)
         - **Group Key:** deixe em branco, salvo se quiser agrupar planos mutuamente exclusivos para upgrade/downgrade
         - **Past Due Grace Days:** dias de carência mantendo acesso se o pagamento da renovação falhar enquanto o Stripe tenta cobrar novamente (ex.: `3` ou `7`; `0` corta na hora)
         - **Entitlements / Features (JSON):** permissões liberadas pelo plano — `flags` são recursos liga/desliga (`true`/`false`) e `limits` são cotas numéricas com regra `merge` (`sum`, `max` ou `min`) caso o cliente tenha múltiplos planos (veja [Assinaturas e Permissões](../concepts/subscriptions-entitlements.md)):
           ```json
           {
             "flags": { "export_hd": true },
             "limits": { "extra_projects": { "value": 10, "merge": "sum" } }
           }
           ```
       - Clique em **Save Plan**.
    5. **Vincule o Price ID do Stripe:**
       - No card do `Pro Plan`, clique em **Add Price**.
       - Selecione `Stripe Main (stripe/main)`, cole o **Provider Price ID** real do Stripe (`price_...` copiado em **Product catalog → Pricing**), informe **Currency** `BRL` (ou `USD`), **Interval** `month`, **Count** `1` e **Amount (minor units)** `4990` (para R\$ 49,90), e clique em **Add Price**.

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

- O Stripe Dashboard está em **Live mode** com IDs `price_...` de produção mapeados em `plan_price`.
- O endpoint de webhook aponta para `https://billing.yourdomain.com/webhooks/stripe/main` sobre HTTPS válido.
- `KESHIER_SECRET_STRIPE_MAIN_API_KEY` (`sk_live_...`) e `KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET` (`whsec_...`) são carregados do seu gerenciador de segredos.
- `SPRING_PROFILES_ACTIVE=production` e `KESHIER_WORKER_ENABLED=true`.

### Como Funcionam os Eventos Contínuos

- **Renovações:** automáticas no Stripe; os webhooks atualizam `current_period_end` no Keshier.
- **Pagamentos falhos:** o Stripe tenta novamente via Smart Retries; o Keshier define `status = past_due` e preserva o acesso por `plan.past_due_grace_days`.
- **Cancelamentos:** chamar `POST .../subscriptions/{id}/cancel` (padrão `atPeriodEnd: true`) atualiza o Stripe e sincroniza imediatamente `cancel_at_period_end = true` no Keshier.
- **Atualização de assentos (B2B):** chamar `PATCH .../subscriptions/{id}` com uma nova `quantity` atualiza a quantidade do item da assinatura no Stripe e sincroniza o snapshot.
