# Assinaturas e Permissões

O Keshier espelha todas as assinaturas do provedor de pagamento e expõe um único endpoint agregado de **permissões (`entitlements`)** para que sua aplicação nunca precise reimplementar regras de cobrança.

---

## Assinaturas Cumulativas e Independentes

Dentro de um produto, um cliente pode manter **múltiplas assinaturas independentes** ao mesmo tempo (por exemplo, um plano base mais um plano adicional).

- Cada assinatura mapeia **1:1** para uma assinatura no provedor de pagamento (`UNIQUE (provider_account_id, provider_ref)`).
- Cada assinatura possui seu próprio ciclo de cobrança e ciclo de vida de cancelamento independente.
- Um cliente **não pode** manter duas assinaturas vigentes para exatamente o mesmo `plan` ao mesmo tempo — regra imposta por um índice único parcial em `(customer_id, plan_id)` para status vigentes (`active`, `trialing`, `past_due`, `paused`).

---

## Status do Ciclo de Vida da Assinatura

| Status | Vigente? | Concede Acesso? | Significado |
| :--- | :---: | :---: | :--- |
| `incomplete` | Não | Não | O pagamento inicial ainda não foi concluído. |
| `trialing` | Sim | **Sim** | Período de avaliação (trial) ativo. |
| `active` | Sim | **Sim** | Paga e em dia. |
| `past_due` | Sim | **Condicional** | Pagamento falhou; concede acesso por até `plan.past_due_grace_days` dias enquanto o provedor tenta novamente. |
| `paused` | Sim | Não | A assinatura está temporariamente pausada. |
| `canceled` | Não | Não | A assinatura foi cancelada e encerrada. |
| `expired` | Não | Não | A assinatura terminou naturalmente sem renovação. |

!!! info "Período de carência para assinaturas `past_due`"
    Quando um pagamento de renovação falha, o provedor marca a assinatura como `past_due` e inicia novas tentativas inteligentes. O Keshier continua concedendo acesso por `plan.past_due_grace_days` dias para que usuários legítimos não sejam bloqueados abruptamente enquanto o cartão é cobrado novamente.

---

## Definindo `features` do Plano (JSON de Entitlements)

Em vez de espalhar `if (plano == "pro")` no código do seu app, você declara no JSON `features` o que cada plano libera. Sua aplicação apenas consulta `GET /entitlements` e verifica as permissões agregadas.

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

- **`flags`** — Recursos booleanos liga/desliga (`true`/`false`) com os nomes que o seu app definir. Se o cliente tiver mais de uma assinatura ativa (ex.: plano base + add-on), a flag fica `true` se **qualquer** plano ativo a conceder.
- **`limits`** — Cotas numéricas, cada uma com um inteiro `value` e uma regra `merge` que define como o Keshier combina valores quando o cliente possui várias assinaturas ativas no mesmo produto:

| `merge` | Comportamento | Exemplo |
| :--- | :--- | :--- |
| `"sum"` | **Soma** os valores | Plano Pro (`10` projetos) + Add-on (`+5` projetos) → **`15`** |
| `"max"` | Mantém o **maior** valor | Basic (`1080`p) + Pro (`2160`p) → **`2160`** |
| `"min"` | Mantém o **menor** valor | Menor intervalo/cooldown entre dois planos |

*(Em planos `per_seat`, o Keshier também soma automaticamente `subscription.quantity` em `limits.seats`.)*

---

## Permissões Agregadas (`GET /entitlements`)

O principal ponto de integração do seu produto é:

```http
GET /v1/products/{product}/customers/{customerId}/entitlements
```

Exemplo de resposta:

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

### Regras de Agregação

1. **Assinaturas elegíveis:** apenas assinaturas em `active`, `trialing` ou dentro de `past_due_grace_days` de `past_due` contribuem para as permissões.
2. **`hasAccess`:** `true` se existir pelo menos uma assinatura elegível; caso contrário, `false`.
3. **`validUntil`:** o maior `current_period_end` entre todas as assinaturas elegíveis.
4. **`features.flags`:** união booleana entre todos os planos elegíveis (`true` se qualquer plano ativo conceder a flag).
5. **`features.limits`:** combinados usando a regra `merge` declarada em cada limite (`sum`, `max` ou `min`).
6. **`seats`:** preenchido a partir de `subscription.quantity` em planos `per_seat`.

---

## Gerenciamento de Assinaturas via API

| Ação | Endpoint | Observações |
| :--- | :--- | :--- |
| **Cancelar** | `POST .../subscriptions/{id}/cancel` | Padrão `{"atPeriodEnd": true}`, mantendo o acesso do cliente até o fim do período pago. |
| **Retomar** | `POST .../subscriptions/{id}/resume` | Reverte um cancelamento agendado para o fim do período. |
| **Atualizar assentos** | `PATCH .../subscriptions/{id}` | Atualiza `quantity` (`>= 1`). Permitido apenas em planos `per_seat` quando o provedor suporta `Capability.SEATS`. |

Todas as operações de escrita chamam primeiro o provedor, buscam imediatamente o snapshot atualizado e sincronizam o espelho local do Keshier antes de retornar o `SubscriptionDto` atualizado.

---

## Estratégia Recomendada de Cache

!!! tip "Faça cache breve das permissões no seu produto"
    No tráfego normal da aplicação, faça cache da resposta de `GET /entitlements` no backend do seu produto por **alguns minutos** (por exemplo, 2 a 5 minutos no Redis ou em memória).

    **Exceção:** na página de destino pós-checkout (`successUrl`), ignore o cache para que o usuário veja o novo acesso assim que o webhook terminar de ser processado.
