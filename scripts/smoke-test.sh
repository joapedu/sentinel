#!/usr/bin/env bash
# Smoke test do sistema rodando no docker compose (usado pelo CI e reproduzível localmente).
#
#   docker compose up --build -d --wait
#   SMOKE_REPO=joapedu/sentinel ./scripts/smoke-test.sh
#
# Verifica: health da API, OpenAPI, cadastro/login, criação de projeto, sincronização via gRPC
# (API -> serviço Go -> GitHub), histórico e, por fim, que a API continua respondendo com o
# serviço Go parado (só o que depende do coletor devolve 503).
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
REPO="${SMOKE_REPO:-joapedu/sentinel}"
GRPCURL_IMAGE="fullstorydev/grpcurl:v1.9.1"

step() { printf '\n==> %s\n' "$*"; }
fail() { printf '::error::%s\n' "$*" >&2; exit 1; }

# curl que devolve o corpo e falha se o status não for o esperado.
request() {
  local expected="$1"; shift
  local body status
  body="$(mktemp)"
  status="$(curl -sS -o "$body" -w '%{http_code}' "$@")"
  if [ "$status" != "$expected" ]; then
    cat "$body" >&2
    fail "esperava HTTP $expected, veio $status em: $*"
  fi
  cat "$body"
  rm -f "$body"
}

step "Interface web do protótipo"
request 200 "$BASE_URL/app/" | grep -q "SENTINEL"

step "Health da API"
request 200 "$BASE_URL/q/health/ready" | jq -e '.status == "UP"' > /dev/null

step "OpenAPI publicado"
request 200 "$BASE_URL/q/openapi?format=json" | jq -e '.paths["/api/v1/projects/{projectId}/sync"].post' > /dev/null

step "Serviço Go: health e reflection gRPC"
docker run --rm --network host "$GRPCURL_IMAGE" -plaintext -max-time 5 localhost:9090 grpc.health.v1.Health/Check \
  | jq -e '.status == "SERVING"' > /dev/null
docker run --rm --network host "$GRPCURL_IMAGE" -plaintext -max-time 5 localhost:9090 list \
  | grep -q 'sentinel.collector.v1.GitHubCollectorService'

step "Cadastro e login"
EMAIL="smoke-$(date +%s)@example.com"
PASSWORD="Sentinel-Smoke-2026!"
CREDENTIALS="$(jq -n --arg e "$EMAIL" --arg p "$PASSWORD" '{email: $e, password: $p}')"
request 201 -X POST "$BASE_URL/api/v1/auth/register" -H 'Content-Type: application/json' -d "$CREDENTIALS" > /dev/null
TOKEN="$(request 200 -X POST "$BASE_URL/api/v1/auth/login" -H 'Content-Type: application/json' -d "$CREDENTIALS" \
  | jq -er '.accessToken')"
AUTH=(-H "Authorization: Bearer $TOKEN")

step "Criação de projeto ligado a $REPO"
PROJECT_ID="$(request 201 -X POST "$BASE_URL/api/v1/projects" "${AUTH[@]}" -H 'Content-Type: application/json' \
  -d "$(jq -n --arg r "$REPO" '{name: "Smoke", githubRepo: $r}')" | jq -er '.id')"

step "Sincronização (API -> gRPC -> Go -> GitHub)"
request 200 -X POST "$BASE_URL/api/v1/projects/$PROJECT_ID/sync" "${AUTH[@]}" | tee /dev/stderr \
  | jq -e '.received >= 0' > /dev/null

step "Histórico do projeto"
request 200 "$BASE_URL/api/v1/projects/$PROJECT_ID/events?size=5" "${AUTH[@]}" | jq -e '.items | type == "array"' > /dev/null

step "Decisão (A7) e busca por palavra-chave (C1)"
request 201 -X POST "$BASE_URL/api/v1/projects/$PROJECT_ID/decisions" "${AUTH[@]}" -H 'Content-Type: application/json'   -d '{"title":"Adotar PostgreSQL como banco","description":"Transações ACID e busca textual nativa","status":"ACCEPTED","author":"Smoke"}' > /dev/null
request 200 "$BASE_URL/api/v1/projects/$PROJECT_ID/decisions/search?q=bancos" "${AUTH[@]}" | jq -e '.totalElements == 1' > /dev/null
request 200 "$BASE_URL/api/v1/projects/$PROJECT_ID/timeline" "${AUTH[@]}" | jq -e '.totalElements >= 3' > /dev/null

step "API sem o serviço Go"
docker compose stop ingestion > /dev/null
# Vincular repositório (A5) consulta o GitHub pelo coletor: sem ele, 503 em problem details.
request 503 -X POST "$BASE_URL/api/v1/projects/$PROJECT_ID/repositories" "${AUTH[@]}" \
  -H 'Content-Type: application/json' -d '{"owner":"octocat","name":"Hello-World"}' \
  | jq -e '.type == "urn:sentinel:error:collector-unavailable"' > /dev/null
request 200 "$BASE_URL/api/v1/projects/$PROJECT_ID" "${AUTH[@]}" > /dev/null
request 200 "$BASE_URL/q/health/ready" > /dev/null
docker compose start ingestion > /dev/null

printf '\nSmoke test OK.\n'
