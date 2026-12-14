# Catálogo (Planes y Precios)

Keshier separa **lo que recibe un suscriptor** (`plan`) de **cómo paga por ello** (`plan_price`). Esto mantiene tu dominio limpio al añadir divisas, intervalos de facturación o proveedores de pago.

---

## Entidades principales del catálogo

| Entidad | Rol | Ejemplo |
| :--- | :--- | :--- |
| **Product** | Una aplicación o servicio que vende suscripciones. | `acme-app`, `studio-pro` |
| **Plan** | *Lo que obtiene el cliente*: segmento, modelo de facturación y entitlements de funcionalidades. | `b2c_pro`, `b2b_team` |
| **Plan Price** | *Cómo paga el cliente*: divisa, intervalo, importe en unidades mínimas e ID de precio del proveedor. | USD \$19.90/mes en `stripe/main` |
| **Provider Account** | Una cuenta configurada en un proveedor de pagos (credenciales resueltas mediante `secret_ref`). | `stripe/main`, `pagseguro/br` |

!!! tip "Mensual y anual son dos precios, no dos planes"
    Si tu plan **Pro** está disponible mensual y anualmente tanto en USD como en BRL, crea **un solo `plan`** (`pro`) y adjunta **cuatro filas de `plan_price`**. Tu lógica de entitlements nunca tendrá que preocuparse por qué intervalo o divisa eligió el cliente.

---

## B2C y B2B en un modelo unificado

Keshier admite suscripciones tanto individuales (B2C) como de equipos/organizaciones (B2B) sin duplicar tablas ni flujos de trabajo:

| Campo | B2C (Individuos) | B2B (Organizaciones) |
| :--- | :--- | :--- |
| **Customer** | La persona física | El titular de facturación de la organización |
| `plan.segment` | `B2C` | `B2B` |
| `plan.billing_model` | `flat` | `flat` o `per_seat` |
| `subscription.quantity` | Siempre `1` | Número de puestos/asientos (cuando es `per_seat`) |
| `subscription.collection_method` | `charge_automatically` | `charge_automatically` o `send_invoice` |
| `customer.tax_id` | Opcional | Identificación fiscal de la empresa (p. ej., CNPJ / NIF / VAT) |

La asignación de asientos (qué usuarios específicos pertenecen a una organización) permanece dentro de tu producto. Keshier simplemente le indica a tu producto cuántos asientos ha pagado la organización.

---

## Modelado de funcionalidades del plan (`features` JSONB)

Cada `plan` almacena un payload JSONB `features` que describe **banderas (flags)** booleanas y **límites (limits)** numéricos. Como un cliente puede tener múltiples suscripciones activas simultáneamente, cada límite declara su **estrategia de combinación (`merge`)** (`sum`, `max` o `min`):

```json
{
  "flags": {
    "export_hd": true,
    "priority_support": true
  },
  "limits": {
    "extra_projects": { "value": 10,   "merge": "sum" },
    "max_resolution": { "value": 1080, "merge": "max" }
  }
}
```

| Estrategia de combinación | Comportamiento entre múltiples suscripciones activas | Caso de uso típico |
| :--- | :--- | :--- |
| `sum` | Suma los valores entre sí | Proyectos adicionales, GB de almacenamiento, créditos mensuales |
| `max` | Toma el valor más alto | Resolución máxima de vídeo, nivel de límite de tasa (rate limit) |
| `min` | Toma el valor más bajo | Tiempo mínimo de respuesta SLA |

---

## Consulta del catálogo desde tu producto

Obtén los planes y precios activos para renderizar tu página de precios de forma dinámica:

```bash
curl -s "http://localhost:8080/v1/products/acme-app/plans?segment=B2C&currency=USD&interval=month" \
  -H "Authorization: Bearer $API_KEY" | jq
```

```json
{
  "plans": [
    {
      "key": "pro",
      "name": "Pro Plan",
      "segment": "B2C",
      "billingModel": "flat",
      "features": {
        "flags": { "export_hd": true },
        "limits": {
          "extra_projects": { "value": 10, "merge": "sum" }
        }
      },
      "prices": [
        {
          "id": "8e3b9f10-4c1a-4b92-9f0a-7e3c5b2a1d44",
          "currency": "USD",
          "interval": "month",
          "intervalCount": 1,
          "amountMinor": 1990,
          "provider": "stripe"
        }
      ]
    }
  ]
}
```

Todos los importes monetarios se representan como enteros en **unidades mínimas** (`amountMinor = 1990` con `currency = "USD"` significa \$19.90) para eliminar errores de redondeo de punto flotante.
