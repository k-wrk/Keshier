# Webhooks y Reconciliación

Keshier procesa los webhooks de los proveedores de pago mediante un **pipeline asíncrono respaldado por PostgreSQL** — sin necesidad de un broker de mensajería externo — combinado con un **reconciliador programado** para garantizar la consistencia eventual.

---

## Pipeline de webhooks entrantes

![Pipeline de webhooks entrantes](../assets/diagrams/webhook-pipeline.svg)

### Garantías clave

- **Recepción HTTP mínima:** el endpoint de webhook valida la firma criptográfica sobre el **cuerpo sin procesar de la solicitud**, persiste el evento en `webhook_event` y responde inmediatamente `200 OK`. Nunca vuelve a llamar al proveedor dentro de la solicitud HTTP, evitando timeouts y reintentos.
- **Deduplicación:** `UNIQUE (provider_account_id, event_id)` descarta silenciosamente las entregas duplicadas (respondiendo `200 OK`).
- **Protección contra eventos fuera de orden:** el worker obtiene el último `SubscriptionSnapshot` del proveedor en el momento del procesamiento y solo lo aplica si `snapshot.providerUpdatedAt >= subscription.source_event_at`. Un webhook retrasado nunca puede sobrescribir un estado más reciente.
- **Concurrencia horizontal:** múltiples réplicas de Keshier pueden ejecutar workers simultáneamente usando `FOR UPDATE SKIP LOCKED` de PostgreSQL.
- **Reintentos automáticos y dead-lettering:** los eventos fallidos incrementan `attempts`, registran `last_error` y se reprograman con retroceso exponencial mediante `next_attempt_at`. Tras superar `max_attempts`, el estado pasa a `failed` para generar alertas e inspección manual.

---

## Ciclo de vida de `webhook_event`

```text
received ──▶ processed
         ──▶ failed    (tras max_attempts; inspecciona y reintenta en /admin/webhooks o POST /v1/admin/webhooks/{id}/retry)
         ──▶ ignored   (tipo de evento irrelevante para el estado de facturación)
```

!!! note "Por qué no existe un estado `processing`"
    El worker mantiene un bloqueo a nivel de fila (`FOR UPDATE SKIP LOCKED`) dentro de la transacción de base de datos durante todo el procesamiento. Si un contenedor falla a mitad de ejecución, PostgreSQL libera el bloqueo automáticamente y el evento vuelve a estar disponible de inmediato para otro worker — sin trabajos atascados.

---

## Reconciliación programada

Los webhooks pueden perderse ocasionalmente durante incidentes de red o caídas del proveedor. El **Reconciliador** de Keshier actúa como red de seguridad:

1. Se ejecuta según la programación cron configurada en `KESHIER_RECONCILE_CRON` (por defecto: `0 0 4 * * *`).
2. Adquiere un bloqueo consultivo de PostgreSQL (`pg_try_advisory_lock`) para que solo **una instancia** ejecute la reconciliación en despliegues con múltiples réplicas.
3. Para cada `provider_account` activa, llama a `provider.listSubscriptions(account, since)`.
4. Aplica cualquier diferencia detectada usando el mismo pipeline idempotente de instantáneas `SubscriptionSyncService`.
5. Marca las suscripciones activas locales que el proveedor ya no reconoce (registra logs/alertas sin eliminar filas silenciosamente).

!!! tip "Reconciliación bajo demanda y reintento de webhooks"
    Puedes lanzar una reconciliación en cualquier momento desde el **[Panel de Administración](admin-dashboard.md)** (**Overview → Run Reconcile**) o mediante `POST /v1/admin/reconcile`. Los webhooks en estado `failed` o `ignored` también se pueden inspeccionar (payload + `lastError`) y volver a encolar con **Webhooks → Retry** o `POST /v1/admin/webhooks/{id}/retry`.

---

## Observabilidad y recomendaciones de alertas

Monitoriza las siguientes señales en producción:

- **Profundidad y antigüedad de la cola:** recuento de filas de `webhook_event` con `status = 'received'` y antigüedad de la fila pendiente más antigua (alerta si la más antigua > 5 minutos).
- **Eventos fallidos:** alerta siempre que `COUNT(*) WHERE status = 'failed' > 0`.
- **Desviación de reconciliación:** correcciones frecuentes durante la reconciliación indican un endpoint de webhook roto o mal configurado en el proveedor.
- **Logs estructurados:** en el perfil `production`, los logs se emiten como JSON (`logstash`) con `webhookEventId`, `provider`, `account` y `subscriptionId`.

---

## Fase 2: Eventos salientes (Hoja de ruta)

En el MVP actual, los productos consultan `GET /entitlements` con una caché corta. La entrega saliente de webhooks firmados con HMAC (`Keshier → Product` mediante una tabla transaccional `outbox_event`) está planificada para la **Fase 2** para productos que necesiten revocación instantánea de acceso al cancelar.
