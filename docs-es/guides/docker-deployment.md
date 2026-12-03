# Despliegue con Docker

Keshier incluye un `Dockerfile` multietapa listo para producción basado en **Eclipse Temurin 25 (Alpine JRE)**, ejecutándose como usuario no root (`keshier`) en el puerto `8080` con dimensionamiento de memoria JVM consciente de contenedores (`-XX:MaxRAMPercentage=75.0`).

---

## 1. Construye la imagen Docker

Desde la raíz del repositorio:

```bash
docker build -t keshier:latest .
```

La compilación multietapa compila el Panel de Administración Vue 3 en una etapa Node 22, lo integra en el fat JAR de Spring Boot en una etapa JDK 25 y copia únicamente `app.jar` en una imagen mínima de ejecución JRE 25 Alpine (sin Node.js en producción).

---

## 2. Ejecuta con `docker run`

Si ya cuentas con una instancia gestionada de PostgreSQL (RDS, Cloud SQL, Neon, Supabase, DigitalOcean, etc.), puedes iniciar Keshier directamente:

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

!!! tip "Usa `--env-file` o archivos de secretos montados en producción"
    Evita pasar secretos reales directamente en el historial del shell. Pasa `--env-file /etc/keshier/keshier.env` o monta archivos de secretos y referéncialos con el prefijo `file:` (ver abajo).

---

## 3. Ejemplo de Docker Compose para producción

Para un VPS autogestionado o host Docker (con PostgreSQL 17 y HTTPS automático mediante Caddy):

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
      # JSON de despliegue del Panel de Administración (/admin/) con credenciales de Superadmin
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

`Caddyfile` mínimo para TLS automático con Let's Encrypt:

```caddyfile title="Caddyfile"
billing.yourdomain.com {
    reverse_proxy keshier:8080
}
```

Inicia la pila:

```bash
docker compose -f docker-compose.prod.yml up -d --build
```

---

## 4. Verifica el despliegue

1. **Comprueba las sondas de salud:**

    ```bash
    curl -s https://billing.yourdomain.com/actuator/health
    ```

    ```json
    {"status":"UP"}
    ```

2. **Inspecciona los logs JSON estructurados** (activados automáticamente con `SPRING_PROFILES_ACTIVE=production`):

    ```bash
    docker logs -f keshier
    ```

    Confirma que Flyway aplicó todas las migraciones (`V1`–`V3`) limpiamente sin errores.

3. **Accede al Panel de Administración** (si `KESHIER_DEPLOY_CONFIG` o `KESHIER_SUPERADMIN_PASSWORD` están configurados):

    Abre `https://billing.yourdomain.com/admin/` e inicia sesión con tus credenciales de Superadmin. Consulta la [Guía del Panel de Administración](admin-dashboard.md) para más detalles.

4. **Verifica las métricas de Prometheus** (mantén `/actuator/prometheus` restringido a tu red interna si lo expones detrás de un proxy inverso):

    ```bash
    curl -s http://127.0.0.1:8080/actuator/prometheus | head -n 20
    ```

---

## 5. Actualización y escalado

- **Actualizaciones continuas (rolling updates):** construye o descarga la nueva imagen y recrea el contenedor `keshier`. Las migraciones de Flyway se ejecutan automáticamente al iniciar antes de que la sonda de disponibilidad pase a `UP`.
- **Múltiples réplicas:** ejecutar 2 o más contenedores `keshier` detrás de un balanceador de carga es seguro de fábrica — el worker de webhooks utiliza `FOR UPDATE SKIP LOCKED` y el reconciliador usa `pg_try_advisory_lock`.
- **Copias de seguridad:** para cargas de trabajo en producción, prefiere siempre un servicio PostgreSQL gestionado con copias de seguridad diarias automáticas y recuperación a un punto en el tiempo (PITR). Consulta [Despliegue en Producción](../architecture/deployment.md) para ver las directrices operativas completas.
