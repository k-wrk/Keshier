# Decisões Arquiteturais (ADRs)

Esta página registra as principais decisões arquiteturais tomadas para o Keshier, juntamente com questões em aberto e o roadmap futuro.

---

## Decidido (ADRs)

| ID | Decisão | Justificativa |
| :--- | :--- | :--- |
| **D1** | **Serviço independente** compartilhado por múltiplos produtos | Centraliza a cobrança sem acoplamento a nenhuma aplicação específica. |
| **D2** | **Kotlin + Spring Boot** | Ecossistema maduro (Flyway, Security, Actuator, Testcontainers) supera o ganho marginal de menor uso de memória de frameworks mais leves. |
| **D3** | **PostgreSQL** (não NoSQL/Firestore) | Integridade relacional, relatórios entre produtos, migrações Flyway e portabilidade entre nuvens. |
| **D4** | **Implantação portável** (Docker + PostgreSQL padrão) | Permite trocar de provedor de hospedagem sem reescrever código. |
| **D5** | **Multiprovedor** por trás de `BillingProvider` | Stripe primeiro; PayPal, PagSeguro e outros depois sem tocar nos produtos. |
| **D6** | **O provedor é a fonte da verdade**; o Keshier espelha | Elimina divergências de livro-razão de cobrança. |
| **D7** | **Sincronização por snapshot** em vez de diffs de eventos | Resiliente a webhooks duplicados e fora de ordem. |
| **D8** | **Filas baseadas em PostgreSQL** (`FOR UPDATE SKIP LOCKED`) | Sem dependência de broker externo; roda de forma idêntica em qualquer lugar. |
| **D9** | **Outbox transacional** para notificações de saída *(Fase 2, ver D24)* | Atomicidade entre mudanças de estado e notificações aos produtos. |
| **D10** | **Assinaturas independentes e cumulativas** por cliente | Clientes podem acumular múltiplos tipos de assinatura com ciclos de vida independentes. |
| **D11** | **Separação entre `plan` e `plan_price`** | Variações de moeda, intervalo e provedor não proliferam tipos de plano. |
| **D12** | **Relação 1:1 entre assinatura no provedor e assinatura no Keshier** | Cancelamento independente limpo e mapeamento simples. |
| **D13** | ~~Cliente por produto~~ **Substituída por D21** | Substituída assim que a conta global única de cliente foi estabelecida. |
| **D14** | **Modelo B2C e B2B unificado** (`segment`, `billing_model`, `quantity`, `collection_method`) | Evita manter dois sistemas de cobrança separados. |
| **D15** | **Permissões agregadas no Keshier** com regras de mesclagem por limite | Os produtos consomem apenas o resultado final. |
| **D16** | **Entidade `provider_account`** em vez de strings simples de provedor | Suporta uma ou múltiplas contas por provedor de forma transparente. |
| **D17** | **`text` + `CHECK`** em vez de `ENUM` do PostgreSQL | Simplifica a evolução do esquema nas migrações Flyway. |
| **D18** | **Inteiros em unidades menores** + moeda ISO-4217 | Evita erros de arredondamento de ponto flutuante. |
| **D19** | **Repositório dedicado** independente dos produtos | Ciclo de vida de releases e CI/CD separados. |
| **D20** | **Infraestrutura isolada** | Credenciais de pagamento nunca compartilham servidores ou arquivos `.env` com aplicações de produtos. |
| **D21** | **Cliente global com ULID gerado pelo Keshier** e e-mail único | Um único cliente e método de pagamento compartilhado entre todos os produtos. |
| **D22** | **Isolamento rigoroso por produto** por cliente de API | Clientes compartilhados nunca vazam assinaturas entre produtos. |
| **D23** | **"Licença" = direito de acesso** (sem chaves de licença) | Produtos consultam `GET /entitlements` e fazem o enforcement localmente. |
| **D24** | **MVP sem eventos de saída** | Produtos consultam `GET /entitlements` com cache curto; o dispatcher de outbox entra na Fase 2. |
| **D25** | **Keshier detém a geração do ULID** | Garante um único ID canônico de cliente em todos os produtos. |
| **D26** | **Sem portal de cobrança próprio** | Cancelamento via API; recuperação de pagamentos falhos tratada pelos e-mails/Smart Retries do provedor. |
| **D27** | **Escopo enxuto do MVP** | Sem tabela de faturas, sem portal, sem outbox e sem tabela `checkout_session` (`client_reference_id` + metadados vinculam webhooks diretamente). |

---

## Questões em Aberto e Considerações Futuras

| ID | Tópico | Impacto | Direção Atual |
| :--- | :--- | :--- | :--- |
| **Q1** | **Topologia de contas Stripe** (única vs. por produto/país) | Contabilidade, risco, impostos | `provider_account` suporta ambas; uma conta única é o padrão natural com clientes globais (D21). |
| **Q2** | **Emissão fiscal (NF-e / NFS-e)** | Conformidade fiscal | Manter fora do Keshier; integrar um emissor fiscal dedicado via eventos de faturas pagas. |
| **Q3** | **Precificação B2B por assento vs. fixa por organização** | Tratamento de `quantity` | Ambas são suportadas via `billing_model`. |
| **Q4** | **Política de rateio (proration)** | Valor cobrado em alterações no meio do ciclo | Seguir os padrões do provedor e documentar claramente. |
| **Q5** | **Dunning (cobrança de inadimplência)** | Recuperação de receita | Delegar ao provedor (ex.: Stripe Smart Retries); o Keshier reflete `past_due` + dias de carência. |
| **Q6** | **Trials e cupons** | Catálogo | Adiado; a coluna `trial_end` já existe em `subscription`. |
| **Q7** | **Reembolsos** | Fluxos de suporte | Realizados no painel do provedor; o Keshier espelha o estado resultante. |
| **Q8** | **Retenção de dados / LGPD** | Conformidade | Expurgar `webhook_event.payload` após 30–90 dias preservando os metadados. |
| **Q9** | **Cabeçalho `Idempotency-Key` da API** | Retentativas seguras pelos produtos | Melhoria pós-MVP. |
| **Q10** | **Múltiplos endpoints de webhook por produto** | Entrega de outbox na Fase 2 | Começar com um endpoint por produto; adicionar tabela `outbox_delivery` se necessário. |
| **Q14** | **Conversão multimoeda** | Relatórios | Sem conversão automática; cada preço permanece em sua moeda nativa. |
| **Q15** | **Pix / Boleto recorrente** | Estados de confirmação assíncrona | Implementar junto com o adaptador PagSeguro / PagBank. |
| **Q16** | **Domínio de produção** (`billing.<domain>`) | Migrações sem downtime | Definir antes de registrar webhooks de produção. |

---

## Roadmap

1. **MVP *(Concluído)*:** Base Gradle/Spring Boot 4, migrações Flyway, autenticação por chave de API, adaptador Stripe, worker de webhooks recebidos, sincronização por snapshot, permissões agregadas e reconciliação agendada.
2. **Endurecimento para Produção:** Backup/restore ensaiado, dashboards no Prometheus, alertas de fila e falhas e runbooks operacionais.
3. **Segundo Provedor de Pagamento:** Implementar PayPal ou PagSeguro/PagBank para validar a abstração `BillingProvider` de ponta a ponta.
4. **Fase 2 — Eventos de Saída:** Dispatcher transacional `outbox_event` com webhooks assinados via HMAC (`entitlements.changed`) para revogação instantânea de acesso.
