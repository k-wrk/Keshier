# Clientes e ULID

O Keshier mantém um **único diretório global de clientes** compartilhado entre todos os seus produtos. Um cliente representa uma pessoa física (B2C) ou o responsável financeiro de uma organização (B2B).

---

## Por que o Keshier Gera o ULID

Quando um usuário se cadastra em qualquer um dos seus produtos, esse produto **não** inventa um ID de cobrança. Em vez disso, o Keshier gera um **ULID de 26 caracteres** (*Universally Unique Lexicographically Sortable Identifier*) e o vincula ao endereço de e-mail normalizado em letras minúsculas do cliente.

Isso garante que:

- Uma pessoa tenha **exatamente a mesma identidade de cobrança** em todos os seus produtos.
- Um único registro de cliente (e método de pagamento salvo) no provedor de pagamento possa atender múltiplos produtos.
- Clientes duplicados para o mesmo e-mail sejam impedidos no nível do banco de dados (`UNIQUE (email)`).

---

## Fluxo de Integração

![Fluxo de Integração de Cliente com ULID](../assets/diagrams/customer-ulid-flow.svg)

1. Quando um usuário se cadastra ou inicia uma compra, seu backend chama `POST /v1/customers` com o e-mail dele.
2. `POST /v1/customers` é **idempotente**: se já existir um cliente com aquele e-mail, o Keshier retorna o ULID existente; caso contrário, cria um novo cliente e retorna o novo ULID.
3. Seu produto salva esse ULID em sua própria tabela `users` (ou `organizations`) como uma coluna única e indexada e o utiliza em todas as chamadas futuras (`checkout-sessions`, `subscriptions`, `entitlements`).

!!! note "ULIDs não são segredos"
    O ULID de um cliente é um identificador, não uma credencial. O acesso aos dados do cliente é protegido pelo cabeçalho `Authorization: Bearer <api_key>` do seu produto e pelo escopo do produto.

---

## Normalização de E-mail e Identidade

- Os e-mails são sempre aparados (trim) e normalizados para **letras minúsculas** antes da consulta ou do armazenamento.
- O e-mail é a identidade canônica — o Keshier não executa mesclagens automáticas de contas.
- Você pode atualizar o e-mail, nome, documento fiscal (`taxId`) ou país de um cliente a qualquer momento via `PATCH /v1/customers/{id}`.

---

## Mapeamento de Cliente no Provedor

Quando um cliente inicia seu primeiro checkout em uma determinada conta de provedor (por exemplo, `stripe/main`), o Keshier automaticamente:

1. Consulta `customer_provider_ref` por `(customer_id, provider_account_id)`.
2. Se não encontrar, chama `provider.ensureCustomer(...)` para criar o cliente no provedor.
3. Salva o mapeamento `(customer_id, provider_account_id, provider_customer_id)` para que checkouts futuros reutilizem o mesmo cliente no provedor.

Seu produto nunca precisa conhecer ou armazenar IDs `cus_...` do Stripe ou de qualquer outro provedor.
