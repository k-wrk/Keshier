# Deploy com Konvey

O **[Konvey](https://k-wrk.github.io/Konvey/)** é nossa TUI/CLI nativa e agnóstica de stack para deploy de aplicações Docker via SSH. Ele automatiza o deploy do Keshier em qualquer VPS (DigitalOcean, Hetzner, AWS EC2, etc.) com checagens de preflight, PostgreSQL gerenciado ou em Docker, proxy reverso Nginx + TLS, DNS na Cloudflare, segredos em arquivo para containers não-root, healthcheck e rollback automático.

---

## 1. Instalar o Konvey

Instale o binário nativo via Homebrew:

```bash
brew tap k-wrk/tap
brew install konvey
```

Verifique a instalação:

```bash
konvey --help
```

> Veja o [Guia de Instalação do Konvey](https://k-wrk.github.io/Konvey/get-started/installation/) para compilar a partir do código-fonte.

---

## 2. Criar o Arquivo de Deploy

Você pode começar pelo assistente interativo ou pelo preset de Spring Boot:

```bash
konvey --init keshier --stack spring -y
```

Depois ajuste o `keshier.json` para o seu ambiente de produção. Abaixo está um exemplo completo com **PostgreSQL gerenciado**, **Nginx + Cloudflare** e referências `env:` (para nunca salvar senhas em texto puro):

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
    "host": "seu.ip.da.vps",
    "user": "root",
    "port": 22
  },
  "database": {
    "mode": "managed",
    "engine": "postgres",
    "envFormat": "jdbc",
    "host": "seu-postgres-gerenciado.db.ondigitalocean.com",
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

!!! tip "Montando `keshier-deploy.json` via `fileSecrets`"
    Se preferir configurar o Superadmin com `keshier-deploy.json`, adicione `fileSecrets` no `keshier.json` e aponte `KESHIER_DEPLOY_CONFIG` para `/run/secrets/keshier-deploy.json`. O Konvey envia os segredos via `stdin` do SSH com permissão `444` dentro de um diretório `700`, permitindo leitura segura pelo usuário não-root (`keshier`) do container.

!!! warning "Mantenha `keshier.json` fora do Git"
    Adicione `keshier.json` ao `.gitignore` e dê preferência a referências `env:NOME_DA_VAR` em vez de senhas literais.

---

## 3. Simular (Dry-Run) e Fazer Deploy

Exporte suas variáveis de ambiente no terminal (ou no CI) e faça primeiro um dry-run para conferir todos os comandos:

```bash
konvey -c ./keshier.json --dry-run
```

Abra a TUI interativa para executar o deploy:

```bash
konvey -c ./keshier.json
```

Ou execute em modo não-interativo no CI/CD:

```bash
konvey -c ./keshier.json --ci
```

Durante o deploy, o Konvey automaticamente:

1. Executa checagens de preflight via SSH (Docker, Compose, espaço em disco, swap, portas).
2. Sincroniza a branch Git e sobe o Keshier com `docker compose up -d --build`.
3. Configura o Nginx para `billing.example.com` e bloqueia acesso público a `/actuator/prometheus`.
4. Aguarda `GET /actuator/health/readiness` responder HTTP `200`, fazendo rollback automático em caso de falha.

---

## 4. Operação no Dia a Dia

O Konvey traz comandos prontos para operar o Keshier em produção:

```bash
# Ver status dos containers e saúde
konvey status -c ./keshier.json

# Acompanhar logs em tempo real
konvey logs -c ./keshier.json -f

# Fazer rollback para a versão anterior
konvey rollback -c ./keshier.json

# Limpar imagens Docker antigas e cache de build
konvey prune -c ./keshier.json --all
```

Após o deploy, acesse **`https://billing.example.com/admin/`** para entrar no [Painel Administrativo](admin-dashboard.md).
