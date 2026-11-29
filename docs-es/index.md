---
hide:
  - navigation
  - toc
---

<div class="keshier-hero" markdown>

<span class="keshier-hero__eyebrow">Facturación y Suscripciones Open-Source</span>

# Facturación simplificada para equipos multiproducto. {.keshier-hero__title}

<p class="keshier-hero__lead">Keshier es un servicio independiente de facturación y suscripciones <strong>multiproducto y multiproveedor</strong>. Tus aplicaciones nunca hablan directamente con Stripe, PayPal o PagSeguro — solo se comunican con Keshier.</p>

<div class="keshier-hero__actions" markdown>
[Primeros pasos :lucide-arrow-right:](getting-started/quickstart.md){ .md-button .md-button--primary }
[Referencia de la API](api/endpoints.md){ .md-button }
[Repositorio en GitHub](https://github.com/k-wrk/Keshier){ .md-button }
</div>

</div>

---

## ¿Por qué Keshier?

<div class="grid cards" markdown>

-   :lucide-layers:{ .lg .middle } **Núcleo agnóstico al proveedor**

    ---

    Integra tus aplicaciones una sola vez contra `/v1`. Cambia o añade proveedores de pago detrás de `BillingProvider` sin tocar el código de tus productos.

-   :lucide-user-check:{ .lg .middle } **Cliente global único (ULID)**

    ---

    Una única identidad de cliente compartida entre todos tus productos, mientras que el aislamiento estricto por API Key garantiza que cada producto solo vea sus propias suscripciones.

-   :lucide-shield-check:{ .lg .middle } **Sincronizado por instantáneas e idempotente**

    ---

    Los webhooks se deduplican en PostgreSQL y se procesan mediante workers con `FOR UPDATE SKIP LOCKED` que sincronizan instantáneas completas del proveedor — inmune a eventos fuera de orden.

-   :lucide-container:{ .lg .middle } **Portable en la nube por diseño**

    ---

    Se ejecuta en cualquier lugar con Docker y PostgreSQL estándar. Sin brokers de mensajería propietarios, sin dependencia de un proveedor cloud y con migraciones de Flyway desde el primer día.

</div>

## Explora la documentación

<div class="grid cards" markdown>

-   :lucide-rocket:{ .lg .middle } **Primeros pasos**

    ---

    Ejecuta Keshier localmente en 5 minutos con Docker Compose, crea tu primer plan y realiza tu primera llamada a la API.

    [:lucide-arrow-right: Guía de inicio rápido](getting-started/quickstart.md)

-   :lucide-book-open:{ .lg .middle } **Conceptos clave**

    ---

    Aprende cómo funcionan en conjunto las API Keys, los clientes ULID, los catálogos B2C/B2B y los entitlements agregados.

    [:lucide-arrow-right: Explorar conceptos](concepts/authentication.md)

-   :lucide-code-2:{ .lg .middle } **Guías de integración**

    ---

    Guías paso a paso para checkout alojado, polling en `successUrl`, configuración de Stripe, webhooks y proveedores personalizados.

    [:lucide-arrow-right: Integración de checkout](guides/checkout-flow.md)

-   :lucide-braces:{ .lg .middle } **Referencia de la API**

    ---

    Catálogo completo de endpoints `/v1` con payloads de petición/respuesta, convenciones y respuestas de error RFC 9457.

    [:lucide-arrow-right: Consultar la referencia de la API](api/endpoints.md)

</div>
