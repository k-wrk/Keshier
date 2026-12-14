# Suscripciones y Entitlements

Keshier refleja cada suscripción del proveedor de pagos y expone un único endpoint agregado de **entitlements** para que tu aplicación nunca tenga que reimplementar reglas de facturación.

---

## Suscripciones acumulativas e independientes

Dentro de un producto, un cliente puede mantener **múltiples suscripciones independientes** al mismo tiempo (por ejemplo, un plan base más un plan adicional o *add-on*).

- Cada suscripción se mapea **1:1** con una suscripción en el proveedor de pagos (`UNIQUE (provider_account_id, provider_ref)`).
- Cada suscripción tiene su propio ciclo de facturación y ciclo de vida de cancelación independiente.
- Un cliente **no puede** mantener dos suscripciones activas al exactamente mismo `plan` al mismo tiempo — garantizado mediante un índice único parcial sobre `(customer_id, plan_id)` para estados activos (`active`, `trialing`, `past_due`, `paused`).

---

## Estados del ciclo de vida de una suscripción

| Estado | ¿Activa (*Live*)? | ¿Concede acceso? | Significado |
| :--- | :---: | :---: | :--- |
| `incomplete` | No | No | El pago inicial aún no se ha completado. |
| `trialing` | Sí | **Sí** | Período de prueba activo. |
| `active` | Sí | **Sí** | Pagada y al corriente. |
| `past_due` | Sí | **Condicional** | Pago fallido; concede acceso hasta `plan.past_due_grace_days` días mientras el proveedor reintenta el cobro. |
| `paused` | Sí | No | La suscripción está pausada temporalmente. |
| `canceled` | No | No | La suscripción ha sido cancelada y finalizada. |
| `expired` | No | No | La suscripción terminó de forma natural sin renovación. |

!!! info "Período de gracia para suscripciones `past_due`"
    Cuando falla un pago de renovación, el proveedor marca la suscripción como `past_due` e inicia reintentos inteligentes. Keshier continúa concediendo acceso durante `plan.past_due_grace_days` días para que los usuarios legítimos no pierdan el acceso bruscamente mientras se reintenta el cobro en su tarjeta.

---

## Definir `features` del plan (JSON de Entitlements)

En lugar de escribir `if (plan == "pro")` en el código de tu app, declara en el JSON `features` qué desbloquea cada plan. Tu aplicación solo consulta `GET /entitlements` y lee los permisos agregados.

```json
{
  "flags": {
    "no_ads": true,
    "export_hd": true
  },
  "limits": {
    "max_projects": { "value": 10, "merge": "sum" },
    "max_resolution": { "value": 2160, "merge": "max" }
  }
}
```

- **`flags`** — Interruptores booleanos (`true`/`false`) con los nombres que tu aplicación necesite. Si un cliente tiene varias suscripciones activas (p. ej., plan base + add-on), la flag será `true` si **cualquier** plan activo la concede.
- **`limits`** — Cuotas numéricas, cada una con un entero `value` y una estrategia `merge` que define cómo Keshier combina los valores cuando el cliente tiene varias suscripciones activas en el mismo producto:

| `merge` | Comportamiento | Ejemplo |
| :--- | :--- | :--- |
| `"sum"` | **Suma** los valores | Plan Pro (`10` proyectos) + Add-on (`+5` proyectos) → **`15`** |
| `"max"` | Mantiene el valor **más alto** | Basic (`1080`p) + Pro (`2160`p) → **`2160`** |
| `"min"` | Mantiene el valor **más bajo** | Menor intervalo/límite entre planes |

*(En planes `per_seat`, Keshier también suma automáticamente `subscription.quantity` en `limits.seats`.)*

---

## Entitlements agregados (`GET /entitlements`)

El punto de integración principal de tu producto es:

```http
GET /v1/products/{product}/customers/{customerId}/entitlements
```

Respuesta de ejemplo:

```json
{
  "customerId": "01J9ZQ3X8K4M2N7P5R6T0VWXYZ",
  "hasAccess": true,
  "validUntil": "2027-03-01T00:00:00Z",
  "subscriptions": [
    {
      "id": "3c1e7b44-9a2d-4c88-a76f-11b82f9d4c21",
      "plan": "b2b_team",
      "status": "active",
      "seats": 120,
      "currentPeriodEnd": "2027-03-01T00:00:00Z",
      "cancelAtPeriodEnd": false
    }
  ],
  "features": {
    "flags": {
      "team_dashboard": true,
      "export_hd": true
    },
    "limits": {
      "seats": 120,
      "extra_projects": 10
    }
  }
}
```

### Reglas de agregación

1. **Suscripciones elegibles:** solo las suscripciones en estado `active`, `trialing` o dentro de `past_due_grace_days` en estado `past_due` contribuyen a los entitlements.
2. **`hasAccess`:** `true` si existe al menos una suscripción elegible; en caso contrario, `false`.
3. **`validUntil`:** el `current_period_end` más tardío entre todas las suscripciones elegibles.
4. **`features.flags`:** unión booleana de todos los planes elegibles (`true` si algún plan activo concede la bandera).
5. **`features.limits`:** combinados usando la regla `merge` declarada en cada límite (`sum`, `max` o `min`).
6. **`seats`:** rellenado a partir de `subscription.quantity` en planes `per_seat`.

---

## Gestión de suscripciones mediante la API

| Acción | Endpoint | Notas |
| :--- | :--- | :--- |
| **Cancelar** | `POST .../subscriptions/{id}/cancel` | Por defecto usa `{"atPeriodEnd": true}` para que el cliente mantenga el acceso hasta el final del período pagado. |
| **Reanudar** | `POST .../subscriptions/{id}/resume` | Revierte una cancelación programada para el final del período. |
| **Actualizar asientos** | `PATCH .../subscriptions/{id}` | Actualiza `quantity` (`>= 1`). Solo permitido en planes `per_seat` cuando el proveedor soporta `Capability.SEATS`. |

Todas las operaciones de modificación llaman primero al proveedor, obtienen inmediatamente la instantánea actualizada y sincronizan el espejo local de Keshier antes de devolver el `SubscriptionDto` actualizado.

---

## Estrategia de caché recomendada

!!! tip "Almacena en caché los entitlements brevemente en tu producto"
    En el tráfico normal de la aplicación, almacena en caché la respuesta de `GET /entitlements` en el backend de tu producto durante **unos pocos minutos** (p. ej., 2–5 minutos en Redis o en memoria).

    **Excepción:** en la página de destino `successUrl` posterior al checkout, omite la caché para que el usuario vea su nuevo acceso tan pronto como el webhook termine de procesarse.
