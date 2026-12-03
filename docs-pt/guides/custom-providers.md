# Provedores de Pagamento e Roadmap

O domínio do Keshier nunca importa classes específicas de provedores. Adicionar um novo provedor de pagamento exige implementar uma única interface: `BillingProvider`. **Nenhum código dos seus produtos precisa ser alterado.**

---

## Matriz de Suporte a Provedores

| Provedor | Status | Região-Alvo / Métodos | Capacidades Planejadas |
| :--- | :--- | :--- | :--- |
| **Stripe** | :lucide-check-circle: **Implementado** | Global — Cartões, SEPA, ACH, Faturas | `HOSTED_CHECKOUT`, `SEATS`, `SEND_INVOICE`, `TRIAL`, `PRORATION` |
| **PayPal** | :lucide-clock: **Planejado** | Global — Carteira PayPal e Cartões | `HOSTED_CHECKOUT`, `TRIAL` |
| **PagBank / PagSeguro** | :lucide-clock: **Planejado** | Brasil — Pix, Boleto, Cartões Locais | `HOSTED_CHECKOUT`, `PIX`, `BOLETO` |
| **Mercado Pago** | :lucide-clock: **Planejado** | América Latina — Pix, Cartões Locais, Assinaturas | `HOSTED_CHECKOUT`, `PIX` |
| **Paddle** | :lucide-clock: **Planejado** | Global — Merchant of Record (Impostos/VAT) | `HOSTED_CHECKOUT`, `SEATS`, `TRIAL` |

!!! tip "Quer contribuir com um adaptador de provedor?"
    Confira o [Guia de Contribuição](https://github.com/k-wrk/Keshier/blob/main/CONTRIBUTING.md) e siga o checklist abaixo — PRs para novos adaptadores de `BillingProvider` são muito bem-vindos!

---

## A Interface `BillingProvider`

Definida em `com.keshier.providers.BillingProvider`:

```kotlin
interface BillingProvider {
    val key: String                         // e.g. "stripe", "paypal", "pagseguro"
    val capabilities: Set<Capability>

    fun ensureCustomer(account: ProviderAccount, customer: Customer): ProviderCustomerRef

    fun createCheckout(account: ProviderAccount, request: CheckoutRequest): CheckoutLink

    fun cancelSubscription(account: ProviderAccount, providerRef: String, atPeriodEnd: Boolean)
    fun resumeSubscription(account: ProviderAccount, providerRef: String)
    fun updateQuantity(account: ProviderAccount, providerRef: String, quantity: Int)

    fun fetchSubscription(account: ProviderAccount, providerRef: String): SubscriptionSnapshot
    fun listSubscriptions(account: ProviderAccount, since: Instant?): Sequence<SubscriptionSnapshot>

    fun verifyAndParse(
        account: ProviderAccount,
        rawBody: ByteArray,
        headers: Map<String, String>,
    ): List<IncomingEvent>
}
```

### Capacidades (`Capability`)

Declare de forma transparente o que o seu provedor suporta usando `Capability`:

```kotlin
enum class Capability {
    HOSTED_CHECKOUT,
    SEATS,
    SEND_INVOICE,
    PIX,
    BOLETO,
    TRIAL,
    PRORATION,
}
```

O núcleo usa `capabilities` em vez de verificações `if (provider == "stripe")`. Por exemplo, `CheckoutService` e `SubscriptionService` rejeitam automaticamente operações `per_seat` se `Capability.SEATS` não estiver declarada.

---

## Normalização de Eventos (`EventKind`)

Sua implementação de `verifyAndParse` deve:

1. Verificar a assinatura do webhook do provedor usando os **bytes brutos** (`rawBody`) e `headers`. Lance `BadRequestException` se for inválida.
2. Mapear os tipos de evento específicos do provedor para o `EventKind` neutro do Keshier:

| `EventKind` | Significado |
| :--- | :--- |
| `CHECKOUT_COMPLETED` | Checkout concluído com sucesso (vincula o checkout à assinatura resultante). |
| `SUBSCRIPTION_CHANGED` | Assinatura criada, renovada, atualizada ou cancelada. |
| `PAYMENT_FAILED` | Uma tentativa de pagamento recorrente falhou. |
| `IGNORED` | O evento não é relevante para o estado da assinatura. |

!!! tip "Funciona até com webhooks apenas de notificação"
    Alguns provedores regionais (por exemplo, PagSeguro / PagBank) enviam webhooks contendo apenas um ID de notificação, sem o payload completo da assinatura. Como o Keshier sempre chama `fetchSubscription(...)` durante o processamento no worker, webhooks apenas de notificação funcionam prontamente sem código especial.

---

## Checklist Passo a Passo

1. **Crie um pacote do provedor** em `src/main/kotlin/com/keshier/providers/<name>/` e registre um `@Component` do Spring implementando `BillingProvider`. O `ProviderRegistry` o descobre automaticamente pela `key`.
2. **Resolva segredos via `SecretResolver`** (nunca escreva chaves diretamente no código nem leia `System.getenv` diretamente).
3. **Mapeie status e eventos** de forma limpa para `SubscriptionStatus` e `EventKind`.
4. **Atualize a restrição `CHECK` do banco de dados** em uma nova migração Flyway (ex.: `V4__add_<provider>.sql`, usando a próxima versão sequencial) para permitir o novo valor de `provider` em `provider_account.provider`.
5. **Escreva testes com WireMock** seguindo `StripeProviderWireMockTest`, cobrindo verificação de assinatura, criação de checkout, busca de snapshot e mapeamento de status.
6. **Configure os registros `provider_account` e `plan_price`** para sua nova conta de provedor e cadastre `/webhooks/<provider>/<account>` no painel do provedor.

---

## Roteamento de Provedores

Quando um produto chama `POST .../checkout-sessions`, o Keshier seleciona o `plan_price` correspondente filtrando os preços ativos do plano por `(currency, interval)` e pelo `provider` opcional. Como cada `plan_price` já aponta para uma `provider_account` específica, rotear tráfego BRL/Pix para um provedor e tráfego USD/Cartão para outro é puramente orientado a dados.
