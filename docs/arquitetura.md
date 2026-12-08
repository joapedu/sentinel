# Arquitetura

O SENTINEL é uma memória técnica: conecta repositórios do GitHub, coleta issues, PRs e commits e os vincula a **decisões técnicas**.

```mermaid
flowchart LR
    client["Cliente (Swagger, curl, frontend)"]
    core["core - Java 21 / Quarkus - REST :8080"]
    go["ingestion - Go 1.24 - gRPC :9090"]
    db[("PostgreSQL 16")]
    gh["API do GitHub"]
    client -- "REST + JWT" --> core
    core -- "gRPC (prazo 10 s)" --> go
    go -- "HTTPS" --> gh
    core -- "JDBC + Flyway" --> db
```

## Serviços

| Serviço | Caminho | Responsabilidade |
|---|---|---|
| core | `services/core/quarkus` | API REST, autenticação JWT, domínio (projetos, decisões, eventos, vínculos, busca, histórico), persistência, sincronização periódica |
| ingestion | `services/ingestion/go` | Coletor sem estado; consulta issues, PRs e commits em paralelo e normaliza os eventos; health check, reflection e shutdown gracioso |
| contrato | `protos/sentinel/collector/v1/collector.proto` | Contrato gRPC versionado, validado com `buf lint` |

Se o coletor estiver indisponível, apenas `POST .../sync` responde `503`; o restante da API segue funcionando.

## Core: Clean Architecture

Pacotes em `com.sentinel.core`:

- `domain` – entidades e regras (`project`, `decision`, `event`, `repository`, `history`, `query`, `common`), sem framework, banco ou gRPC.
- `application` – casos de uso e portas.
- `adapter.in` – REST (`rest/*`), filtro de sessão, scheduler (`ScheduledProjectSync`).
- `adapter.out` – persistência (Panache/JPA), repositórios em memória (testes), cliente gRPC (`GrpcEventCollector`).
- `auth` – registro, login, refresh e revogação de sessões.

As regras de dependência são verificadas por ArchUnit (`ArchitectureTest`).

## Modelo de dados

Migrações Flyway em `services/core/quarkus/src/main/resources/db/migration`. Tabelas: `users`, `refresh_sessions`, `projects`, `repositories`, `technical_decisions`, `project_events`, `decision_event_links`, `project_history`.

## Fluxo de sincronização

1. `POST /api/v1/projects/{id}/sync` (ou o scheduler, intervalo `SENTINEL_SYNC_INTERVAL`).
2. O core chama `Collector` no serviço Go via gRPC com `owner/repo` e `since`.
3. O Go consulta o GitHub em paralelo e devolve eventos normalizados; erros viram códigos gRPC.
4. O core persiste os novos eventos e registra no histórico.
