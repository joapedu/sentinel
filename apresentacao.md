# Apresentação final — SENTINEL (IMD0401 · Banco de Dados)
## Professor, foi utilizado IA para ele analisar e me passar esse roteiro me baseando tudo que fiz, foi feito mais pela necessidade como o senhor colocou na entrega do sigaa do que propriamente como roteiro em si, apesar de me basear em algumas coisas para o roteiro real no dia da apresentação.

Roteiro dos slides e da fala, seguindo o checklist da disciplina: **5 min de apresentação**, 3 min de perguntas e 2 min para organizar. O foco é a **modelagem do banco**, não a gestão do projeto.

> Nada de abrir o sistema ao vivo (Docker, localhost). Use **prints nos slides**. Ensaie com cronômetro.

---

## Roteiro: 9 slides em 5 minutos

### Slide 1 — Solução e problema (30 s)

- **Título:** SENTINEL: a memória técnica do projeto.
- **Na tela:** uma pergunta grande — *"Por que escolhemos essa biblioteca?"* — e, embaixo, ícones de issue, PR e commit espalhados.
- **Fala:** "Decisões técnicas ficam espalhadas entre issues, pull requests e commits. Meses depois, ninguém lembra o porquê. O SENTINEL importa esse histórico da API pública do GitHub e liga cada decisão aos eventos que a motivaram. Assim, uma busca por palavra-chave devolve o motivo completo."

### Slide 2 — Minimundo e dados públicos (35 s)

- **Na tela:** a cadeia `Usuário → Projeto → Repositório → Evento (issue/PR/commit)` e `Projeto → Decisão ↔ Evento`.
  - Fonte: `api.github.com` (JSON, atualização contínua, sincronização a cada 6 h).
  - Um trecho de 4 linhas do JSON real de um commit.
- **Fala:** "Um usuário tem projetos; cada projeto acompanha repositórios públicos; cada repositório gera eventos; cada decisão pertence a um projeto e se liga a vários eventos."

### Slide 3 — Regras de negócio e decisões do grupo (40 s)

- **Na tela:** quatro regras curtas, com o número:
  - **R4**: evento único por (repositório, tipo, id externo); commit sem estado; só PR fica mesclado.
  - **R6**: decisão e evento do **mesmo projeto**; vínculo não se repete.
  - **R7**: toda ação relevante vai para o histórico, e o texto antigo de uma decisão editada não se perde.
  - **R8**: sessão revogada não acessa mais nada.
- **Fala:** destaque que as regras vieram da fonte (R4), do negócio (R6, R8) e de decisões do grupo (R7).

### Slide 4 — Regras implementadas NO banco (50 s) ⭐

- **Na tela:** uma tabela com 3 colunas: regra · mecanismo · efeito.

  | Regra | No PostgreSQL | Efeito |
  |---|---|---|
  | R7 | trigger `fn_registrar_historico` | histórico gravado na **mesma transação** |
  | R6 | trigger `fn_validar_vinculo_mesmo_projeto` | erro próprio `SN001` → HTTP 422 |
  | R6 | PK composta (decisão, evento) | sem vínculo duplicado, nem com 2 cliques |
  | R4 | `UNIQUE` + `CHECK` | carga idempotente: `INSERT … ON CONFLICT` |
  | A9 | `SELECT … FOR UPDATE` | edições simultâneas não se perdem |

- **Fala:** "A regra está no banco, então vale mesmo que alguém grave por fora da API. E o histórico nunca fica desencontrado, porque entra na mesma transação."

### Slide 5 — Modelagem: ERD e por que essa abordagem (40 s)

- **Na tela:** o ERD na notação de Chen (do relatório, seção 07). Se ficar ilegível, use **só o miolo**: Projeto, Repositório, Evento, Decisão e VINCULA.
- **Fala (as decisões de modelagem):**
  1. Repositório virou **entidade**, e não atributo do projeto. Assim um projeto pode ter vários, e o repositório é o dono dos eventos.
  2. Decisão–Evento é **N:M** com atributo (data do vínculo), então virou entidade associativa com **chave composta**.
  3. Histórico é **entidade no banco** (e não log da aplicação), para entrar nas transações e ser consultável.

### Slide 6 — Banco escolhido (35 s)

- **Na tela:** "PostgreSQL 16 (relacional, OLTP), em Docker e no Neon gerenciado". Três motivos, cada um com a função que o exige:
  - **transações ACID** → A7 (decisão + vínculos + histórico atômicos);
  - **integridade referencial e triggers** → R3 a R6;
  - **busca textual nativa em português** com índice GIN → C1, a função mais usada.
- **Preço da escolha:** um banco de grafos seria mais natural para caminhos. O contorno é a tabela associativa indexada nas duas pontas.

### Slide 7 — Detalhe que merece destaque: a busca (C1) (35 s) ⭐

