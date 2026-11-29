# Decisiones Arquitectónicas (ADR)

Esta página registra las decisiones arquitectónicas clave tomadas para Keshier, junto con preguntas abiertas y la hoja de ruta futura.

---

## Decisiones tomadas (ADR)

| ID | Decisión | Justificación |
| :--- | :--- | :--- |
| **D1** | **Servicio independiente** compartido por múltiples productos | Centraliza la facturación sin acoplarla a ninguna aplicación concreta. |
| **D2** | **Kotlin + Spring Boot** | El ecosistema maduro (Flyway, Security, Actuator, Testcontainers) supera el consumo de memoria marginalmente menor de frameworks más ligeros. |
| **D3** | **PostgreSQL** (no NoSQL/Firestore) | Integridad relacional, informes entre productos, migraciones de Flyway y portabilidad en la nube. |
| **D4** | **Despliegue portable** (Docker + PostgreSQL estándar) | Cambia de proveedor de alojamiento sin reescribir código. |
| **D5** | **Multiproveedor** detrás de `BillingProvider` | Stripe primero; PayPal, PagSeguro y otros después sin tocar los productos. |
| **D6** | **El proveedor es la fuente de verdad**; Keshier actúa como espejo | Elimina divergencias en el libro de facturación. |
| **D7** | **Sincronización por instantáneas** en lugar de diferencias de eventos | Resiliente ante webhooks duplicados y fuera de orden. |
| **D8** | **Colas respaldadas por PostgreSQL** (`FOR UPDATE SKIP LOCKED`) | Sin dependencia de brokers externos; se ejecuta de forma idéntica en cualquier lugar. |
| **D9** | **Outbox transaccional** para notificaciones salientes *(Fase 2, ver D24)* | Atomicidad entre los cambios de estado y las notificaciones a los productos. |
| **D10** | **Suscripciones independientes y acumulativas** por cliente | Los clientes pueden combinar múltiples tipos de suscripción con ciclos de vida independientes. |
| **D11** | **`plan` y `plan_price` separados** | Las variaciones de divisa, intervalo y proveedor no multiplican los tipos de plan. |
| **D12** | **Relación 1:1 entre suscripción del proveedor y suscripción de Keshier** | Cancelación independiente limpia y mapeo sencillo. |
| **D13** | ~~Cliente por producto~~ **Reemplazada por D21** | Sustituida una vez establecida la cuenta de cliente global única. |
| **D14** | **Modelo unificado B2C y B2B** (`segment`, `billing_model`, `quantity`, `collection_method`) | Evita mantener dos sistemas de facturación separados. |
| **D15** | **Entitlements agregados en Keshier** con reglas de combinación por límite | Los productos solo consumen el resultado final. |
| **D16** | **Entidad `provider_account`** en lugar de cadenas simples de proveedor | Soporta una o múltiples cuentas por proveedor sin complicaciones. |
| **D17** | **`text` + `CHECK`** en lugar de `ENUM` de PostgreSQL | Simplifica la evolución del esquema en migraciones de Flyway. |
| **D18** | **Enteros en unidades mínimas** + divisa ISO-4217 | Evita errores de redondeo de punto flotante. |
| **D19** | **Repositorio dedicado** independiente de los productos | Ciclo de vida de lanzamientos y CI/CD separados. |
| **D20** | **Infraestructura aislada** | Las credenciales de pago nunca comparten servidores ni archivos `.env` con las aplicaciones de producto. |
| **D21** | **Cliente global con ULID generado por Keshier** y correo electrónico único | Un cliente y método de pago compartidos entre todos los productos. |
| **D22** | **Aislamiento estricto por producto** por cliente de API | Los clientes compartidos nunca filtran suscripciones entre productos. |
| **D23** | **"Licencia" = derecho de acceso** (sin claves de licencia) | Los productos consultan `GET /entitlements` y aplican el control localmente. |
| **D24** | **MVP sin eventos salientes** | Los productos consultan `GET /entitlements` con caché corta; el despachador de outbox llega en la Fase 2. |
| **D25** | **Keshier gestiona la generación de ULID** | Garantiza un único ID canónico de cliente en todos los productos. |
| **D26** | **Sin portal de facturación propio** | Cancelación mediante API; recuperación de pagos fallidos gestionada por correos/Smart Retries del proveedor. |
| **D27** | **Alcance de MVP ajustado** | Sin tabla de facturas, sin portal, sin outbox, sin tabla `checkout_session` (`client_reference_id` + metadatos vinculan los webhooks directamente). |

---

## Preguntas abiertas y consideraciones futuras

| ID | Tema | Impacto | Dirección actual |
| :--- | :--- | :--- | :--- |
| **Q1** | **Topología de cuentas de Stripe** (única vs. por producto/país) | Contabilidad, riesgo, impuestos | `provider_account` soporta ambas; una sola cuenta es el valor predeterminado natural con clientes globales (D21). |
| **Q2** | **Facturación fiscal (NF-e / NFS-e)** | Cumplimiento fiscal | Mantener fuera de Keshier; integrar un emisor fiscal dedicado mediante eventos de facturas pagadas. |
| **Q3** | **Precios B2B por asiento vs. tarifa plana por organización** | Manejo de `quantity` | Ambos se admiten mediante `billing_model`. |
| **Q4** | **Política de prorrateo** | Importe cobrado en cambios a mitad de ciclo | Seguir los valores predeterminados del proveedor y documentarlos claramente. |
| **Q5** | **Gestión de cobros fallidos (*Dunning*)** | Recuperación de ingresos | Delegar al proveedor (p. ej., Stripe Smart Retries); Keshier refleja `past_due` + días de gracia. |
| **Q6** | **Pruebas gratuitas y cupones** | Catálogo | Pospuesto; la columna `trial_end` ya existe en `subscription`. |
| **Q7** | **Reembolsos** | Flujos de soporte | Realizados en el panel del proveedor; Keshier refleja el estado resultante. |
| **Q8** | **Retención de datos / LGPD** | Cumplimiento | Purgar `webhook_event.payload` después de 30–90 días conservando los metadatos. |
| **Q9** | **Cabecera `Idempotency-Key` en la API** | Reintentos seguros de productos | Mejora post-MVP. |
| **Q10** | **Múltiples endpoints de webhook por producto** | Entrega de outbox en Fase 2 | Empezar con un endpoint por producto; añadir tabla `outbox_delivery` si es necesario. |
| **Q14** | **Conversión multidivisa** | Informes | Sin conversión automática; cada precio permanece en su divisa nativa. |
| **Q15** | **Pix / Boleto recurrente** | Estados de confirmación asíncronos | Implementar junto con el adaptador de PagSeguro / PagBank. |
| **Q16** | **Dominio de producción** (`billing.<domain>`) | Migraciones sin tiempo de inactividad | Definir antes de registrar webhooks de producción. |

---

## Hoja de ruta

1. **MVP *(Completado)*:** Base de Gradle/Spring Boot 4, migraciones de Flyway, autenticación por API Key, adaptador de Stripe, worker de webhooks entrantes, sincronización por instantáneas, entitlements agregados y reconciliación programada.
2. **Endurecimiento para producción:** Pruebas de copia de seguridad/restauración, paneles de Prometheus, alertas de colas y fallos, y runbooks operativos.
3. **Segundo proveedor de pagos:** Implementar PayPal o PagSeguro/PagBank para validar la abstracción `BillingProvider` de extremo a extremo.
4. **Fase 2 — Eventos salientes:** Despachador transaccional `outbox_event` con webhooks firmados con HMAC (`entitlements.changed`) para revocación instantánea de acceso.
