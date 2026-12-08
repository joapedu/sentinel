# Entrega 3 — o banco de dados do SENTINEL

Resumo do que a Entrega 3 (IMD0401) acrescentou ao projeto. O relatório completo está em [relatorio.html](relatorio.html) (impresso como `SENTINEL_Entrega3.pdf`), e o passo a passo para rodar está no [LEIAME](../../LEIAME.md).

## Em uma frase

O esquema passou a seguir **exatamente o ERD da Entrega 2**: 8 entidades e as regras R1–R8. Várias regras agora são garantidas **pelo próprio PostgreSQL**:

- triggers;
- funções SQL;
- CHECKs;
- índices únicos, GIN e parciais.

Para fazer isso, a migração **V4** reorganiza as tabelas sem perder os dados que já existiam.

## Por que PostgreSQL 16

| O que o SENTINEL precisa | Como o PostgreSQL atende |
|---|---|
| Registrar uma decisão com seus vínculos **atomicamente** (A7) | transações ACID |
| Garantir que vínculo, evento e repositório sejam do mesmo projeto (R3–R6) | chaves estrangeiras e trigger de validação |
| Buscar decisões por palavra-chave em português (C1, a função mais importante) | busca textual nativa (`tsvector`, `websearch_to_tsquery`, dicionário `portuguese`) com índice GIN |
| Carga idempotente dos eventos do GitHub (A6) | `INSERT ... ON CONFLICT DO UPDATE` |
| Rodar local e na nuvem | Docker (`postgres:16-alpine`) e Neon (gerenciado) |

**O preço da escolha.** Comparado a um banco de grafos, ficam mais caras as consultas de "caminho" (issue → PR → commit → decisão). O projeto contorna isso com a tabela associativa e índices nas duas pontas. Comparado a um banco de documentos, o esquema é menos flexível; o contorno é o campo `details JSONB` no histórico, que guarda informação variável.

## O esquema (tabelas)

```mermaid
erDiagram
    users ||--o{ refresh_sessions : "abre (R8)"
    users ||--o{ projects : "possui (R1, R2)"
    projects ||--o{ repositories : "contém (R3)"
    repositories ||--o{ project_events : "gera (R4)"
    projects ||--o{ technical_decisions : "registra (R5)"
    technical_decisions ||--o{ decision_event_links : "vincula (R6)"
    project_events ||--o{ decision_event_links : "vincula (R6)"
    projects ||--o{ project_history : "registra ação (R7)"
```

| Tabela | Entidade (Entrega 2) | Chave | Destaques |
|---|---|---|---|
| `users` | E1 Usuário | `id` | email único, nome |
| `refresh_sessions` | E8 Sessão | `id` | `revogada` = `revoked_at IS NOT NULL` (derivado) |
| `projects` | E2 Projeto | `id` | nome único por dono (`owner_id, lower(name)`) |
| `repositories` | E3 Repositório (**nova**) | `id` | único por projeto; `last_synced_at` e a trava `sync_started_at` |
| `project_events` | E4 Evento técnico | `id` | único por `(repository_id, type, external_id)`; CHECKs de tipo e estado |
| `technical_decisions` | E5 Decisão técnica | `id` | `context` + justificativa (`description`); coluna gerada `search_vector` |
| `decision_event_links` | E6 Relacionamento | **(`decision_id`, `event_id`)** | entidade associativa do N:M |
| `project_history` | E7 Histórico (**nova**) | `id` | ações em vocabulário fixo, `details` em JSONB |

**3FN:** cada tabela tem só atributos que dependem da chave inteira e de nada mais.

- `project_events.project_id` saiu, porque o projeto é determinado pelo repositório (era uma dependência transitiva).
- `projects.github_repo` virou a tabela `repositories`.
- O DDL completo está em [ddl.sql](ddl.sql).

## Regras implementadas no banco