- **Na tela:** a coluna gerada e o índice (versão simplificada; a completa também pesa o contexto):
  ```sql
  search_vector tsvector GENERATED ALWAYS AS (
      setweight(to_tsvector('portuguese', title), 'A') ||
      setweight(to_tsvector('portuguese', description), 'B')) STORED;
  CREATE INDEX ix_decisions_search ON technical_decisions USING GIN (search_vector);
  ```
  E, ao lado, o resultado: buscar **"bancos"** encontra **"banco"**, com o termo destacado e o título pesando mais.
- **Fala:** "O próprio banco mantém o vetor de busca. A função SQL `buscar_decisoes` ordena por relevância e devolve o trecho destacado."

### Slide 8 — Questões do trabalho (25 s)

Respostas rápidas ao enunciado:
- **3FN:** a V4 removeu `project_id` de eventos (era dependência transitiva) e transformou `github_repo` em tabela. A única exceção é consciente: a coluna gerada da busca.
- **Índices por função:** GIN (C1), parcial de PRs mesclados (C5), linha do tempo (C3).
- **Carga:** API do GitHub, a cada 6 h, incremental por `last_synced_at`, com trava por repositório.
- **Transações:** A7, A6, A9 e A8.

### Slide 9 — Protótipo (25 s)

- **Na tela:** 4 prints em grade:
  1. **Busca** (C1) com termos destacados;
  2. **Decisão** (C2) com issue, PR e commits;
  3. **Nova decisão** (A7) com o seletor de eventos;
  4. **Linha do tempo** (C3) ou **Pendências** (C5).
- **Fala:** "Tudo sobre os dados públicos carregados pelo script de carga."

---

## Prints para tirar (antes da apresentação)

Depois de `docker compose up --build -d` e `./scripts/carga.sh`, entre em `http://localhost:8080/app/` com `demo@sentinel.dev` / `Sentinel-Demo-2026!`:

- [ ] **Busca** com `banco`, mostrando os resultados com `<mark>` destacado (slide 9 e slide 7)
- [ ] **Decisão** aberta, com os eventos ligados agrupados por tipo
- [ ] **Nova decisão**, com alguns eventos marcados
- [ ] **Linha do tempo**, com DECISAO_REGISTRADA e EVENTO_VINCULADO
- [ ] **Pendências** (C5), com PRs mesclados sem decisão
- [ ] Terminal com a saída de `./scripts/demo-funcoes.sh banco`: a parte do `EXPLAIN` com `ix_decisions_search` e o erro `SN001` (opcional, para o slide 4)
- [ ] ERD exportado do relatório (`docs/entrega3/relatorio.html`, seção 07)

## Perguntas prováveis do docente (e respostas curtas)

| Pergunta | Resposta |
|---|---|
| Por que UUID e não inteiro? | O sistema já existia com UUID na API e na implantação; é gerado sem ida ao banco e não expõe a quantidade de registros. A diferença está registrada no relatório (13c). |
| O esquema está mesmo em 3FN? | Sim. Cada tabela tem chave simples ou composta, e nenhum não-chave determina outro. Removemos `project_id` de eventos (transitiva). A única exceção é a coluna **gerada** `search_vector`, mantida pelo próprio SGBD para o índice. |
| Por que trigger e não só a aplicação? | A regra vale para qualquer escrita, inclusive fora da API, e o histórico fica na mesma transação: se a gravação falha, o histórico também não fica. |
| Como evita duplicar eventos na carga? | `UNIQUE (repository_id, type, external_id)` + `INSERT … ON CONFLICT DO UPDATE`. Rodar duas vezes dá o mesmo resultado; `xmax = 0` diz se inseriu ou atualizou. |
| E se duas cargas rodarem juntas? | Um `UPDATE` condicional em `sync_started_at` funciona como trava atômica; a segunda recebe 409. A trava não fica presa durante a chamada de rede. |
| Histórico é entidade fraca? | Não: tem chave própria (`id`), então é forte com participação total no relacionamento com Projeto. |
| Por que índice parcial no C5? | A consulta só olha PRs mesclados; o índice guarda só eles e fica bem menor. |
| Por que relacional e não grafo? | As funções mais frequentes são busca textual e gravações transacionais; os caminhos são curtos (decisão ↔ evento) e uma tabela associativa indexada resolve. |

## O que evitar

- [ ] Não abrir o sistema ao vivo: só prints
- [ ] Não passar o mapa lógico tabela por tabela (o detalhe está no relatório)
- [ ] Não colocar o ERD inteiro se ficar ilegível: use o recorte central
- [ ] Não ler os slides
- [ ] Não falar de gestão do projeto (sprints, CI, DORA): é da outra disciplina
- [ ] Ensaiar para caber em **5 minutos**
