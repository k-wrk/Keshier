# Introducción

**Keshier** es un servicio independiente de facturación y suscripciones multiproducto y multiproveedor construido con **Kotlin**, **Spring Boot 4 (Java 25)** y **PostgreSQL**.

Su objetivo principal es simple: **desacoplar tus aplicaciones de los proveedores de pago**. Los productos que se integran con Keshier nunca importan SDKs de Stripe, PayPal o PagSeguro, nunca almacenan claves de API de proveedores de pago y nunca procesan webhooks de proveedores. Se comunican exclusivamente con la API `/v1` de Keshier.

---

## Qué hace Keshier

- **Gestiona tu catálogo de facturación** — productos, planes y precios entre múltiples proveedores, divisas e intervalos de facturación.
- **Mantiene un directorio global de clientes** — genera un único **ULID** por persona u organización identificada por correo electrónico, compartido entre todos tus productos.
- **Crea sesiones de checkout alojado** — delega la captura de tarjetas al proveedor y devuelve una URL de redirección a tu aplicación.
- **Ingiere y normaliza webhooks** — valida las firmas de los proveedores, deduplica eventos en PostgreSQL y sincroniza el estado de las suscripciones de forma asíncrona.
- **Refleja el estado de las suscripciones** — mantiene una réplica consultable y auditable de las suscripciones tratando siempre al proveedor de pago como la fuente de verdad.
- **Calcula entitlements agregados** — responde a *"¿a qué tiene acceso este cliente en este producto?"* mediante `GET /entitlements`.
- **Reconcilia periódicamente** — ejecuta sincronizaciones programadas en segundo plano para detectar webhooks perdidos o desincronizaciones de estado.

---

## Qué no hace Keshier

Mantener responsabilidades acotadas hace que Keshier sea predecible y seguro de operar:

- **No almacena tarjetas (el alcance PCI permanece en el proveedor):** el checkout siempre está alojado por el proveedor (por ejemplo, Stripe Checkout).
- **No gestiona autenticación de usuarios ni contraseñas:** Keshier almacena solo un perfil mínimo de facturación (ULID, correo electrónico, nombre/identificación fiscal opcional). El inicio de sesión, las sesiones y el RBAC interno pertenecen a cada producto.
- **No emite claves de licencia:** en Keshier, el "licenciamiento" significa **derechos de acceso**. Tu aplicación consulta `GET /entitlements` y aplica las banderas (flags) y límites devueltos.
- **No emite facturas fiscales (NF-e / NFS-e):** la facturación fiscal está fuera de alcance y debe ser gestionada por un emisor fiscal dedicado que consuma eventos de facturas pagadas.
- **No aplica restricciones de funcionalidades:** Keshier devuelve `hasAccess`, `validUntil`, `flags` y `limits`; tu producto decide cómo aplicarlos en su interfaz y backend.

---

## Principios fundamentales de diseño

1. **El proveedor es la fuente de verdad.** La base de datos de Keshier es un espejo fiable y consultable, nunca un libro contable competidor.
2. **Sincronización por instantáneas, no por diferencias de eventos.** Los webhooks llegan duplicados y fuera de orden. Keshier trata los webhooks como *señales* para obtener la instantánea más reciente de la suscripción desde el proveedor.
3. **Idempotencia en todas partes.** La creación de clientes, la ingestión de webhooks, la aplicación de instantáneas y la reconciliación son todas seguras de reintentar.
4. **Dominio neutral respecto al proveedor.** Los paquetes de dominio nunca importan SDKs de proveedores. Los detalles específicos de cada proveedor viven detrás de la interfaz `BillingProvider`.
5. **Portable en la nube por defecto.** PostgreSQL estándar, contenedor Docker, configuración mediante variables de entorno y colas respaldadas por base de datos (`FOR UPDATE SKIP LOCKED`) — cero dependencias propietarias de la nube.

---

## Arquitectura de alto nivel

![Arquitectura de alto nivel de Keshier](../assets/diagrams/architecture-overview.svg)

Keshier se despliega como un **monolito modular** (un único contenedor desplegable). La API HTTP, el worker de webhooks y el reconciliador programado se ejecutan en el mismo proceso de fábrica, y pueden escalarse horizontalmente o separarse en procesos independientes sin cambios de código porque toda la coordinación ocurre a través de PostgreSQL.

---

## Próximos pasos

- ¿Listo para ejecutar Keshier en local? Ve al [Inicio rápido](quickstart.md).
- ¿Quieres ver todas las variables de entorno y las reglas de resolución de secretos? Consulta [Configuración](configuration.md).
