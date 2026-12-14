---
title: Keshier — Cobrança e Assinaturas Multiproduto
hide:
  - navigation
  - toc
---

<div class="keshier-landing" markdown>

<div class="keshier-hero-center" markdown>
<img src="assets/keshier-mascot.png" alt="Mascote Keshier" class="keshier-mascot" />

<h1 class="keshier-hero-title">Cobrança simplificada para times multiproduto.</h1>

<p class="keshier-hero-subtitle">
Keshier é um serviço independente de <strong>cobrança e assinaturas multiproduto e multiprovedor</strong> com Painel Administrativo embutido. Suas aplicações nunca falam diretamente com Stripe, PayPal ou PagSeguro — elas falam apenas com o Keshier.
</p>

<div class="keshier-install-box" markdown>
```bash
git clone https://github.com/k-wrk/keshier.git && cd keshier && docker compose up -d
```
</div>

<div class="keshier-cta-row" markdown>
[Início Rápido →](getting-started/quickstart.md){ .md-button .md-button--primary }
[Painel Admin](guides/admin-dashboard.md){ .md-button }
[Referência da API](api/endpoints.md){ .md-button }
[GitHub](https://github.com/k-wrk/Keshier){ .md-button }
</div>
</div>

---

<div class="keshier-terminal" markdown>
<div class="keshier-terminal__bar">
  <span class="keshier-dot keshier-dot--red"></span>
  <span class="keshier-dot keshier-dot--yellow"></span>
  <span class="keshier-dot keshier-dot--green"></span>
  <span class="keshier-terminal__title">POST /v1/checkout-sessions  ·  Keshier v1.0</span>
</div>

```text
$ curl -X POST https://billing.example.com/v1/checkout-sessions \
  -H "Authorization: Bearer ksh_live_..." \
  -H "Idempotency-Key: chk_01J9X7Q2..." \
  -d '{"customerId":"cus_01J9...","priceId":"prc_pro_monthly","successUrl":"https://app.example.com/ok"}'

HTTP/1.1 200 OK
{
  "id": "cs_01J9X7Q5M8W2...",
  "status": "OPEN",
  "provider": "STRIPE",
  "checkoutUrl": "https://checkout.stripe.com/c/pay/cs_live_..."
}

✓ Webhook validado e deduplicado no PostgreSQL (FOR UPDATE SKIP LOCKED)
✓ Snapshot completo da assinatura sincronizado → status: ACTIVE
✓ GET /v1/customers/cus_01J9.../entitlements → ["pro", "seats:10"]
```
</div>

---

<h2 class="keshier-section-title">Por que Keshier?</h2>

<div class="grid cards" markdown>

-   :lucide-layers: **Núcleo agnóstico de provedor**

    ---

    Integre seus apps uma única vez contra `/v1`. Troque ou adicione provedores de pagamento atrás de `BillingProvider` sem mexer no código dos produtos.

-   :lucide-layout-dashboard: **Painel Admin embutido**

    ---

    Gerencie provedores, produtos, planos, preços, chaves de API, clientes, assinaturas e reenvio de webhooks direto em `/admin/` no mesmo contêiner.

-   :lucide-user-check: **Cliente global único (ULID)**

    ---

    Uma identidade de cliente compartilhada entre todos os seus produtos, com isolamento estrito por API Key garantindo que cada produto veja apenas suas assinaturas.

-   :lucide-shield-check: **Sincronizado por snapshot e idempotente**

    ---

    Webhooks deduplicados no PostgreSQL e processados por workers `FOR UPDATE SKIP LOCKED` que sincronizam o snapshot completo — imune a eventos fora de ordem.

</div>

---

<h2 class="keshier-section-title">Explore a documentação</h2>

<div class="grid cards" markdown>

-   :lucide-rocket: **Primeiros Passos**

    ---

    Suba o Keshier localmente em 5 minutos com Docker Compose, cadastre seu primeiro plano e faça sua primeira chamada de API.

    [Guia de início rápido →](getting-started/quickstart.md)

-   :lucide-book-open: **Conceitos Fundamentais**

    ---

    Entenda como API Keys, clientes ULID, catálogos B2C/B2B e permissões agregadas funcionam em conjunto.

    [Explorar conceitos →](concepts/authentication.md)

-   :lucide-code-2: **Guias de Integração**

    ---

    Passo a passo para o Painel Admin, checkout hospedado, configuração do Stripe, deploy com Docker e webhooks.

    [Guia do Painel Admin →](guides/admin-dashboard.md)

-   :lucide-braces: **Referência da API**

    ---

    Catálogo completo dos endpoints `/v1` com payloads de requisição/resposta, convenções e erros RFC 9457.

    [Ver referência da API →](api/endpoints.md)

</div>

</div>
