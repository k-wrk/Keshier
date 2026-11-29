# Autenticación

Cada producto que se integra con Keshier se autentica contra la API `/v1` mediante una **Bearer API Key**.

---

## Cómo funcionan las API Keys

Los clientes de API se almacenan en la tabla `api_client` y pertenecen a un único **producto**. Por seguridad, Keshier nunca almacena claves en texto plano — únicamente guarda:

- `key_prefix` — un prefijo corto no secreto (p. ej., `ksh_live`) para auditoría e identificación.
- `key_hash` — el **resumen hexadecimal SHA-256** de la API Key original.

Envía la clave original en la cabecera `Authorization` en cada solicitud a `/v1`:

```http
Authorization: Bearer ksh_live_your_secret_key_here
```

---

## Aislamiento por producto

Dado que Keshier es un servicio **multiproducto** con un **directorio global de clientes compartido**, en cada solicitud se aplica un aislamiento estricto por producto:

- Cada API Key está vinculada a un único `product_id`.
- Llamar a `/v1/products/{product}/...` con una clave `{product}` que **no** pertenece al cliente de API autenticado devuelve inmediatamente **`403 Forbidden`**.
- Las consultas de `subscriptions` y `entitlements` están siempre restringidas al producto autenticado — el Producto A nunca puede inspeccionar ni modificar suscripciones pertenecientes al Producto B, incluso cuando ambos productos comparten el mismo ULID de cliente.

| Superficie | Mecanismo de autenticación | Alcance |
| :--- | :--- | :--- |
| `/v1/admin/**` | `Authorization: Bearer <KESHIER_ADMIN_API_KEY>` (`ROLE_ADMIN`) | Gestión de catálogo y clientes de API (deshabilitado a menos que se configure `KESHIER_ADMIN_API_KEY`) |
| `/v1/customers/**` | `Authorization: Bearer <api_key>` (`ROLE_PRODUCT`) | Perfil global de cliente (correo electrónico, nombre, identificación fiscal, país) |
| `/v1/products/{product}/**` | `Authorization: Bearer <api_key>` (`ROLE_PRODUCT`) | Estrictamente limitado al propio `{product}` del cliente de API |
| `/webhooks/{provider}/{account}` | Firma criptográfica del proveedor (p. ej., `Stripe-Signature`) | Endpoint público validado contra el cuerpo sin procesar de la solicitud |
| `/actuator/**` | Red interna / infraestructura | Sondas de salud y métricas de Prometheus |

---

## Generación y rotación de API Keys

Como un producto puede tener **múltiples API Keys activas**, puedes rotar claves sin tiempo de inactividad mediante la Admin API:

1. Emite una nueva API Key (se devuelve **una sola vez** en la respuesta; solo se almacena su hash SHA-256):

    ```bash
    curl -s -X POST https://billing.example.com/v1/admin/products/acme-app/api-clients \
      -H "Authorization: Bearer $KESHIER_ADMIN_API_KEY" \
      -H "Content-Type: application/json" \
      -d '{"name": "Acme Backend (2026-Q4)"}' | jq
    ```

2. Despliega la nueva `apiKey` en el gestor de secretos de tu producto.
3. Revoca el cliente anterior por su ID:

    ```bash
    curl -s -X DELETE https://billing.example.com/v1/admin/products/acme-app/api-clients/<OLD_CLIENT_ID> \
      -H "Authorization: Bearer $KESHIER_ADMIN_API_KEY"
    ```

!!! tip "Capa de seguridad intercambiable"
    La validación de API Keys está aislada dentro del paquete `security` (`ApiKeyAuth` y `SecurityConfig`). Si tu organización adopta posteriormente JWT firmados o tokens emitidos por una plataforma, el mecanismo de autenticación puede sustituirse sin modificar los servicios de dominio.
