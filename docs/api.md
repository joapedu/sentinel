# API REST

Base: `/api/v1`. Documentação interativa: `/q/swagger-ui`; especificação: `/q/openapi`; saúde: `/q/health/ready`.

## Autenticação

JWT Bearer. Faça `register` e `login`, e envie `Authorization: Bearer <accessToken>`. O access token expira em 15 min (`AUTH_ACCESS_TOKEN_MINUTES`); use `refresh` para renovar. `logout` revoga a sessão.

| Método | Rota | Descrição |
|---|---|---|
| POST | `/auth/register` | Cadastra usuário |
| POST | `/auth/login` | Retorna access e refresh tokens |
| POST | `/auth/refresh` | Renova tokens |
| POST | `/auth/logout` | Revoga a sessão |
| GET | `/auth/me` | Usuário atual |

## Projetos e repositórios

| Método | Rota | Descrição |
|---|---|---|
| POST / GET | `/projects` | Cria / lista projetos |
| GET | `/projects/{id}` | Detalha projeto |
| POST | `/projects/{id}/sync` | Sincroniza com o GitHub (via serviço Go) |
| GET | `/projects/{id}/events` | Eventos coletados |
| GET | `/projects/{id}/timeline` | Linha do tempo |
| GET | `/projects/{id}/pending-events` | Eventos ainda sem decisão vinculada |
| POST / GET | `/projects/{id}/repositories` | Adiciona / lista repositórios |
| POST | `/projects/{id}/repositories/{repoId}/sync` | Sincroniza um repositório |
| GET | `/projects/{id}/repositories/{repoId}/events` | Eventos do repositório |

## Decisões técnicas

| Método | Rota | Descrição |
|---|---|---|
| POST / GET | `/projects/{id}/decisions` | Cria / lista decisões |
| GET | `/projects/{id}/decisions/search` | Busca |
| GET / PATCH | `/projects/{id}/decisions/{decisionId}` | Detalha / atualiza |
| GET | `/projects/{id}/decisions/{decisionId}/context` | Contexto (decisão + eventos ligados) |
| POST / GET | `/projects/{id}/decisions/{decisionId}/events` | Vincula / lista eventos da decisão |

## Erros

Formato *problem details* (RFC 7807). Códigos comuns: `400` validação, `401` sem sessão, `404` não encontrado, `409` conflito, `503` coletor indisponível.

## Exemplo

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"ana@example.com","password":"Sentinel-Demo-2026!"}' | jq -r .accessToken)
curl -s localhost:8080/api/v1/projects -H "Authorization: Bearer $TOKEN"
```
