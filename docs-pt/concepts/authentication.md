# Autenticação

Todo produto que se integra ao Keshier autentica-se na API `/v1` usando uma **Chave de API Bearer (Bearer API Key)**.

---

## Como Funcionam as Chaves de API

Os clientes de API são armazenados na tabela `api_client` e pertencem a um único **produto**. Por segurança, o Keshier nunca armazena chaves em texto puro — apenas:

- `key_prefix` — um prefixo curto não secreto (por exemplo, `ksh_live`) para auditoria e identificação.
- `key_hash` — o **digest hexadecimal SHA-256** da chave de API bruta.

Envie a chave bruta no cabeçalho `Authorization` em toda requisição `/v1`:

```http
Authorization: Bearer ksh_live_your_secret_key_here
```

---

## Isolamento por Produto

Como o Keshier é um serviço **multiproduto** com um **diretório global de clientes compartilhado**, o isolamento rigoroso por produto é aplicado em cada requisição:

- Cada chave de API é vinculada a um único `product_id`.
- Chamar `/v1/products/{product}/...` com uma chave `{product}` que **não** pertence ao cliente de API autenticado retorna imediatamente **`403 Forbidden`**.
- Consultas de `subscriptions` e `entitlements` são sempre restringidas ao produto autenticado — o Produto A nunca pode inspecionar ou modificar assinaturas pertencentes ao Produto B, mesmo quando ambos os produtos compartilham o mesmo ULID de cliente.

| Superfície | Mecanismo de Autenticação | Escopo |
| :--- | :--- | :--- |
| `/v1/admin/**` | `Authorization: Bearer <KESHIER_ADMIN_API_KEY>` (`ROLE_ADMIN`) | Gerenciamento de catálogo e clientes de API (desabilitado a menos que `KESHIER_ADMIN_API_KEY` esteja definida) |
| `/v1/customers/**` | `Authorization: Bearer <api_key>` (`ROLE_PRODUCT`) | Perfil global do cliente (e-mail, nome, documento fiscal, país) |
| `/v1/products/{product}/**` | `Authorization: Bearer <api_key>` (`ROLE_PRODUCT`) | Estritamente limitado ao próprio `{product}` do cliente de API |
| `/webhooks/{provider}/{account}` | Assinatura criptográfica do provedor (ex.: `Stripe-Signature`) | Endpoint público validado contra o corpo bruto da requisição |
| `/actuator/**` | Rede interna / infraestrutura | Sondas de saúde e métricas do Prometheus |

---

## Geração e Rotação de Chaves de API

Como um produto pode ter **múltiplas chaves de API ativas**, você pode rotacionar chaves sem indisponibilidade (zero downtime) pela Admin API:

1. Emita uma nova chave de API (retornada **uma única vez** na resposta; apenas seu hash SHA-256 é armazenado):

    ```bash
    curl -s -X POST https://billing.example.com/v1/admin/products/acme-app/api-clients \
      -H "Authorization: Bearer $KESHIER_ADMIN_API_KEY" \
      -H "Content-Type: application/json" \
      -d '{"name": "Acme Backend (2026-Q4)"}' | jq
    ```

2. Implante a nova `apiKey` no gerenciador de segredos do seu produto.
3. Revogue o cliente anterior pelo ID:

    ```bash
    curl -s -X DELETE https://billing.example.com/v1/admin/products/acme-app/api-clients/<OLD_CLIENT_ID> \
      -H "Authorization: Bearer $KESHIER_ADMIN_API_KEY"
    ```

!!! tip "Camada de segurança plugável"
    A validação de chaves de API fica isolada no pacote `security` (`ApiKeyAuth` e `SecurityConfig`). Se sua organização adotar JWTs assinados ou tokens emitidos por plataforma no futuro, o mecanismo de autenticação pode ser trocado sem modificar os serviços de domínio.
