# Webhooks & Reconciliation

Keshier processes payment provider webhooks through a **PostgreSQL-backed asynchronous pipeline** — no external message broker required — paired with a **scheduled reconciler** to guarantee eventual consistency.

---

## Inbound Webhook Pipeline

![Inbound Webhook Pipeline](../assets/diagrams/webhook-pipeline.svg)

### Key Guarantees

- **Minimal HTTP reception:** the webhook endpoint validates the cryptographic signature on the **raw request body**, persists the event in `webhook_event`, and immediately responds `200 OK`. It never calls back to the provider inside the HTTP request, preventing timeouts and retries.
- **Deduplication:** `UNIQUE (provider_account_id, event_id)` silently discards duplicate deliveries (responding `200 OK`).
- **Out-of-order protection:** the worker fetches the latest `SubscriptionSnapshot` from the provider at processing time and only applies it if `snapshot.providerUpdatedAt >= subscription.source_event_at`. A delayed webhook can never overwrite newer state.
- **Horizontal concurrency:** multiple Keshier replicas can run workers concurrently using PostgreSQL's `FOR UPDATE SKIP LOCKED`.
- **Automatic retries & dead-lettering:** failed events increment `attempts`, record `last_error`, and reschedule with exponential backoff via `next_attempt_at`. After exceeding `max_attempts`, status transitions to `failed` for alerting and manual inspection.

---

## `webhook_event` Lifecycle

```text
received ──▶ processed
         ──▶ failed    (after max_attempts; inspect & retry in /admin/webhooks or POST /v1/admin/webhooks/{id}/retry)
         ──▶ ignored   (event type not relevant to billing state)
```

!!! note "Why there is no `processing` state"
    The worker holds a row-level lock (`FOR UPDATE SKIP LOCKED`) inside the database transaction for the duration of processing. If a container crashes mid-flight, PostgreSQL releases the lock automatically and the event immediately becomes eligible for another worker — no stuck jobs.

---

## Scheduled Reconciliation

Webhooks can occasionally be dropped during network incidents or provider outages. Keshier's **Reconciler** acts as a safety net:

1. Runs on the cron schedule configured by `KESHIER_RECONCILE_CRON` (default: `0 0 4 * * *`).
2. Acquires a PostgreSQL advisory lock (`pg_try_advisory_lock`) so only **one instance** runs reconciliation in multi-replica deployments.
3. For each active `provider_account`, calls `provider.listSubscriptions(account, since)`.
4. Applies any detected differences using the same idempotent `SubscriptionSyncService` snapshot pipeline.
5. Flags local active subscriptions that the provider no longer recognizes (logs/alerts without silently deleting rows).

!!! tip "On-Demand Reconciliation & Webhook Retries"
    You can trigger reconciliation at any time from the **[Admin Dashboard](admin-dashboard.md)** (**Overview → Run Reconcile**) or via `POST /v1/admin/reconcile`. Failed or ignored webhook events can also be inspected (payload + `lastError`) and requeued via **Webhooks → Retry** or `POST /v1/admin/webhooks/{id}/retry`.

---

## Observability & Alerting Recommendations

Monitor the following signals in production:

- **Queue depth & age:** count of `webhook_event` rows with `status = 'received'` and age of the oldest pending row (alert if oldest > 5 minutes).
- **Failed events:** alert whenever `COUNT(*) WHERE status = 'failed' > 0`.
- **Reconciliation drift:** frequent corrections during reconciliation indicate a broken or misconfigured webhook endpoint at the provider.
- **Structured logs:** in `production` profile, logs are emitted as JSON (`logstash`) with `webhookEventId`, `provider`, `account`, and `subscriptionId`.

---

## Phase 2: Outbound Events (Roadmap)

In the current MVP, products pull `GET /entitlements` with a short cache. Outbound HMAC-signed webhook delivery (`Keshier → Product` via a transactional `outbox_event` table) is planned for **Phase 2** for products that need instant access revocation on cancellation.
