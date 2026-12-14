---
title: Keshier — Facturación y Suscripciones Multiproducto
hide:
  - navigation
  - toc
---

<div class="keshier-landing" markdown>

<div class="keshier-hero-center" markdown>
<img src="assets/keshier-mascot.png" alt="Mascota Keshier" class="keshier-mascot" />

<h1 class="keshier-hero-title">Facturación simplificada para equipos multiproducto.</h1>

<p class="keshier-hero-subtitle">
Keshier es un servicio independiente de <strong>facturación y suscripciones multiproducto y multiproveedor</strong> con Panel de Administración integrado. Tus aplicaciones nunca hablan directamente con Stripe, PayPal o PagSeguro — solo hablan con Keshier.
</p>

<div class="keshier-install-box" markdown>
```bash
git clone https://github.com/k-wrk/keshier.git && cd keshier && docker compose up -d
```
</div>

<div class="keshier-cta-row" markdown>
[Inicio rápido →](getting-started/quickstart.md){ .md-button .md-button--primary }
[Panel Admin](guides/admin-dashboard.md){ .md-button }
[Referencia de API](api/endpoints.md){ .md-button }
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

✓ Webhook verificado y deduplicado en PostgreSQL (FOR UPDATE SKIP LOCKED)
✓ Snapshot completo de la suscripción sincronizado → status: ACTIVE
✓ GET /v1/customers/cus_01J9.../entitlements → ["pro", "seats:10"]
```
</div>

---

<h2 class="keshier-section-title">¿Por qué Keshier?</h2>

<div class="grid cards" markdown>

-   :lucide-layers: **Núcleo agnóstico de proveedor**

    ---

    Integra tus apps una sola vez contra `/v1`. Cambia o agrega proveedores de pago detrás de `BillingProvider` sin tocar el código de tus productos.

-   :lucide-layout-dashboard: **Panel Admin integrado**

    ---

    Administra proveedores, productos, planes, precios, API Keys, clientes, suscripciones y reintentos de webhooks directamente en `/admin/` en el mismo contenedor.

-   :lucide-user-check: **Cliente global único (ULID)**

    ---

    Una sola identidad de cliente compartida entre todos tus productos, con aislamiento estricto por API Key para que cada producto vea solo sus suscripciones.

-   :lucide-shield-check: **Sincronizado por snapshot e idempotente**

    ---

    Webhooks deduplicados en PostgreSQL y procesados por workers `FOR UPDATE SKIP LOCKED` que sincronizan el snapshot completo — inmune a eventos fuera de orden.

</div>

---

<h2 class="keshier-section-title">Explora la documentación</h2>

<div class="grid cards" markdown>

-   :lucide-rocket: **Primeros pasos**

    ---

    Ejecuta Keshier localmente en 5 minutos con Docker Compose, crea tu primer plan y realiza tu primera llamada a la API.

    [Guía de inicio rápido →](getting-started/quickstart.md)

-   :lucide-book-open: **Conceptos clave**

    ---

    Aprende cómo funcionan juntos las API Keys, clientes ULID, catálogos B2C/B2B y entitlements agregados.

    [Explorar conceptos →](concepts/authentication.md)

-   :lucide-code-2: **Guías de integración**

    ---

    Recorridos paso a paso para el Panel Admin, checkout alojado, configuración de Stripe, despliegue con Docker y webhooks.

    [Guía del Panel Admin →](guides/admin-dashboard.md)

-   :lucide-braces: **Referencia de API**

    ---

    Catálogo completo de endpoints `/v1` con payloads de solicitud/respuesta, convenciones y errores RFC 9457.

    [Ver referencia de API →](api/endpoints.md)

</div>

</div>