| Regra | Onde | O que faz |
|---|---|---|
| R7 histórico | trigger `fn_registrar_historico()` em 4 tabelas | grava `PROJETO_CRIADO`, `REPOSITORIO_VINCULADO`, `DECISAO_REGISTRADA`, `DECISAO_ALTERADA` (com o **valor antigo** em JSONB) e `EVENTO_VINCULADO` na **mesma transação** da escrita |
| R6 vínculo | trigger `fn_validar_vinculo_mesmo_projeto()` | recusa ligar a decisão a um evento de outro projeto (erro `SN001` → HTTP 422) |
| R6 sem repetição | PK composta de `decision_event_links` | o mesmo vínculo não entra duas vezes, nem com dois cliques simultâneos |
| R4 evento | `UNIQUE` + 4 CHECKs | só ISSUE, PULL_REQUEST ou COMMIT; commit sem estado; só PR pode estar MESCLADO |
| C1 busca | função `buscar_decisoes(...)` | busca em português com ranking (título pesa mais), trecho destacado e total |
| C5 pendências | função `eventos_sem_decisao(...)` | PRs mesclados sem decisão ligada |
| A6 carga | `ON CONFLICT ... RETURNING (xmax = 0)` | insere ou atualiza e diz qual dos dois aconteceu |
| A6 concorrência | `UPDATE` condicional em `sync_started_at` | uma sincronização por repositório de cada vez e intervalo mínimo de 10 min, sem segurar a trava durante a chamada de rede |
| A9 edição | `SELECT ... FOR UPDATE` | duas pessoas editando a mesma decisão não se sobrescrevem |
| R8 sessão | consulta pela PK em toda requisição | logout encerra o acesso na hora (claim `sid` no JWT) |

## Índices e para que servem

| Índice | Função |
|---|---|
| `ix_decisions_search` (GIN em `search_vector`) | C1 |
| `ix_decisions_project_date` (`project_id, decision_date DESC`) | C1 (filtro e ordem), C6 |
| PK de `decision_event_links` + `ix_decision_event_links_event` | C2, A8, C5 |
| `ix_history_project_created` (`project_id, created_at DESC`) | C3 |
| `ix_events_repository_type_occurred` | C4 |
| `ix_events_merged_prs` (**parcial**: só PRs mesclados) | C5 |
| `ux_repositories_project_repo` | A5 (unicidade), C4, C6 |
| `ux_projects_owner_name` | A4 (unicidade) |
| PK e `token_hash` de `refresh_sessions` | C7, A2, A3 |

## As 16 funções no sistema

| Função | Rota da API | Tela |
|---|---|---|
| C1 buscar_decisoes ★ | `GET /projects/{id}/decisions/search?q=` | Busca |
| C2 ver_contexto_decisao ★ | `GET /projects/{id}/decisions/{d}/context` | Decisão |
| C3 linha_do_tempo_projeto | `GET /projects/{id}/timeline` | Linha do tempo |
| C4 listar_eventos_repositorio | `GET /projects/{id}/repositories/{r}/events` | Eventos |
| C5 eventos_sem_decisao | `GET /projects/{id}/pending-events?days=` | Pendências |
| C6 listar_projetos | `GET /projects` | Meus projetos |
| C7 validar_sessao | filtro em toda requisição autenticada | — |
| A1 / A2 / A3 | `POST /auth/register`, `/auth/login`, `/auth/logout` | Entrar / Sair |
| A4 criar_projeto | `POST /projects` | Meus projetos |
| A5 vincular_repositorio | `POST /projects/{id}/repositories` | Eventos |
| A6 sincronizar_repositorio | `POST /projects/{id}/repositories/{r}/sync` + agendador a cada 6 h | Eventos |
| A7 registrar_decisao ★ | `POST /projects/{id}/decisions` (com `eventIds`) | Nova decisão |
| A8 vincular_evento | `POST /projects/{id}/decisions/{d}/events` | Decisão |
| A9 atualizar_decisao | `PATCH /projects/{id}/decisions/{d}` | Decisão |

## Como é testado

Todos os testes rodam no CI, num PostgreSQL 16 real (Testcontainers):

- `DatabaseRulesTest`: triggers, `SN001`, CHECKs e unicidades;
- `DecisionFunctionsTest`: C1 com radical em português e ranking, C2, C3, C5, C6, A7 atômica e A9 com histórico;
- `RepositoryResourceTest` e `SyncLeaseTest`: A5, A6, C4 e a trava;
- `SessionRevocationTest`: R8;
- `PanacheProjectEventRepositoryTest`: upsert com `ON CONFLICT`.

## Diferenças em relação à Entrega 2

Todas estão justificadas no relatório, seção 13c. As principais:

- IDs UUID em vez de inteiros.
- Sessão com `revoked_at` no lugar do booleano.
- Trava por arrendamento em vez de `FOR UPDATE` durante a rede.
- PRs lidos pelo endpoint `/issues`.
- Paginação a partir de 0.
- Busca FTS em vez de `LIKE`.
- `status` e `autor` mantidos na decisão (vêm da Sprint 1).
