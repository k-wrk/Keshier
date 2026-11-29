---
hide:
  - navigation
  - toc
---

<div class="keshier-hero" markdown>

<span class="keshier-hero__eyebrow">Cobrança e Assinaturas Open-Source</span>

# Cobrança simplificada para equipes multiproduto. {.keshier-hero__title}

<p class="keshier-hero__lead">O Keshier é um serviço independente de cobrança e assinaturas <strong>multiproduto e multiprovedor</strong>. Suas aplicações nunca falam diretamente com Stripe, PayPal ou PagSeguro — elas se comunicam apenas com o Keshier.</p>

<div class="keshier-hero__actions" markdown>
[Começar agora :lucide-arrow-right:](getting-started/quickstart.md){ .md-button .md-button--primary }
[Referência da API](api/endpoints.md){ .md-button }
[Repositório no GitHub](https://github.com/k-wrk/Keshier){ .md-button }
</div>

</div>

---

## Por que escolher o Keshier?

<div class="grid cards" markdown>

-   :lucide-layers:{ .lg .middle } **Núcleo agnóstico a provedores**

    ---

    Integre seus aplicativos uma única vez à API `/v1`. Troque ou adicione provedores de pagamento por trás de `BillingProvider` sem mexer no código dos seus produtos.

-   :lucide-user-check:{ .lg .middle } **Cliente global único (ULID)**

    ---

    Uma única identidade de cliente compartilhada entre todos os seus produtos, enquanto o isolamento rigoroso por chave de API garante que cada produto veja apenas suas próprias assinaturas.

-   :lucide-shield-check:{ .lg .middle } **Sincronizado por snapshot e idempotente**

    ---

    Webhooks são deduplicados no PostgreSQL e processados por workers com `FOR UPDATE SKIP LOCKED` que sincronizam snapshots completos do provedor — imunes a eventos fora de ordem.

-   :lucide-container:{ .lg .middle } **Portável entre nuvens por design**

    ---

    Roda em qualquer lugar com Docker e PostgreSQL padrão. Sem brokers de mensageria proprietários, sem aprisionamento a nuvem (vendor lock-in), com migrações Flyway desde o primeiro dia.

</div>

## Explore a documentação

<div class="grid cards" markdown>

-   :lucide-rocket:{ .lg .middle } **Primeiros Passos**

    ---

    Execute o Keshier localmente em 5 minutos com Docker Compose, cadastre seu primeiro plano e faça sua primeira chamada à API.

    [:lucide-arrow-right: Guia de início rápido](getting-started/quickstart.md)

-   :lucide-book-open:{ .lg .middle } **Conceitos Fundamentais**

    ---

    Entenda como chaves de API, clientes ULID, catálogos B2C/B2B e permissões agregadas funcionam em conjunto.

    [:lucide-arrow-right: Explorar conceitos](concepts/authentication.md)

-   :lucide-code-2:{ .lg .middle } **Guias de Integração**

    ---

    Passo a passo para checkout hospedado, polling de `successUrl`, configuração do Stripe, webhooks e provedores customizados.

    [:lucide-arrow-right: Integração de checkout](guides/checkout-flow.md)

-   :lucide-braces:{ .lg .middle } **Referência da API**

    ---

    Catálogo completo dos endpoints `/v1` com payloads de requisição/resposta, convenções e respostas de erro no padrão RFC 9457.

    [:lucide-arrow-right: Consultar referência da API](api/endpoints.md)

</div>
