# Guia de desenvolvimento

## Executar

```bash
docker compose up --build   # postgres, jwt-keys, ingestion, core
docker compose down -v      # para e apaga banco e chaves
```

API em http://localhost:8080, gRPC em `localhost:9090`. Opcional fora de containers: JDK 21, Maven 3.9, Go 1.24, Buf 1.50.

## Variáveis de ambiente

Copie `.env.example` para `.env` (todas têm padrão).

| Variável | Padrão | Uso |
|---|---|---|
| `GITHUB_TOKEN` | vazio | Eleva limite de 60 para 5000 req/h; repositórios privados |
| `CORE_PORT` / `INGESTION_GRPC_PORT` / `POSTGRES_PORT` | 8080 / 9090 / 5432 | Portas no host |
| `POSTGRES_DB/USER/PASSWORD` | `sentinel` | Banco local |
| `JWT_ISSUER` / `JWT_AUDIENCE` | `sentinel-core` / `sentinel-api` | Claims JWT |
| `AUTH_ACCESS_TOKEN_MINUTES` / `AUTH_REFRESH_TOKEN_DAYS` | 15 / 30 | Validade dos tokens |
| `COLLECTOR_DEADLINE` | `10s` | Prazo das chamadas gRPC |
| `SENTINEL_SYNC_INTERVAL` | `6h` (`.env.example`) | Sync automática (`off` desliga) |
| `CORS_ORIGINS` | `http://localhost:3000` | Origens CORS |

> Não versione o `.env` com segredos.

## Testes

| Suíte | Comando |
|---|---|
| Core | `cd services/core/quarkus && mvn verify` (requer Docker/Testcontainers) |
| Go | `docker build -f services/ingestion/go/Dockerfile --target test .` |
| Contrato | `docker run --rm -v "$PWD:/workspace" -w /workspace bufbuild/buf:1.50.0 lint` |
| Sistema | `docker compose up --build -d` e `./scripts/smoke-test.sh` |

Scripts úteis em `scripts/`: `smoke-test.sh`, `demo-funcoes.sh`, `carga.sh`.

## CI/CD e deploy

- CI: `.github/workflows/ci.yml`; o job `ci` é o status check obrigatório da `main`.
- Deploy: `.github/workflows/deploy.yml` aplica migrações Flyway no Neon e dispara o deploy no Render. Detalhes em `decisoes/0003-implantacao-render-neon.md`.
- Contribuição: veja [CONTRIBUTING.md](../CONTRIBUTING.md).
