# Clientes y ULID

Keshier mantiene un **único directorio global de clientes** compartido entre todos tus productos. Un cliente representa a una persona física (B2C) o al titular de facturación de una organización (B2B).

---

## Por qué Keshier genera el ULID

Cuando un usuario se registra en cualquiera de tus productos, ese producto **no** inventa un ID de facturación. En su lugar, Keshier genera un **ULID de 26 caracteres** (*Universally Unique Lexicographically Sortable Identifier*) y lo vincula a la dirección de correo electrónico normalizada en minúsculas del cliente.

Esto garantiza que:

- Una persona tiene **exactamente la misma identidad de facturación** en todos tus productos.
- Un único registro de cliente (y método de pago guardado) en el proveedor de pagos puede servir a múltiples productos.
- Se evitan clientes duplicados para el mismo correo electrónico a nivel de base de datos (`UNIQUE (email)`).

---

## Flujo de integración

![Flujo de integración de cliente ULID](../assets/diagrams/customer-ulid-flow.svg)

1. Cuando un usuario se registra o inicia una compra, tu backend llama a `POST /v1/customers` con su correo electrónico.
2. `POST /v1/customers` es **idempotente**: si ya existe un cliente con ese correo electrónico, Keshier devuelve el ULID existente; en caso contrario, crea un nuevo cliente y devuelve el nuevo ULID.
3. Tu producto guarda ese ULID en su propia tabla `users` (u `organizations`) como una columna única e indexada y lo utiliza en todas las llamadas futuras (`checkout-sessions`, `subscriptions`, `entitlements`).

!!! note "Los ULID no son secretos"
    El ULID de un cliente es un identificador, no una credencial. El acceso a los datos del cliente está protegido por la cabecera `Authorization: Bearer <api_key>` de tu producto y el aislamiento por producto.

---

## Normalización de correo electrónico e identidad

- Los correos electrónicos siempre se recortan y normalizan a **minúsculas** antes de buscarlos o almacenarlos.
- El correo electrónico es la identidad canónica — Keshier no realiza fusiones automáticas de cuentas.
- Puedes actualizar el correo electrónico, nombre, identificación fiscal (`taxId`) o país de un cliente en cualquier momento mediante `PATCH /v1/customers/{id}`.

---

## Mapeo de clientes en el proveedor

Cuando un cliente inicia su primer checkout en una cuenta de proveedor determinada (p. ej., `stripe/main`), Keshier automáticamente:

1. Comprueba `customer_provider_ref` para `(customer_id, provider_account_id)`.
2. Si no existe, llama a `provider.ensureCustomer(...)` para crear el cliente en el proveedor.
3. Guarda el mapeo `(customer_id, provider_account_id, provider_customer_id)` para que futuros checkouts reutilicen el mismo cliente en el proveedor.

Tu producto nunca necesita conocer ni almacenar IDs `cus_...` de Stripe ni de ningún otro proveedor.
