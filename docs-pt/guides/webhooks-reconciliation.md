# Webhooks e Reconciliação

O Keshier processa webhooks de provedores de pagamento por meio de um **pipeline assíncrono baseado em PostgreSQL** — sem necessidade de broker de mensageria externo — combinado com um **reconciliador agendado** para garantir consistência eventual.

---

## Pipeline de Webhooks Recebidos

![Pipeline de Webhooks Recebidos](../assets/diagrams/webhook-pipeline.svg)

### Garantias Principais

- **Recepção HTTP mínima:** o endpoint de webhook valida a assinatura criptográfica no **corpo bruto da requisição**, persiste o evento em `webhook_event` e responde imediatamente `200 OK`. Ele nunca faz chamadas de volta ao provedor dentro da requisição HTTP, evitando timeouts e retentativas.
- **Deduplicação:** `UNIQUE (provider_account_id, event_id)` descarta silenciosamente entregas duplicadas (respondendo `200 OK`).
- **Proteção contra eventos fora de ordem:** o worker busca o `SubscriptionSnapshot` mais recente no provedor no momento do processamento e só o aplica se `snapshot.providerUpdatedAt >= subscription.source_event_at`. Um webhook atrasado nunca pode sobrescrever um estado mais recente.
- **Concorrência horizontal:** múltiplas réplicas do Keshier podem executar workers simultaneamente usando `FOR UPDATE SKIP LOCKED` do PostgreSQL.
- **Retentativas automáticas e dead-lettering:** eventos que falham incrementam `attempts`, registram `last_error` e são reagendados com backoff exponencial via `next_attempt_at`. Após exceder `max_attempts`, o status muda para `failed` para geração de alertas e inspeção manual.

---

## Ciclo de Vida de `webhook_event`

```text
received ──▶ processed
         ──▶ failed    (após max_attempts; inspecione e reprocesse em /admin/webhooks ou POST /v1/admin/webhooks/{id}/retry)
         ──▶ ignored   (tipo de evento irrelevante para o estado de cobrança)
```

!!! note "Por que não existe um estado `processing`"
    O worker mantém um bloqueio em nível de linha (`FOR UPDATE SKIP LOCKED`) dentro da transação de banco de dados durante todo o processamento. Se um contêiner cair no meio da execução, o PostgreSQL libera o bloqueio automaticamente e o evento volta imediatamente a ficar elegível para outro worker — sem jobs travados.

---

## Reconciliação Agendada

Webhooks podem eventualmente ser perdidos durante incidentes de rede ou indisponibilidades do provedor. O **Reconciler** do Keshier atua como rede de segurança:

1. Executa no agendamento cron configurado por `KESHIER_RECONCILE_CRON` (padrão: `0 0 4 * * *`).
2. Adquire um advisory lock do PostgreSQL (`pg_try_advisory_lock`) para que apenas **uma instância** execute a reconciliação em implantações com múltiplas réplicas.
3. Para cada `provider_account` ativo, chama `provider.listSubscriptions(account, since)`.
4. Aplica quaisquer diferenças detectadas usando o mesmo pipeline idempotente de snapshots do `SubscriptionSyncService`.
5. Sinaliza assinaturas locais ativas que o provedor não reconhece mais (registra logs/alertas sem excluir linhas silenciosamente).

!!! tip "Reconciliação sob demanda e retry de webhooks"
    Você pode disparar a reconciliação a qualquer momento pelo **[Painel Administrativo](admin-dashboard.md)** (**Overview → Run Reconcile**) ou via `POST /v1/admin/reconcile`. Eventos de webhook com status `failed` ou `ignored` também podem ser inspecionados (payload + `lastError`) e reenfileirados em **Webhooks → Retry** ou via `POST /v1/admin/webhooks/{id}/retry`.

---

## Recomendações de Observabilidade e Alertas

Monitore os seguintes sinais em produção:

- **Profundidade e idade da fila:** quantidade de linhas em `webhook_event` com `status = 'received'` e idade da linha pendente mais antiga (alerte se a mais antiga > 5 minutos).
- **Eventos com falha:** alerte sempre que `COUNT(*) WHERE status = 'failed' > 0`.
- **Desvio de reconciliação (drift):** correções frequentes durante a reconciliação indicam um endpoint de webhook quebrado ou mal configurado no provedor.
- **Logs estruturados:** no perfil `production`, os logs são emitidos em JSON (`logstash`) com `webhookEventId`, `provider`, `account` e `subscriptionId`.

---

## Fase 2: Eventos de Saída (Roadmap)

No MVP atual, os produtos consultam `GET /entitlements` com um cache curto. A entrega de webhooks de saída assinados com HMAC (`Keshier → Produto` via uma tabela transacional `outbox_event`) está planejada para a **Fase 2** para produtos que precisem de revogação instantânea de acesso no momento do cancelamento.
