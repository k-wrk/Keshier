# Implantação em Produção

O Keshier foi projetado para rodar em **qualquer lugar** que ofereça Docker e PostgreSQL — AWS, GCP, Fly.io, Railway, DigitalOcean, Render ou servidores bare metal — com zero aprisionamento a nuvem (vendor lock-in).

---

## Requisitos de Infraestrutura

| Componente | Requisito |
| :--- | :--- |
| **Aplicação** | Contêiner Docker (`Dockerfile` incluído). Aloque pelo menos **1 GB de RAM** para a JVM (**2 GB** recomendado). Suporta 1 ou mais réplicas. |
| **Banco de Dados** | PostgreSQL 16+ gerenciado com **backups automáticos** e **recuperação pontual (PITR)** na mesma região/rede da aplicação. |
| **Segredos** | Chaves de API de provedores, segredos de assinatura de webhook e senha do banco injetados via variáveis de ambiente ou arquivos montados (`file:/path`). Nunca embutidos em imagens nem versionados no Git. |
| **TLS** | Terminado no seu balanceador de carga ou proxy reverso com certificado válido. |
| **Domínio** | Hostname dedicado e estável (ex.: `billing.example.com`) usado tanto pelos produtos quanto nas configurações de webhook dos provedores. |
| **Logs** | JSON estruturado (`logstash`) enviado para `stdout` quando `SPRING_PROFILES_ACTIVE=production`. |
| **Verificações de Saúde** | Configure sondas de liveness/readiness em `GET /actuator/health/liveness` e `GET /actuator/health/readiness`. |

---

## Isolamento de Segurança

!!! warning "Execute o Keshier em infraestrutura dedicada"
    O Keshier deve rodar em seu próprio contêiner/serviço e banco de dados isolados — nunca compartilhando servidores, bancos de dados ou arquivos `.env` com as aplicações dos produtos. As credenciais dos provedores de pagamento ficam estritamente confinadas ao Keshier.

---

## Escalabilidade com Múltiplas Instâncias

Executar múltiplas réplicas do Keshier atrás de um balanceador de carga é seguro por padrão:

- **API HTTP:** completamente stateless.
- **Worker de webhooks:** usa `FOR UPDATE SKIP LOCKED` do PostgreSQL, permitindo que múltiplas réplicas processem linhas diferentes sem contenção.
- **Reconciliador agendado:** usa um advisory lock do PostgreSQL (`pg_try_advisory_lock`) para que apenas uma réplica execute cada ciclo de reconciliação.

---

## Regras de Portabilidade

| Regra | Benefício |
| :--- | :--- |
| Contêiner + configuração por variáveis de ambiente | Roda de forma idêntica em qualquer plataforma de contêineres |
| PostgreSQL padrão (sem extensões proprietárias) | Migração via `pg_dump`/restore ou replicação lógica |
| Migrações Flyway desde o primeiro dia | Esquema reproduzível em qualquer ambiente |
| Fila baseada em PostgreSQL (`webhook_event`) | Sem dependência de SQS, Pub/Sub ou Kafka gerenciado |
| `EnvSecretResolver` (env + `file:`) | Conecta-se a qualquer gerenciador de segredos sem alterar código |
| Camada `security` isolada | Troca limpa de chaves de API por JWT ou tokens de plataforma |

---

## Migrando de Provedor de Hospedagem

Como tanto seus produtos quanto os provedores de pagamento apontam para `billing.example.com`:

1. Provisione o PostgreSQL no novo provedor, restaure um dump de teste e valide o Flyway (`flyway validate`).
2. Inicie o Keshier no novo host apontando para o novo banco de dados (ainda sem receber webhooks).
3. Durante uma breve janela de virada: pause o worker no host antigo, execute o `pg_dump` final / sincronização por replicação lógica e restaure.
4. Aponte o DNS de `billing.example.com` para o novo host.
5. Mantenha o host antigo aquecido por alguns dias; a reconciliação agendada cobre automaticamente qualquer eventual lacuna.
