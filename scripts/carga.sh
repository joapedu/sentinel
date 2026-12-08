#!/usr/bin/env bash
# Script de CARGA do SENTINEL (Entrega 3, IMD0401).
#
# Os dados públicos vêm da API REST do GitHub (api.github.com), buscados pelo serviço coletor
# (Go) quando a API pede a sincronização. Este script, contra o sistema rodando no compose:
#   1. cadastra (ou reaproveita) um usuário de demonstração;            A1, A2
#   2. cria (ou reaproveita) o projeto de demonstração;                 A4
#   3. vincula os repositórios públicos e sincroniza (carga real);      A5, A6
#   4. registra decisões técnicas ligadas a eventos reais carregados.   A7
#
# Uso:  docker compose up --build -d   e depois   ./scripts/carga.sh
# Variáveis: BASE_URL (padrão http://localhost:8080), REPOS (padrão "joapedu/sentinel"),
#            DEMO_EMAIL, DEMO_PASSWORD. Precisa de bash, curl e jq.
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
REPOS="${REPOS:-joapedu/sentinel}"
EMAIL="${DEMO_EMAIL:-demo@sentinel.dev}"
PASSWORD="${DEMO_PASSWORD:-Sentinel-Demo-2026!}"
PROJECT_NAME="${DEMO_PROJECT:-SENTINEL (demonstração)}"

step() { printf '\n==> %s\n' "$*"; }
api() {  # api MÉTODO CAMINHO [JSON]  → imprime o corpo; devolve o status HTTP em $STATUS
  local method="$1" path="$2" body="${3:-}" out
  out="$(mktemp)"
  if [ -n "$body" ]; then
    STATUS="$(curl -sS -o "$out" -w '%{http_code}' -X "$method" "$BASE_URL$path" \
      -H "Authorization: Bearer ${TOKEN:-}" -H 'Content-Type: application/json' -d "$body")"
  else
    STATUS="$(curl -sS -o "$out" -w '%{http_code}' -X "$method" "$BASE_URL$path" -H "Authorization: Bearer ${TOKEN:-}")"
  fi
  cat "$out"; rm -f "$out"
}

step "Usuário de demonstração ($EMAIL)"
CREDS="$(jq -n --arg e "$EMAIL" --arg p "$PASSWORD" '{email:$e, password:$p, name:"Demonstração"}')"
api POST /api/v1/auth/register "$CREDS" > /dev/null
[ "$STATUS" = 201 ] && echo "cadastrado" || echo "já existia (HTTP $STATUS)"
TOKEN="$(api POST /api/v1/auth/login "$(jq -n --arg e "$EMAIL" --arg p "$PASSWORD" '{email:$e, password:$p}')" | jq -er .accessToken)"

step "Projeto \"$PROJECT_NAME\""
PROJECT_ID="$(api GET "/api/v1/projects?size=100" | jq -r --arg n "$PROJECT_NAME" '.items[] | select(.name == $n) | .id' | head -1)"
if [ -z "$PROJECT_ID" ]; then
  PROJECT_ID="$(api POST /api/v1/projects "$(jq -n --arg n "$PROJECT_NAME" \
    '{name:$n, description:"Memória técnica do próprio SENTINEL, carregada da API pública do GitHub"}')" | jq -er .id)"
  echo "criado: $PROJECT_ID"
else
  echo "reaproveitado: $PROJECT_ID"
fi

step "Repositórios públicos e carga (GitHub → coletor Go → PostgreSQL)"
for repo in $REPOS; do
  owner="${repo%%/*}"; name="${repo##*/}"
  api POST "/api/v1/projects/$PROJECT_ID/repositories" "$(jq -n --arg o "$owner" --arg n "$name" '{owner:$o, name:$n}')" > /dev/null
  echo "$repo: vínculo HTTP $STATUS (201 = novo, 409 = já vinculado)"
done
for repo_id in $(api GET "/api/v1/projects/$PROJECT_ID/repositories" | jq -r '.[].id'); do
  # (409 = sincronizado há menos de 10 minutos; a carga anterior continua valendo)
  echo "sincronização $repo_id: $(api POST "/api/v1/projects/$PROJECT_ID/repositories/$repo_id/sync")"
done

step "Decisões técnicas ligadas a eventos reais"
EVENTS="$(api GET "/api/v1/projects/$PROJECT_ID/events?size=50")"
pick() {  # pick TIPO ÍNDICE → id do i-ésimo evento do tipo (ou vazio)
  echo "$EVENTS" | jq -r --arg t "$1" --argjson i "$2" '[.items[] | select(.type == $t)][$i].id // empty'
}
ids() { printf '%s\n' "$@" | { grep -v '^$' || true; } | jq -R . | jq -s .; }

decision() {  # decision TÍTULO CONTEXTO JUSTIFICATIVA DATA EVENT_IDS_JSON
  local exists
  exists="$(api GET "/api/v1/projects/$PROJECT_ID/decisions?size=100" | jq -r --arg t "$1" '.items[] | select(.title == $t) | .id' | head -1)"
  if [ -n "$exists" ]; then echo "já registrada: $1"; return; fi
  api POST "/api/v1/projects/$PROJECT_ID/decisions" "$(jq -n --arg t "$1" --arg c "$2" --arg d "$3" --arg dt "$4" \
    --argjson ev "$5" '{title:$t, context:$c, description:$d, status:"ACCEPTED", author:"Equipe SENTINEL", decisionDate:$dt, eventIds:$ev}')" > /dev/null
  echo "HTTP $STATUS: $1"
}

decision "Separar a coleta do GitHub num serviço em Go" \
  "A coleta faz muitas requisições HTTP paginadas ao GitHub e pode esperar segundos por resposta." \
  "Um serviço Go sem estado coleta issues, pull requests e commits em paralelo; a API não segura threads esperando a rede e falhas do GitHub não derrubam as rotas do usuário." \
  "2026-11-20" "$(ids "$(pick PULL_REQUEST 0)" "$(pick COMMIT 0)")"

decision "Usar gRPC com prazo entre a API e o coletor" \
  "A primeira versão empurrava eventos por HTTP com um token compartilhado e sem contrato tipado." \
  "Contrato Protocol Buffers versionado, verificado pelo buf lint, e toda chamada com prazo; se o coletor falha, só a sincronização responde 503." \
  "2026-11-25" "$(ids "$(pick PULL_REQUEST 1)" "$(pick COMMIT 1)")"

decision "Adotar PostgreSQL como banco de dados" \
  "O sistema precisa relacionar decisões a eventos com integridade e buscar decisões por palavra-chave." \
  "Banco relacional com transações para o registro atômico de decisões, chaves estrangeiras para as regras de vínculo e busca textual nativa em português com índice GIN." \
  "2026-11-28" "$(ids "$(pick ISSUE 0)" "$(pick COMMIT 2)")"

printf '\nCarga concluída. Projeto: %s\nAbra http://localhost:8080/app/ e entre com %s / %s\n' "$PROJECT_ID" "$EMAIL" "$PASSWORD"
