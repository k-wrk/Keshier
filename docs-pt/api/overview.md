# Convenções da API e Erros

O Keshier expõe duas superfícies HTTP:

1. **API de Produto (`/v1/**`)** — autenticada com `Authorization: Bearer <api_key>`, chamada pelos backends dos seus produtos.
2. **Webhooks de Provedores (`/webhooks/{provider}/{account}`)** — endpoints públicos autenticados pela assinatura criptográfica do provedor de pagamento.

---

## Convenções Gerais

- **Nomenclatura JSON:** todos os campos de requisição e resposta utilizam `camelCase`.
- **Timestamps:** formato ISO-8601 em UTC (por exemplo, `2027-03-01T00:00:00Z`).
- **Valores monetários:** inteiros em unidades menores (`amountMinor`) acompanhados de um código de moeda ISO-4217 (`currency`) (por exemplo, `2990` + `"BRL"` = R\$ 29,90). Números de ponto flutuante nunca são utilizados.
- **IDs de clientes:** **ULID** de 26 caracteres gerado pelo Keshier.
- **IDs internos de recursos:** UUIDs padrão (`plan_price.id`, `subscription.id`).

---

## OpenAPI Interativo e Swagger UI

O Keshier gera automaticamente uma especificação **OpenAPI 3** a partir dos seus controllers:

- **Swagger UI:** `GET /swagger-ui.html`
- **OpenAPI JSON:** `GET /v3/api-docs`
- **OpenAPI YAML:** `GET /v3/api-docs.yaml`

---

## Idempotência (`Idempotency-Key`)

Todos os endpoints de escrita de produtos (`POST` e `PATCH` sob `/v1/**`, excluindo `/v1/admin/**`) suportam um cabeçalho opcional `Idempotency-Key`:

```http
Idempotency-Key: checkout-order-98765
```

- **Mesma chave + mesmo payload:** o Keshier reproduz a resposta `2xx` em cache com `Idempotency-Replayed: true` (válida por `KESHIER_IDEMPOTENCY_TTL_HOURS`, padrão `24` horas).
- **Mesma chave + payload ou endpoint diferente:** o Keshier retorna `409 Conflict` (`code: "idempotency_key_reused"`).

---

## Respostas de Erro (RFC 9457)

Todos os erros seguem o padrão **RFC 9457 Problem Details** (`Content-Type: application/problem+json`) com um campo `code` legível por máquina e um URN em `type`:

```json
{
  "type": "urn:keshier:error:plan_not_found",
  "title": "Not Found",
  "status": 404,
  "detail": "Active plan not found: enterprise_v2",
  "code": "plan_not_found"
}
```

### Erros de Validação (`400 Bad Request`)

Quando a validação do corpo da requisição falha, `code` é `validation_failed` e um mapa `errors` lista cada campo inválido:

```json
{
  "type": "urn:keshier:error:validation_failed",
  "title": "Bad Request",
  "status": 400,
  "detail": "Validation failed",
  "code": "validation_failed",
  "errors": {
    "email": "must be a well-formed email address"
  }
}
```

### Códigos de Status e Códigos de Erro Comuns

| Status HTTP | Exemplo de `code` | Significado |
| :--- | :--- | :--- |
| `400` | `validation_failed`, `invalid_interval`, `invalid_segment`, `invalid_status`, `not_per_seat_plan`, `capability_not_supported`, `unsupported_provider` | Requisição malformada, capacidade não suportada ou parâmetro inválido. |
| `401` | — | Cabeçalho `Authorization: Bearer <api_key>` ausente ou inválido. |
| `403` | `forbidden` | A chave de API não pertence ao `{product}` solicitado. |
| `404` | `customer_not_found`, `plan_not_found`, `plan_price_not_found`, `subscription_not_found` | O recurso solicitado não existe (ou pertence a outro produto). |
| `409` | `conflict` | Conflito com o estado atual do recurso (por exemplo, e-mail já em uso). |
| `5xx` | — | Falha inesperada no servidor ou no provedor upstream; seguro para repetir chamadas idempotentes. |
