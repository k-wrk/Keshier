# Despliegue en Producción

Keshier está diseñado para ejecutarse **en cualquier lugar** que ofrezca Docker y PostgreSQL — AWS, GCP, Fly.io, Railway, DigitalOcean, Render o servidores dedicados (*bare metal*) — sin ninguna dependencia de un proveedor cloud.

---

## Requisitos de infraestructura

| Componente | Requisito |
| :--- | :--- |
| **Aplicación** | Contenedor Docker (`Dockerfile` incluido). Asigna al menos **1 GB de RAM** para la JVM (se recomiendan **2 GB**). Admite 1 o más réplicas. |
| **Base de datos** | PostgreSQL 16+ gestionado con **copias de seguridad automáticas** y **recuperación a un punto en el tiempo (PITR)** en la misma región/red que la aplicación. |
| **Secretos** | Claves de API de proveedores, secretos de firma de webhooks y contraseña de la BD inyectados mediante variables de entorno o archivos montados (`file:/path`). Nunca integrados en imágenes ni confirmados en Git. |
| **TLS** | Terminado en tu balanceador de carga o proxy inverso con un certificado válido. |
| **Dominio** | Nombre de host dedicado y estable (p. ej., `billing.example.com`) usado tanto por los productos como por las configuraciones de webhooks de los proveedores. |
| **Logs** | JSON estructurado (`logstash`) escrito en `stdout` cuando `SPRING_PROFILES_ACTIVE=production`. |
| **Comprobaciones de salud** | Configura sondas de actividad y disponibilidad en `GET /actuator/health/liveness` y `GET /actuator/health/readiness`. |

---

## Aislamiento de seguridad

!!! warning "Ejecuta Keshier en infraestructura dedicada"
    Keshier debe ejecutarse en su propio contenedor/servicio y base de datos aislados — sin compartir nunca servidores, bases de datos ni archivos `.env` con las aplicaciones de producto. Los secretos de los proveedores de pago permanecen estrictamente confinados en Keshier.

---

## Escalado multi-instancia

Ejecutar múltiples réplicas de Keshier detrás de un balanceador de carga es seguro de fábrica:

- **API HTTP:** completamente sin estado (*stateless*).
- **Worker de webhooks:** utiliza `FOR UPDATE SKIP LOCKED` de PostgreSQL, por lo que múltiples réplicas procesan distintas filas sin contención.
- **Reconciliador programado:** utiliza un bloqueo consultivo de PostgreSQL (`pg_try_advisory_lock`) para que solo una réplica ejecute cada ciclo de reconciliación.

---

## Reglas de portabilidad

| Regla | Beneficio |
| :--- | :--- |
| Contenedorizado + configuración por variables de entorno | Se ejecuta de forma idéntica en cualquier plataforma de contenedores |
| PostgreSQL estándar (sin extensiones propietarias) | Migra mediante `pg_dump`/restauración o replicación lógica |
| Migraciones de Flyway desde el primer día | Esquema reproducible en cualquier entorno |
| Cola respaldada por PostgreSQL (`webhook_event`) | Sin dependencia de SQS, Pub/Sub o Kafka gestionado |
| `EnvSecretResolver` (variables de entorno + `file:`) | Se conecta a cualquier gestor de secretos sin cambios de código |
| Capa `security` aislada | Sustituye API Keys por JWT o tokens de plataforma limpiamente |

---

## Migración de proveedores de alojamiento

Como tanto tus productos como los proveedores de pago apuntan a `billing.example.com`:

1. Aprovisiona PostgreSQL en el nuevo host, restaura un volcado de prueba y verifica Flyway (`flyway validate`).
2. Inicia Keshier en el nuevo host apuntando a la nueva base de datos (sin recibir aún webhooks).
3. Durante una breve ventana de corte: pausa el worker en el host antiguo, ejecuta el `pg_dump` final o la sincronización de replicación lógica y restaura.
4. Cambia el DNS de `billing.example.com` al nuevo host.
5. Mantén el host antiguo disponible durante unos días; la reconciliación programada cubre automáticamente cualquier brecha en casos límite.
