#!/usr/bin/env bash
# Demonstração das funções principais da Etapa 3 sobre os dados públicos carregados (item 13b).
# Para cada função mostra o COMANDO REAL enviado ao banco (psql dentro do container) e o resultado.
# Rode depois de ./scripts/carga.sh. Precisa de bash, curl, jq e docker compose.
#
#   ./scripts/demo-funcoes.sh [palavra-chave]      (padrão: banco)
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
EMAIL="${DEMO_EMAIL:-demo@sentinel.dev}"
PASSWORD="${DEMO_PASSWORD:-Sentinel-Demo-2026!}"
PROJECT_NAME="${DEMO_PROJECT:-SENTINEL (demonstração)}"
TERM_C1="${1:-banco}"
PSQL=(docker compose exec -T postgres psql -U "${POSTGRES_USER:-sentinel}" -d "${POSTGRES_DB:-sentinel}" -P pager=off)

title() { printf '\n%s\n%s\n' "$*" "$(printf '=%.0s' $(seq 1 ${#1}))"; }
sql() { printf '\n$ psql -c "%s"\n\n' "$1"; "${PSQL[@]}" -c "$1"; }

TOKEN="$(curl -sS -X POST "$BASE_URL/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d "$(jq -n --arg e "$EMAIL" --arg p "$PASSWORD" '{email:$e, password:$p}')" | jq -er .accessToken)"
AUTH=(-H "Authorization: Bearer $TOKEN")
PROJECT_ID="$(curl -sS "$BASE_URL/api/v1/projects?size=100" "${AUTH[@]}" \
  | jq -er --arg n "$PROJECT_NAME" '.items[] | select(.name == $n) | .id' | head -1)"
echo "Projeto: $PROJECT_ID"

title "C1 buscar_decisoes — palavra-chave \"$TERM_C1\""
sql "SELECT titulo, trecho, data_decisao, eventos_ligados, round(relevancia::numeric, 3) AS relevancia, total FROM buscar_decisoes('$PROJECT_ID', '$TERM_C1', NULL, NULL, NULL, 10, 0);"
printf '\n$ curl %s/api/v1/projects/%s/decisions/search?q=%s\n' "$BASE_URL" "$PROJECT_ID" "$TERM_C1"
curl -sS "$BASE_URL/api/v1/projects/$PROJECT_ID/decisions/search?q=$TERM_C1" "${AUTH[@]}" | jq '.items[] | {title, snippet, linkedEvents}'

title "C1 — plano de execução (índice GIN ix_decisions_search)"
sql "SET enable_seqscan = off; EXPLAIN (COSTS OFF) SELECT id FROM technical_decisions WHERE project_id = '$PROJECT_ID' AND search_vector @@ websearch_to_tsquery('portuguese', '$TERM_C1');"

DECISION_ID="$("${PSQL[@]}" -At -c "SELECT id FROM technical_decisions WHERE project_id = '$PROJECT_ID' ORDER BY decision_date LIMIT 1;")"

title "C2 ver_contexto_decisao — a decisão com os eventos ligados"
sql "SELECT e.type AS tipo, e.external_id AS numero, left(e.title, 50) AS titulo, r.owner || '/' || r.name AS repositorio, e.url FROM decision_event_links l JOIN project_events e ON e.id = l.event_id JOIN repositories r ON r.id = e.repository_id WHERE l.decision_id = '$DECISION_ID' ORDER BY e.type, e.occurred_at;"

title "C3 linha_do_tempo_projeto"
sql "SELECT to_char(created_at, 'DD/MM HH24:MI:SS') AS quando, action AS acao, left(description, 70) AS descricao FROM project_history WHERE project_id = '$PROJECT_ID' ORDER BY created_at DESC LIMIT 15;"

title "C4 listar_eventos_repositorio — quantidade por tipo e estado"
sql "SELECT r.owner || '/' || r.name AS repositorio, e.type AS tipo, coalesce(e.state, '—') AS estado, count(*) FROM project_events e JOIN repositories r ON r.id = e.repository_id WHERE r.project_id = '$PROJECT_ID' GROUP BY 1, 2, 3 ORDER BY 1, 2, 3;"

title "C5 eventos_sem_decisao — PRs mesclados nos últimos 365 dias sem decisão"
sql "SELECT numero, left(titulo, 60) AS titulo, autor, to_char(data_evento, 'DD/MM/YYYY') AS data FROM eventos_sem_decisao('$PROJECT_ID', 365) LIMIT 10;"

title "C6 listar_projetos — contagens"
curl -sS "$BASE_URL/api/v1/projects" "${AUTH[@]}" | jq '.items[] | {name, repositoryCount, decisionCount}'

title "A6 — estado da carga e trava por repositório"
sql "SELECT owner || '/' || name AS repositorio, last_synced_at AS ultima_sincronizacao, sync_started_at AS trava FROM repositories WHERE project_id = '$PROJECT_ID';"

title "R6 — o banco recusa vínculo com evento de outro projeto (SQLSTATE SN001)"
sql "INSERT INTO decision_event_links (decision_id, event_id, created_at) VALUES ('$DECISION_ID', gen_random_uuid(), now());" || true
