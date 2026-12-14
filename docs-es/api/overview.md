# Convenciones de la API y Errores

Keshier expone dos superficies HTTP:

1. **API de Producto (`/v1/**`)** — autenticada con `Authorization: Bearer <api_key>`, invocada por los backends de tus productos.
2. **Webhooks de Proveedores (`/webhooks/{provider}/{account}`)** — endpoints públicos autenticados mediante la firma criptográfica del proveedor de pagos.

---

## Convenciones generales

- **Nomenclatura JSON:** todos los campos de solicitud y respuesta usan `camelCase`.
- **Marcas de tiempo:** ISO-8601 en UTC (p. ej., `2027-03-01T00:00:00Z`).
- **Importes monetarios:** enteros en unidades mínimas (`amountMinor`) acompañados de un código de divisa ISO-4217 `currency` (p. ej., `2990` + `"BRL"` = R\$ 29.90). Nunca se utilizan números de punto flotante.
- **IDs de cliente:** **ULID** de 26 caracteres generado por Keshier.
- **IDs de recursos internos:** UUIDs estándar (`plan_price.id`, `subscription.id`).

---

## OpenAPI interactivo y Swagger UI

Keshier genera automáticamente una especificación **OpenAPI 3** a partir de sus controladores:

- **Swagger UI:** `GET /swagger-ui.html`
- **OpenAPI JSON:** `GET /v3/api-docs`
- **OpenAPI YAML:** `GET /v3/api-docs.yaml`

---

## Idempotencia (`Idempotency-Key`)

Todos los endpoints de producto de escritura (`POST` y `PATCH` bajo `/v1/**`, excluyendo `/v1/admin/**`) admiten una cabecera opcional `Idempotency-Key`:

```http
Idempotency-Key: checkout-order-98765
```

- **Misma clave + mismo payload:** Keshier reproduce la respuesta `2xx` almacenada en caché con `Idempotency-Replayed: true` (válida durante `KESHIER_IDEMPOTENCY_TTL_HOURS`, por defecto `24` horas).
- **Misma clave + payload o endpoint distinto:** Keshier devuelve `409 Conflict` (`code: "idempotency_key_reused"`).

---

## Respuestas de error (RFC 9457)

Todos los errores siguen **RFC 9457 Problem Details** (`Content-Type: application/problem+json`) con un `code` legible por máquina y un URN `type`:

```json
{
  "type": "urn:keshier:error:plan_not_found",
  "title": "Not Found",
  "status": 404,
  "detail": "Active plan not found: enterprise_v2",
  "code": "plan_not_found"
}
```

### Errores de validación (`400 Bad Request`)

Cuando falla la validación del cuerpo de la solicitud, `code` es `validation_failed` y un mapa `errors` lista cada campo inválido:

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

### Códigos de estado y códigos de error comunes

| Estado HTTP | Ejemplo de `code` | Significado |
| :--- | :--- | :--- |
| `400` | `validation_failed`, `invalid_interval`, `invalid_segment`, `invalid_status`, `not_per_seat_plan`, `capability_not_supported`, `unsupported_provider` | Solicitud mal formada, capacidad no soportada o parámetro inválido. |
| `401` | — | Falta `Authorization: Bearer <api_key>` o no es válido. |
| `403` | `forbidden` | La API Key no pertenece al `{product}` solicitado. |
| `404` | `customer_not_found`, `plan_not_found`, `plan_price_not_found`, `subscription_not_found` | El recurso solicitado no existe (o pertenece a otro producto). |
| `409` | `conflict` | Conflicto con el estado actual del recurso (p. ej., correo electrónico ya en uso). |
| `5xx` | — | Error inesperado del servidor o del proveedor externo; es seguro reintentar llamadas idempotentes. |
