# Introdução

O **Keshier** é um serviço independente de cobrança e assinaturas multiproduto e multiprovedor, construído com **Kotlin**, **Spring Boot 4 (Java 25)** e **PostgreSQL**.

Seu objetivo central é simples: **desacoplar suas aplicações dos provedores de pagamento**. Produtos integrados ao Keshier nunca importam SDKs do Stripe, PayPal ou PagSeguro, nunca armazenam chaves de API de provedores de pagamento e nunca fazem parse de webhooks desses provedores. Eles conversam exclusivamente com a API `/v1` do Keshier.

---

## O que o Keshier faz

- **Gerencia seu catálogo de cobrança** — produtos, planos e preços em múltiplos provedores, moedas e intervalos de cobrança.
- **Mantém um diretório global de clientes** — gera um único **ULID** por pessoa/organização identificada por e-mail, compartilhado entre todos os seus produtos.
- **Cria sessões de checkout hospedado** — delega a coleta do cartão ao provedor e retorna uma URL de redirecionamento para sua aplicação.
- **Ingere e normaliza webhooks** — valida assinaturas do provedor, deduplica eventos no PostgreSQL e sincroniza o estado das assinaturas de forma assíncrona.
- **Espelha o estado das assinaturas** — mantém um espelho consultável e auditável das assinaturas enquanto trata o provedor de pagamento como a fonte da verdade.
- **Calcula permissões agregadas** — responde *"a que este cliente tem acesso neste produto?"* por meio de `GET /entitlements`.
- **Reconcilia periodicamente** — executa sincronizações agendadas em segundo plano para capturar eventuais webhooks perdidos ou desvios de estado.

---

## O que o Keshier não faz

Manter as responsabilidades bem delimitadas torna o Keshier previsível e seguro de operar:

- **Sem armazenamento de cartões (o escopo PCI fica com o provedor):** o checkout é sempre hospedado pelo provedor (por exemplo, Stripe Checkout).
- **Sem autenticação de usuários ou senhas:** o Keshier armazena apenas um perfil mínimo de cobrança (ULID, e-mail, nome/documento fiscal opcional). Login, sessões e RBAC interno pertencem a cada produto.
- **Sem chaves de licença:** "licenciamento" no Keshier significa **direitos de acesso**. Sua aplicação consulta `GET /entitlements` e aplica as flags e limites retornados.
- **Sem emissão de notas fiscais (NF-e / NFS-e):** a emissão fiscal está fora de escopo e deve ser tratada por um emissor fiscal dedicado que consuma eventos de faturas pagas.
- **Sem aplicação (enforcement) de recursos:** o Keshier retorna `hasAccess`, `validUntil`, `flags` e `limits`; seu produto decide como aplicá-los na interface e no backend.

---

## Princípios Fundamentais de Design

1. **O provedor é a fonte da verdade.** O banco de dados do Keshier é um espelho confiável e consultável — nunca um livro-razão concorrente.
2. **Sincronização por snapshot, não por diffs de eventos.** Webhooks chegam duplicados e fora de ordem. O Keshier trata webhooks como *sinais* para buscar o snapshot mais recente da assinatura no provedor.
3. **Idempotência em toda parte.** Criação de clientes, ingestão de webhooks, aplicação de snapshots e reconciliação são todos seguros para reexecução.
4. **Domínio neutro em relação a provedores.** Os pacotes de domínio nunca importam SDKs de provedores. Detalhes específicos de cada provedor vivem por trás da interface `BillingProvider`.
5. **Portável entre nuvens por padrão.** PostgreSQL padrão, contêiner Docker, configuração via variáveis de ambiente e filas baseadas em banco de dados (`FOR UPDATE SKIP LOCKED`) — zero dependências proprietárias de nuvem.

---

## Arquitetura em Alto Nível

![Arquitetura em Alto Nível do Keshier](../assets/diagrams/architecture-overview.svg)

O Keshier é distribuído como um **monólito modular** (um único contêiner implantável). A API HTTP, o worker de webhooks e o reconciliador agendado executam no mesmo processo por padrão, podendo ser escalados horizontalmente ou divididos em processos separados sem alterações no código, pois toda a coordenação acontece via PostgreSQL.

---

## Próximos Passos

- Pronto para rodar o Keshier localmente? Vá direto para o [Início Rápido](quickstart.md).
- Quer ver todas as variáveis de ambiente e regras de resolução de segredos? Confira a página de [Configuração](configuration.md).
