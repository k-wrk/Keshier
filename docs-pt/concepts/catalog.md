# Catálogo (Planos e Preços)

O Keshier separa **o que um assinante recebe** (`plan`) de **como ele paga por isso** (`plan_price`). Isso mantém seu domínio limpo ao adicionar moedas, intervalos de cobrança ou provedores de pagamento.

---

## Entidades Principais do Catálogo

| Entidade | Papel | Exemplo |
| :--- | :--- | :--- |
| **Product** | Uma aplicação ou serviço que vende assinaturas. | `acme-app`, `studio-pro` |
| **Plan** | *O que o cliente recebe*: segmento, modelo de cobrança e permissões de recursos. | `b2c_pro`, `b2b_team` |
| **Plan Price** | *Como o cliente paga*: moeda, intervalo, valor em unidades menores e ID de preço no provedor. | USD \$19.90/mês em `stripe/main` |
| **Provider Account** | Uma conta configurada em um provedor de pagamento (credenciais resolvidas via `secret_ref`). | `stripe/main`, `pagseguro/br` |

!!! tip "Mensal e anual são dois preços, não dois planos"
    Se o seu plano **Pro** está disponível nos ciclos mensal e anual em USD e BRL, crie **um único `plan`** (`pro`) e vincule **quatro registros `plan_price`** a ele. Sua lógica de permissões nunca precisa se preocupar com qual intervalo ou moeda o cliente escolheu.

---

## B2C e B2B em Um Único Modelo Unificado

O Keshier oferece suporte a assinaturas individuais (B2C) e de equipes/organizações (B2B) sem duplicar tabelas nem fluxos de trabalho:

| Campo | B2C (Indivíduos) | B2B (Organizações) |
| :--- | :--- | :--- |
| **Customer** | A pessoa física | O responsável financeiro da organização |
| `plan.segment` | `B2C` | `B2B` |
| `plan.billing_model` | `flat` | `flat` ou `per_seat` |
| `subscription.quantity` | Sempre `1` | Número de assentos (quando `per_seat`) |
| `subscription.collection_method` | `charge_automatically` | `charge_automatically` ou `send_invoice` |
| `customer.tax_id` | Opcional | Documento fiscal da empresa (ex.: CNPJ / VAT) |

A atribuição de assentos (quais usuários específicos pertencem a uma organização) permanece dentro do seu produto. O Keshier simplesmente informa ao seu produto por quantos assentos a organização pagou.

---

## Modelagem de Recursos do Plano (`features` JSONB)

Todo `plan` armazena um payload JSONB `features` descrevendo **flags** booleanas e **limites** numéricos. Como um cliente pode manter múltiplas assinaturas ativas simultaneamente, cada limite declara sua **estratégia de mesclagem** (`sum`, `max` ou `min`):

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

| Estratégia de Mesclagem | Comportamento entre múltiplas assinaturas ativas | Caso de Uso Típico |
| :--- | :--- | :--- |
| `sum` | Soma os valores | Projetos extras, GB de armazenamento, créditos mensais |
| `max` | Seleciona o maior valor | Resolução máxima de vídeo, nível de rate limit |
| `min` | Seleciona o menor valor | Tempo mínimo de resposta de SLA |

---

## Consultando o Catálogo a partir do Seu Produto

Busque planos e preços ativos para renderizar sua página de preços dinamicamente:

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

Todos os valores monetários são representados como inteiros em **unidades menores** (`amountMinor = 1990` com `currency = "USD"` significa \$19.90) para eliminar erros de arredondamento de ponto flutuante.
