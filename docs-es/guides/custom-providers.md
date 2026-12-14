# Proveedores de Pago y Hoja de Ruta

El dominio de Keshier nunca importa clases específicas de proveedores. Añadir un nuevo proveedor de pagos requiere implementar una única interfaz: `BillingProvider`. **No es necesario cambiar nada del código de tus productos.**

---

## Matriz de soporte de proveedores

| Proveedor | Estado | Región / Métodos objetivo | Capacidades planificadas |
| :--- | :--- | :--- | :--- |
| **Stripe** | :lucide-check-circle: **Implementado** | Global — Tarjetas, SEPA, ACH, Facturas | `HOSTED_CHECKOUT`, `SEATS`, `SEND_INVOICE`, `TRIAL`, `PRORATION` |
| **PayPal** | :lucide-clock: **Planificado** | Global — PayPal Wallet y Tarjetas | `HOSTED_CHECKOUT`, `TRIAL` |
| **PagBank / PagSeguro** | :lucide-clock: **Planificado** | Brasil — Pix, Boleto, Tarjetas locales | `HOSTED_CHECKOUT`, `PIX`, `BOLETO` |
| **Mercado Pago** | :lucide-clock: **Planificado** | América Latina — Pix, Tarjetas locales, Suscripciones | `HOSTED_CHECKOUT`, `PIX` |
| **Paddle** | :lucide-clock: **Planificado** | Global — Merchant of Record (Impuestos/IVA) | `HOSTED_CHECKOUT`, `SEATS`, `TRIAL` |

!!! tip "¿Quieres contribuir con un adaptador de proveedor?"
    Consulta la [Guía de contribución](https://github.com/k-wrk/Keshier/blob/main/CONTRIBUTING.md) y sigue la lista de verificación a continuación — los PRs para nuevos adaptadores de `BillingProvider` son muy bienvenidos.

---

## La interfaz `BillingProvider`

Definida en `com.keshier.providers.BillingProvider`:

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

Declara lo que tu proveedor soporta realmente mediante `Capability`:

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

El núcleo utiliza `capabilities` en lugar de comprobaciones `if (provider == "stripe")`. Por ejemplo, `CheckoutService` y `SubscriptionService` rechazan automáticamente las operaciones por asiento si no se declara `Capability.SEATS`.

---

## Normalización de eventos (`EventKind`)

Tu implementación de `verifyAndParse` debe:

1. Verificar la firma del webhook del proveedor usando los **bytes sin procesar** (`rawBody`) y `headers`. Lanzar `BadRequestException` si no es válida.
2. Mapear los tipos de eventos específicos del proveedor al `EventKind` neutral de Keshier:

| `EventKind` | Significado |
| :--- | :--- |
| `CHECKOUT_COMPLETED` | El checkout tuvo éxito (vincula el checkout con la suscripción resultante). |
| `SUBSCRIPTION_CHANGED` | Suscripción creada, renovada, actualizada o cancelada. |
| `PAYMENT_FAILED` | Falló un intento de pago recurrente. |
| `IGNORED` | El evento no es relevante para el estado de la suscripción. |

!!! tip "Funciona incluso con webhooks de solo notificación"
    Algunos proveedores regionales (p. ej., PagSeguro / PagBank) envían webhooks que contienen únicamente un ID de notificación sin el payload completo de la suscripción. Como Keshier siempre llama a `fetchSubscription(...)` durante el procesamiento del worker, los webhooks de solo notificación funcionan de fábrica sin código especial.

---

## Lista de verificación paso a paso

1. **Crea un paquete de proveedor** en `src/main/kotlin/com/keshier/providers/<name>/` y registra un `@Component` de Spring que implemente `BillingProvider`. `ProviderRegistry` lo descubre automáticamente mediante `key`.
2. **Resuelve secretos mediante `SecretResolver`** (nunca codifiques claves directamente ni leas `System.getenv` directamente).
3. **Mapea estados y eventos** limpiamente a `SubscriptionStatus` y `EventKind`.
4. **Actualiza la restricción `CHECK` de la base de datos** en una nueva migración de Flyway (p. ej., `V4__add_<provider>.sql`, usando la siguiente versión secuencial) para permitir el nuevo valor de `provider` en `provider_account.provider`.
5. **Escribe pruebas con WireMock** siguiendo `StripeProviderWireMockTest` cubriendo verificación de firmas, creación de checkout, obtención de instantáneas y mapeo de estados.
6. **Configura las filas de `provider_account` y `plan_price`** para tu nueva cuenta de proveedor y registra `/webhooks/<provider>/<account>` en el panel del proveedor.

---

## Enrutamiento de proveedores

Cuando un producto llama a `POST .../checkout-sessions`, Keshier selecciona el `plan_price` correspondiente filtrando los precios activos del plan por `(currency, interval)` y el `provider` opcional. Dado que cada `plan_price` ya apunta a un `provider_account` específico, enrutar el tráfico BRL/Pix a un proveedor y el tráfico USD/Tarjeta a otro está completamente impulsado por datos.
