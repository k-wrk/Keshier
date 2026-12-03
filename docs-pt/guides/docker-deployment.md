# Implantação com Docker

O Keshier acompanha um `Dockerfile` multi-estágio pronto para produção baseado em **Eclipse Temurin 25 (Alpine JRE)**, executando como usuário não root (`keshier`) na porta `8080` com dimensionamento de memória da JVM ciente de contêineres (`-XX:MaxRAMPercentage=75.0`).

---

## 1. Construa a Imagem Docker

Na raiz do repositório:

```bash
docker build -t keshier:latest .
```

O build multi-estágio compila o Painel Administrativo Vue 3 em um estágio Node 22, embute os arquivos no fat JAR do Spring Boot em um estágio JDK 25 e copia apenas o `app.jar` para uma imagem mínima de execução JRE 25 Alpine (sem Node.js em produção).

---

## 2. Execute com `docker run`

Se você já possui uma instância gerenciada do PostgreSQL (RDS, Cloud SQL, Neon, Supabase, DigitalOcean etc.), pode iniciar o Keshier diretamente:

```bash
docker run -d \
  --name keshier \
  --restart unless-stopped \
  -p 8080:8080 \
  --memory="1536m" \
  -e SPRING_PROFILES_ACTIVE=production \
  -e KESHIER_DB_URL="jdbc:postgresql://db.internal:5432/keshier?sslmode=require" \
  -e KESHIER_DB_USER="keshier" \
  -e KESHIER_DB_PASSWORD="your-strong-db-password" \
  -e KESHIER_PUBLIC_BASE_URL="https://billing.yourdomain.com" \
  -e KESHIER_SECRETS_PREFIX="KESHIER_SECRET_" \
  -e KESHIER_ADMIN_API_KEY="ksh_admin_your_strong_secret" \
  -e KESHIER_WORKER_ENABLED="true" \
  -e KESHIER_RECONCILE_CRON="0 0 4 * * *" \
  -e KESHIER_SECRET_STRIPE_MAIN_API_KEY="sk_live_..." \
  -e KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET="whsec_..." \
  keshier:latest
```

!!! tip "Use `--env-file` ou arquivos de segredos montados em produção"
    Evite passar segredos de produção diretamente no histórico do shell. Passe `--env-file /etc/keshier/keshier.env` ou monte arquivos de segredos e referencie-os com o prefixo `file:` (veja abaixo).

---

## 3. Exemplo de Docker Compose para Produção

Para um VPS auto-hospedado ou host Docker (com PostgreSQL 17 e HTTPS automático via Caddy):

```yaml title="docker-compose.prod.yml"
services:
  postgres:
    image: postgres:17-alpine
    restart: unless-stopped
    environment:
      POSTGRES_DB: keshier
      POSTGRES_USER: keshier
      POSTGRES_PASSWORD: ${KESHIER_DB_PASSWORD}
    volumes:
      - keshier_pgdata:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U keshier -d keshier"]
      interval: 5s
      timeout: 5s
      retries: 10

  keshier:
    build: .
    image: keshier:latest
    restart: unless-stopped
    depends_on:
      postgres:
        condition: service_healthy
    deploy:
      resources:
        limits:
          memory: 1536M
    environment:
      SPRING_PROFILES_ACTIVE: production
      KESHIER_DB_URL: jdbc:postgresql://postgres:5432/keshier
      KESHIER_DB_USER: keshier
      KESHIER_DB_PASSWORD: ${KESHIER_DB_PASSWORD}
      KESHIER_PUBLIC_BASE_URL: https://billing.yourdomain.com
      KESHIER_SECRETS_PREFIX: KESHIER_SECRET_
      KESHIER_WORKER_ENABLED: "true"
      KESHIER_RECONCILE_CRON: "0 0 4 * * *"
      # JSON de deploy do Painel Administrativo (/admin/) com credenciais do Superadmin
      KESHIER_DEPLOY_CONFIG: /run/secrets/keshier-deploy.json
      # Option A: read secrets from mounted files (recommended)
      KESHIER_SECRET_STRIPE_MAIN_API_KEY: file:/run/secrets/stripe_main_api_key
      KESHIER_SECRET_STRIPE_MAIN_WEBHOOK_SECRET: file:/run/secrets/stripe_main_webhook_secret
    volumes:
      - ./secrets/keshier-deploy.json:/run/secrets/keshier-deploy.json:ro
      - ./secrets/stripe_main_api_key:/run/secrets/stripe_main_api_key:ro
      - ./secrets/stripe_main_webhook_secret:/run/secrets/stripe_main_webhook_secret:ro
    healthcheck:
      test: ["CMD-SHELL", "wget -qO- http://localhost:8080/actuator/health/readiness | grep -q '\"status\":\"UP\"'"]
      interval: 15s
      timeout: 5s
      retries: 5
      start_period: 30s
    ports:
      - "127.0.0.1:8080:8080"

  caddy:
    image: caddy:2-alpine
    restart: unless-stopped
    depends_on:
      keshier:
        condition: service_healthy
    ports:
      - "80:80"
      - "443:443"
    volumes:
      - ./Caddyfile:/etc/caddy/Caddyfile:ro
      - caddy_data:/data
      - caddy_config:/config

volumes:
  keshier_pgdata:
  caddy_data:
  caddy_config:
```

`Caddyfile` mínimo para TLS automático via Let's Encrypt:

```caddyfile title="Caddyfile"
billing.yourdomain.com {
    reverse_proxy keshier:8080
}
```

Inicie a stack:

```bash
docker compose -f docker-compose.prod.yml up -d --build
```

---

## 4. Verifique a Implantação

1. **Verifique as sondas de saúde:**

    ```bash
    curl -s https://billing.yourdomain.com/actuator/health
    ```

    ```json
    {"status":"UP"}
    ```

2. **Inspecione os logs JSON estruturados** (habilitados automaticamente com `SPRING_PROFILES_ACTIVE=production`):

    ```bash
    docker logs -f keshier
    ```

    Confirme que o Flyway aplicou todas as migrações (`V1`–`V3`) de forma limpa e sem erros.

3. **Acesse o Painel Administrativo** (se `KESHIER_DEPLOY_CONFIG` ou `KESHIER_SUPERADMIN_PASSWORD` estiver configurado):

    Abra `https://billing.yourdomain.com/admin/` e entre com as credenciais do Superadmin. Consulte o [Guia do Painel Administrativo](admin-dashboard.md) para mais detalhes.

4. **Verifique as métricas do Prometheus** (mantenha `/actuator/prometheus` restrito à sua rede interna caso seja exposto por um proxy reverso):

    ```bash
    curl -s http://127.0.0.1:8080/actuator/prometheus | head -n 20
    ```

---

## 5. Atualização e Escalabilidade

- **Atualizações contínuas (rolling updates):** construa ou baixe a nova imagem e recrie o contêiner `keshier`. As migrações do Flyway rodam automaticamente na inicialização antes de a sonda de readiness ficar `UP`.
- **Múltiplas réplicas:** executar 2 ou mais contêineres `keshier` atrás de um balanceador de carga é seguro por padrão — o worker de webhooks usa `FOR UPDATE SKIP LOCKED` e o reconciliador usa `pg_try_advisory_lock`.
- **Backups:** para cargas de produção, prefira sempre um serviço gerenciado de PostgreSQL com backups diários automáticos e recuperação pontual (*Point-in-Time Recovery*, PITR). Consulte [Implantação em Produção](../architecture/deployment.md) para diretrizes operacionais completas.
