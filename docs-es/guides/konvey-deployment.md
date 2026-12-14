# Despliegue con Konvey

**[Konvey](https://k-wrk.github.io/Konvey/)** es nuestra TUI/CLI nativa y agnóstica de stack para desplegar aplicaciones Docker sobre SSH. Automatiza el despliegue de Keshier en cualquier VPS (DigitalOcean, Hetzner, AWS EC2, etc.) con comprobaciones preflight, PostgreSQL administrado o en Docker, proxy inverso Nginx + TLS, DNS en Cloudflare, secretos en archivo para contenedores no-root, healthcheck y rollback automático.

---

## 1. Instalar Konvey

Instala el binario nativo mediante Homebrew:

```bash
brew tap k-wrk/tap
brew install konvey
```

Verifica la instalación:

```bash
konvey --help
```

> Consulta la [Guía de Instalación de Konvey](https://k-wrk.github.io/Konvey/get-started/installation/) para compilar desde el código fuente.

---

## 2. Crear el Archivo de Despliegue

Puedes empezar con el asistente interactivo o el preset de Spring Boot:

```bash
konvey --init keshier --stack spring -y
```

Luego ajusta `keshier.json` para tu entorno de producción. Aquí tienes un ejemplo completo con **PostgreSQL administrado**, **Nginx + Cloudflare** y referencias `env:` (para evitar secretos en texto plano):

```json
{
  "app": {
    "name": "keshier",
    "repoUrl": "https://github.com/k-wrk/Keshier.git",
    "branch": "main",
    "port": 8080,
    "healthPath": "/actuator/health/readiness"
  },
  "ssh": {
    "host": "tu.ip.del.vps",
    "user": "root",
    "port": 22
  },
  "database": {
    "mode": "managed",
    "engine": "postgres",
    "envFormat": "jdbc",
    "host": "tu-postgres-administrado.db.ondigitalocean.com",
    "port": 25060,
    "name": "keshier",
    "user": "keshier_app",
    "password": "env:KESHIER_DB_PASSWORD",
    "sslMode": "require"
  },
  "proxy": {
    "domain": "billing.example.com",
    "enableNginx": true,
    "enableTls": true,
    "cloudflareToken": "env:CLOUDFLARE_API_TOKEN",
    "cloudflareProxied": true
  },
  "env": {
    "KESHIER_PUBLIC_BASE_URL": "https://billing.example.com",
    "KESHIER_ADMIN_API_KEY": "env:KESHIER_ADMIN_API_KEY",
    "KESHIER_ENCRYPTION_KEY": "env:KESHIER_ENCRYPTION_KEY",
    "KESHIER_SUPERADMIN_EMAIL": "admin@example.com",
    "KESHIER_SUPERADMIN_PASSWORD": "env:KESHIER_SUPERADMIN_PASSWORD"
  }
}
```

!!! tip "Montar `keshier-deploy.json` con `fileSecrets`"
    Si prefieres configurar el Superadmin mediante `keshier-deploy.json`, agrega `fileSecrets` en `keshier.json` y apunta `KESHIER_DEPLOY_CONFIG` a `/run/secrets/keshier-deploy.json`. Konvey transmite los archivos por `stdin` de SSH con permisos `444` dentro de un directorio `700` para que el usuario no-root (`keshier`) del contenedor pueda leerlos de forma segura.

!!! warning "Mantén `keshier.json` fuera de Git"
    Agrega `keshier.json` a `.gitignore` y utiliza referencias `env:NOMBRE_VAR` en lugar de contraseñas literales.

---

## 3. Simular (Dry-Run) y Desplegar

Exporta tus secretos en la shell (o CI) y ejecuta primero un dry-run para revisar cada comando:

```bash
konvey -c ./keshier.json --dry-run
```

Inicia la TUI interactiva para desplegar:

```bash
konvey -c ./keshier.json
```

O ejecútalo en modo desatendido en CI/CD:

```bash
konvey -c ./keshier.json --ci
```

Durante el despliegue, Konvey automáticamente:

1. Ejecuta comprobaciones preflight por SSH (Docker, Compose, disco, swap, puertos).
2. Sincroniza la rama Git y levanta Keshier con `docker compose up -d --build`.
3. Configura Nginx para `billing.example.com` y bloquea el acceso público a `/actuator/prometheus`.
4. Espera a que `GET /actuator/health/readiness` devuelva HTTP `200`, haciendo rollback automático si falla.

---

## 4. Operaciones Diarias

Konvey incluye comandos operativos para tu instancia de Keshier en producción:

```bash
# Ver estado de contenedores y salud
konvey status -c ./keshier.json

# Seguir los logs en tiempo real
konvey logs -c ./keshier.json -f

# Hacer rollback a la versión anterior
konvey rollback -c ./keshier.json

# Limpiar imágenes Docker antiguas y caché de build
konvey prune -c ./keshier.json --all
```

Una vez desplegado, abre **`https://billing.example.com/admin/`** para acceder al [Panel de Administración](admin-dashboard.md).
