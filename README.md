# SENTINEL

[![CI](https://github.com/joapedu/sentinel/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/joapedu/sentinel/actions/workflows/ci.yml)
[![Licença: MIT](https://img.shields.io/badge/licen%C3%A7a-MIT-blue.svg)](LICENSE)

## O que é

O SENTINEL é uma memória técnica para projetos de software. Durante o desenvolvimento, as decisões importantes ficam espalhadas entre issues, pull requests, commits e documentos. Meses depois, responder "por que essa biblioteca foi escolhida?" exige uma busca manual em várias ferramentas.

O SENTINEL conecta um repositório do GitHub, coleta automaticamente as issues, os pull requests e os commits, e permite registrar **decisões técnicas** ligadas a esses eventos. Assim, a decisão "usar a Biblioteca X no módulo Y" fica relacionada à issue que motivou a escolha, ao PR que a implementou e aos commits envolvidos. Quem chegar depois recupera o contexto sem procurar em cada ferramenta.

O foco são desenvolvedores, tech leads e equipes pequenas e médias que usam o GitHub. A visão do produto e o escopo do MVP estão em [proposta.md](proposta.md).

## Arquitetura

```mermaid
flowchart LR
    client["Cliente<br/>(Swagger UI, curl, frontend)"]
    subgraph compose["docker compose"]
        core["core<br/>Java 21 / Quarkus<br/>API REST :8080"]
        go["ingestion<br/>Go 1.24<br/>gRPC :9090"]
        db[("PostgreSQL 16")]
    end
    gh["API do GitHub"]

    client -- "REST/JSON + JWT" --> core
    core -- "gRPC (prazo de 10 s)<br/>sentinel.collector.v1" --> go
    go -- "HTTPS (REST)" --> gh
    core -- "SQL (JDBC + Flyway)" --> db
```

| Serviço | Responsabilidade |
|---|---|
| **core** ([services/core/quarkus](services/core/quarkus)) | Fonte de verdade do domínio: usuários e autenticação JWT, projetos, decisões técnicas, eventos, vínculos, busca e histórico. Expõe a API REST, persiste no PostgreSQL e **chama o serviço Go** por gRPC para sincronizar um projeto (`POST /api/v1/projects/{id}/sync` e a sincronização periódica). Segue Clean Architecture, verificada por ArchUnit. |
| **ingestion** ([services/ingestion/go](services/ingestion/go)) | Coletor sem estado: recebe `owner/repo` e `since`, consulta issues, PRs e commits no GitHub **em paralelo**, normaliza e devolve os eventos. Os erros do domínio viram códigos gRPC. Tem health check, reflection e encerramento gracioso. |
| **Contrato** ([protos/sentinel/collector/v1/collector.proto](protos/sentinel/collector/v1/collector.proto)) | Protocol Buffers versionado (`v1`), validado com `buf lint` (regras `STANDARD` + `COMMENTS`). Os stubs são gerados (`buf generate` para Go; extensão `quarkus-grpc` para Java), nunca escritos à mão. |

**A API funciona sem o serviço Go.** Se o coletor estiver fora do ar ou estourar o prazo, só `POST /sync` responde `503` (*problem details*). As demais rotas e o health check continuam respondendo.

As decisões de arquitetura estão em [docs/decisoes/](docs/decisoes):
- [0001 — Serviço Go como coletor do GitHub](docs/decisoes/0001-servico-go-coletor-github.md)
- [0002 — Contrato gRPC e direção da chamada](docs/decisoes/0002-contrato-grpc-e-direcao-da-chamada.md)
- [0003 — Implantação no Render com Neon](docs/decisoes/0003-implantacao-render-neon.md)

## No ar

| | |
|---|---|
| API | `https://sentinel-core.onrender.com` *(substituir pela URL do serviço no Render)* |
| OpenAPI (Swagger UI) | `https://sentinel-core.onrender.com/q/swagger-ui` |
| Especificação OpenAPI | `https://sentinel-core.onrender.com/q/openapi` |
| Health check | `https://sentinel-core.onrender.com/q/health/ready` |

A API roda no **Render** (container Docker, plano gratuito) e usa o PostgreSQL gerenciado do **Neon**. A cada merge na `main` com o CI verde, o workflow [deploy.yml](.github/workflows/deploy.yml) faz duas coisas, nesta ordem:
1. aplica as migrações Flyway no Neon;
2. dispara o deploy no Render.

Os segredos ficam no GitHub (environment `production`) e no painel do Render, nunca no repositório. O serviço Go não vai ao ar, porque as plataformas gratuitas não oferecem gRPC entre serviços; ele roda junto da API no `docker compose`. Detalhes e evidências estão na [ADR 0003](docs/decisoes/0003-implantacao-render-neon.md).

> No plano gratuito, o Render hiberna o serviço sem uso. A primeira requisição pode levar cerca de 1 minuto.

## Pré-requisitos

Para rodar o sistema, **só Docker**:

| Ferramenta | Versão |
|---|---|
| Docker Engine / Docker Desktop | 24 ou superior |
| Docker Compose | v2.20 ou superior (`docker compose version`) |

Para desenvolver fora de containers (opcional): JDK 21, Maven 3.9, Go 1.24 e [Buf](https://buf.build/docs/installation) 1.50.

## Como rodar

```bash
git clone https://github.com/joapedu/sentinel.git
cd sentinel
docker compose up --build
```

Na primeira vez, o build das imagens leva alguns minutos. No fim, quatro containers terão rodado:

| Container | Estado esperado |
|---|---|
| `sentinel-postgres` | `healthy` |
| `sentinel-jwt-keys` | `exited (0)`: gera o par de chaves JWT num volume e termina |
| `sentinel-ingestion` | `healthy`, escutando gRPC em `localhost:9090` |
| `sentinel-core` | `healthy`, com a API em http://localhost:8080 e o Swagger em http://localhost:8080/q/swagger-ui |

Confira com `docker compose ps`. Para parar, use `docker compose down`; para apagar também o banco e as chaves, `docker compose down -v`.

### Variáveis de ambiente

Todas têm valor padrão, então nenhum arquivo `.env` é obrigatório. Para mudar algum valor, copie [.env.example](.env.example) para `.env`.

| Variável | Padrão | Para quê |
|---|---|---|
| `GITHUB_TOKEN` | *(vazio)* | Opcional. Token do GitHub para o coletor: sobe o limite de 60 para 5000 requisições/hora e permite repositórios privados |
| `CORE_PORT` | `8080` | Porta da API no host |
| `INGESTION_GRPC_PORT` | `9090` | Porta gRPC do coletor no host |
| `POSTGRES_DB` / `POSTGRES_USER` / `POSTGRES_PASSWORD` | `sentinel` | Banco local |
| `COLLECTOR_DEADLINE` | `10s` | Prazo de cada chamada gRPC da API ao coletor |
| `SENTINEL_SYNC_INTERVAL` | `5m` | Intervalo da sincronização automática de todos os projetos (`off` desliga) |
| `CORS_ORIGINS` | `http://localhost:3000` | Origens permitidas no CORS |

Exemplo de `.env`:

```dotenv
GITHUB_TOKEN=ghp_seuTokenAqui
SENTINEL_SYNC_INTERVAL=2m
```

## Como testar

Os testes rodam iguais localmente e no CI ([ci.yml](.github/workflows/ci.yml)). O job `ci`, que agrega todos os outros, é o status check obrigatório da `main`.

| Suíte | Comando | O que cobre |
|---|---|---|
| **Serviço principal** | `cd services/core/quarkus && mvn verify` *(precisa de Docker para o Testcontainers)* | Checkstyle; **unitários** do domínio e dos casos de uso (repositórios em memória e coletor falso); **integração com PostgreSQL real** via Dev Services/Testcontainers (rotas REST, repositório, Flyway); **cliente gRPC** contra um servidor gRPC real com coletor falso (conversão, prazo `DEADLINE_EXCEEDED`, `UNAVAILABLE`, `INVALID_ARGUMENT`, `NOT_FOUND`); a API respondendo com o coletor fora do ar; **arquitetura** (ArchUnit: domínio sem framework, banco ou gRPC; stubs só no adaptador gRPC) |
| **Serviço Go** | `docker build -f services/ingestion/go/Dockerfile --target test .` | `gofmt`, `go vet` e `go test`: coleta concorrente e cancelamento, **comportamento sob prazo**, conversão de status HTTP do GitHub em erros de domínio, servidor gRPC real em memória (`bufconn`) com mapeamento de erros em códigos e health |
| **Contrato** | `docker run --rm -v "$PWD:/workspace" -w /workspace bufbuild/buf:1.50.0 lint` | `buf lint` com as regras `STANDARD` e `COMMENTS` |
| **Sistema completo** | `docker compose up --build -d` e depois `./scripts/smoke-test.sh` *(requer `curl` e `jq`)* | Health, OpenAPI, cadastro e login, projeto, sincronização ponta a ponta (API → gRPC → Go → GitHub), histórico e API sem o coletor |

Com Go e Buf instalados, a suíte Go também roda direto: `buf generate && cd services/ingestion/go && go test -race ./...`.

## Exemplos

Com o sistema rodando (`docker compose up`):

**1. Cadastrar e fazer login**

```bash
curl -s -X POST localhost:8080/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"ana@example.com","password":"Sentinel-Demo-2026!"}'

TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"ana@example.com","password":"Sentinel-Demo-2026!"}' | jq -r .accessToken)
```

Resposta do login (`200`):

```json
{ "accessToken": "eyJhbGciOi...", "refreshToken": "f3c1...", "tokenType": "Bearer", "expiresIn": 900,
  "user": { "id": "2f6d...", "email": "ana@example.com", "createdAt": "2026-11-30T12:00:00Z" } }
```

**2. Criar um projeto ligado a um repositório e sincronizar o histórico pelo serviço Go**

```bash
PROJECT=$(curl -s -X POST localhost:8080/api/v1/projects -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"name":"Sentinel","githubRepo":"joapedu/sentinel"}' | jq -r .id)

curl -s -X POST localhost:8080/api/v1/projects/$PROJECT/sync -H "Authorization: Bearer $TOKEN"
```

Resposta (`200`):

```json
{ "received": 18, "created": 18, "updated": 0 }
```

Com o coletor parado (`docker compose stop ingestion`), a mesma chamada responde `503`. O resto da API continua funcionando:

```json
{ "type": "urn:sentinel:error:collector-unavailable", "title": "Service Unavailable", "status": 503,
  "detail": "O serviço de coleta está indisponível (UNAVAILABLE). Tente novamente mais tarde." }
```

**3. Buscar no histórico do projeto**

```bash
curl -s "localhost:8080/api/v1/projects/$PROJECT/events?type=PULL_REQUEST&q=auth" -H "Authorization: Bearer $TOKEN"
```

Resposta (`200`):

```json
{ "items": [ { "id": "6b0c...", "type": "PULL_REQUEST", "externalId": "39", "title": "feat/auth",
  "author": "joapedu", "url": "https://github.com/joapedu/sentinel/pull/39", "state": "merged",
  "occurredAt": "2026-09-28T13:55:23Z" } ], "page": 0, "size": 10, "totalElements": 1, "totalPages": 1 }
```

**Chamada gRPC direta ao coletor**, com prazo, usando [grpcurl](https://github.com/fullstorydev/grpcurl) via Docker e a reflection do servidor:

```bash
docker run --rm --network host fullstorydev/grpcurl:v1.9.1 -plaintext -max-time 10 \
  -d '{"repository":"joapedu/sentinel","since":"2026-11-01T00:00:00Z"}' \
  localhost:9090 sentinel.collector.v1.GitHubCollectorService/CollectEvents
```

## Interface web e banco de dados

- **Interface do protótipo:** http://localhost:8080/app/. Rode `./scripts/carga.sh` para carregar dados reais do GitHub e entre com `demo@sentinel.dev` / `Sentinel-Demo-2026!`.
- **Modelo e regras no banco:** [docs/entrega3/README.md](docs/entrega3/README.md) (síntese) · [DDL](docs/entrega3/ddl.sql) · [relatório](docs/entrega3/relatorio.html) · [LEIAME](LEIAME.md) · [roteiro da apresentação](apresentacao.md)
- **Destaques no PostgreSQL:**
  - triggers de histórico e de validação de vínculo;
  - funções SQL `buscar_decisoes` e `eventos_sem_decisao`;
  - busca textual em português com índice GIN;
  - upsert com `ON CONFLICT`;
  - índice parcial;
  - CHECKs.
- **Demonstração das funções** com o SQL real executado: `./scripts/demo-funcoes.sh banco`.

## Rotas da API (`/api/v1`)

A documentação completa, com tipos, parâmetros e respostas de erro, fica no Swagger UI (`/q/swagger-ui`). Todo erro responde em `application/problem+json` (RFC 9457).

| Método | Rota | Descrição |
|---|---|---|
| POST | `/auth/register` · `/auth/login` · `/auth/refresh` · `/auth/logout` | Cadastro, login (JWT), rotação e revogação de sessão |
| GET | `/auth/me` | Usuário autenticado |
| GET · POST | `/projects` | Lista com contagem de repositórios e decisões (C6) · cadastro (A4), com `githubRepo` opcional |
| GET · POST | `/projects/{id}/repositories` | Repositórios do projeto · vincular repositório público (A5) |
| POST | `/projects/{id}/repositories/{r}/sync` | Sincronizar um repositório (A6) |
| GET | `/projects/{id}/repositories/{r}/events` | Eventos do repositório, com filtros por tipo, estado e texto (C4) |
| GET | `/projects/{id}/timeline` | Linha do tempo do projeto (C3) |
| GET | `/projects/{id}/pending-events?days=` | PRs mesclados sem decisão (C5) |
| GET | `/projects/{id}/decisions/search?q=` | Busca de decisões por palavra-chave (C1) |
| GET | `/projects/{id}/decisions/{d}/context` | Decisão com os eventos ligados, por tipo (C2) |
| PATCH | `/projects/{id}/decisions/{d}` | Alterar título, contexto ou justificativa (A9) |
| GET | `/projects/{id}` | Projeto por ID |
| POST | `/projects/{id}/sync` | Sincroniza o histórico com o GitHub pelo serviço Go (gRPC) |
| GET | `/projects/{id}/events` | Histórico paginado com filtro por `type` e busca textual `q` |
| GET · POST | `/projects/{id}/decisions` | Decisões técnicas (filtros `status` e `title`) · nova decisão com `context` e `eventIds` (A7) |
| GET | `/projects/{id}/decisions/{decisionId}` | Decisão por ID |
| GET · POST | `/projects/{id}/decisions/{decisionId}/events` | Eventos ligados à decisão · vincular evento (A8; 409 se já vinculado) |

## Vídeos

- Sprint 1: [YouTube](https://youtu.be/vu_rK5sNAPk) · [roteiro](docs/roteiro-video-sprint-1.md)
- **Sprint 2:** @Mangabas por favor coloca o link aqui com o roteiro

## Estrutura do repositório

```text
protos/                     contrato gRPC (Protocol Buffers) — fonte única
services/core/quarkus/      serviço principal (Java 21, Quarkus)
services/ingestion/go/      serviço coletor (Go 1.24, gRPC)
docs/decisoes/              ADRs
scripts/smoke-test.sh       teste ponta a ponta do compose
docker-compose.yml          ambiente completo local
render.yaml                 implantação da API no Render
.github/workflows/          CI (ci.yml) e implantação (deploy.yml)
```

## Licença

Distribuído sob a licença [MIT](LICENSE).

## Equipe

- [João Eduardo](https://github.com/joapedu)
- [Luis Eduardo](https://github.com/edurs2602)
- [Lucas Mangabeira](https://github.com/Mangabas)

> [Apresentação DB - 10/12/2026](https://claude.ai/artifact/E4satB8udDBkjtugWSkDE5#slide-f18709e19939)
