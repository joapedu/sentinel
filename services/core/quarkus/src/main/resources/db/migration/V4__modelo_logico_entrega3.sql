-- =============================================================================
-- V4 — Modelo lógico da Entrega 3 (IMD0401 · Banco de Dados)
--
-- Alinha o esquema ao ERD da Entrega 2 (E1–E8, regras R1–R8):
--   * E3 Repositório vira tabela própria (antes era projects.github_repo);
--   * E4 Evento passa a pertencer ao Repositório (3FN: sai project_events.project_id);
--   * E6 Relacionamento ganha chave primária composta (decision_id, event_id);
--   * E7 Histórico é criado e alimentado por triggers, na mesma transação da escrita;
--   * E5 Decisão ganha contexto e busca textual (tsvector + GIN);
--   * regras de domínio viram CHECKs, UNIQUEs e um trigger de validação (R6).
-- Os dados existentes são preservados (backfill) antes de cada mudança destrutiva.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- E1 Usuário — nome (R1)
-- -----------------------------------------------------------------------------
ALTER TABLE users ADD COLUMN name VARCHAR(100);
UPDATE users SET name = left(split_part(email, '@', 1), 100);
UPDATE users SET name = rpad(name, 2, '_') WHERE char_length(name) < 2;
ALTER TABLE users ALTER COLUMN name SET NOT NULL;
ALTER TABLE users ADD CONSTRAINT ck_users_name CHECK (char_length(btrim(name)) BETWEEN 2 AND 100);

-- -----------------------------------------------------------------------------
-- E8 Sessão — a expiração precisa ser posterior à criação (R8)
-- -----------------------------------------------------------------------------
ALTER TABLE refresh_sessions ADD CONSTRAINT ck_sessions_expiry CHECK (expires_at > created_at);

-- -----------------------------------------------------------------------------
-- E2 Projeto — descrição e nome único por dono (R1, R2; regra da função A4)
-- -----------------------------------------------------------------------------
ALTER TABLE projects ADD COLUMN description VARCHAR(1000);

-- Antes do índice único, desambigua nomes repetidos que já existam para o mesmo dono.
UPDATE projects p
   SET name = left(p.name, 109) || ' (' || left(p.id::text, 8) || ')'
 WHERE EXISTS (SELECT 1
                 FROM projects q
                WHERE q.owner_id = p.owner_id
                  AND lower(q.name) = lower(p.name)
                  AND (q.created_at, q.id) < (p.created_at, p.id));

CREATE UNIQUE INDEX ux_projects_owner_name ON projects (owner_id, lower(name));

-- NOT VALID: a regra vale para toda escrita nova sem reprovar dados antigos.
ALTER TABLE projects
    ADD CONSTRAINT ck_projects_name CHECK (char_length(btrim(name)) BETWEEN 3 AND 120) NOT VALID;

-- -----------------------------------------------------------------------------
-- E3 Repositório — entidade própria, 1:N com Projeto (R3)
-- -----------------------------------------------------------------------------
CREATE TABLE repositories (
    id              UUID PRIMARY KEY,
    project_id      UUID         NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    owner           VARCHAR(39)  NOT NULL,
    name            VARCHAR(100) NOT NULL,
    url             VARCHAR(500) NOT NULL,
    last_synced_at  TIMESTAMP WITH TIME ZONE,
    sync_started_at TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT ck_repositories_owner CHECK (owner ~ '^[A-Za-z0-9-]+$'),
    CONSTRAINT ck_repositories_name  CHECK (name ~ '^[A-Za-z0-9_.-]+$')
);

-- Um repositório não se repete no mesmo projeto. Como project_id é a primeira
-- coluna, o índice também atende às buscas por projeto (C4, C6, A5).
CREATE UNIQUE INDEX ux_repositories_project_repo ON repositories (project_id, lower(owner), lower(name));

-- Backfill: cada projects.github_repo vira uma linha de repositories.
INSERT INTO repositories (id, project_id, owner, name, url, last_synced_at, created_at)
SELECT gen_random_uuid(),
       p.id,
       split_part(p.github_repo, '/', 1),
       split_part(p.github_repo, '/', 2),
       'https://github.com/' || p.github_repo,
       (SELECT max(e.source_updated_at) FROM project_events e WHERE e.project_id = p.id),
       p.created_at
  FROM projects p
 WHERE p.github_repo IS NOT NULL
   AND p.github_repo <> '';

ALTER TABLE projects DROP COLUMN github_repo;

-- -----------------------------------------------------------------------------
-- E4 Evento técnico — pertence ao Repositório (R3, R4)
-- -----------------------------------------------------------------------------
ALTER TABLE project_events ADD COLUMN repository_id UUID REFERENCES repositories (id) ON DELETE CASCADE;

UPDATE project_events e
   SET repository_id = r.id
  FROM repositories r
 WHERE r.project_id = e.project_id;

-- Eventos sem repositório não são alcançáveis pelo fluxo atual; removidos por segurança.
DELETE FROM project_events WHERE repository_id IS NULL;

ALTER TABLE project_events ALTER COLUMN repository_id SET NOT NULL;

-- 3FN: o projeto do evento é determinado pelo repositório (evento → repositório → projeto).
ALTER TABLE project_events DROP CONSTRAINT ux_project_events_source;
DROP INDEX ix_project_events_project_occurred;
ALTER TABLE project_events DROP COLUMN project_id;

-- R4: um evento é único pelo trio (repositório, tipo, id externo) — base do upsert idempotente.
ALTER TABLE project_events
    ADD CONSTRAINT ux_project_events_source UNIQUE (repository_id, type, external_id);

ALTER TABLE project_events ADD COLUMN description TEXT;

-- Estado no vocabulário da Entrega 2; commits não têm estado.
UPDATE project_events
   SET state = CASE lower(state)
                   WHEN 'open'   THEN 'ABERTO'
                   WHEN 'closed' THEN 'FECHADO'
                   WHEN 'merged' THEN 'MESCLADO'
               END;
UPDATE project_events SET state = NULL      WHERE type = 'COMMIT';
UPDATE project_events SET state = 'FECHADO' WHERE type <> 'COMMIT' AND state IS NULL;
UPDATE project_events SET state = 'FECHADO' WHERE type = 'ISSUE' AND state = 'MESCLADO';

ALTER TABLE project_events
    ADD CONSTRAINT ck_events_type CHECK (type IN ('ISSUE', 'PULL_REQUEST', 'COMMIT')),
    ADD CONSTRAINT ck_events_state CHECK (state IN ('ABERTO', 'FECHADO', 'MESCLADO')),
    ADD CONSTRAINT ck_events_state_by_type CHECK ((type = 'COMMIT') = (state IS NULL)),
    ADD CONSTRAINT ck_events_merged_only_pr CHECK (state <> 'MESCLADO' OR type = 'PULL_REQUEST');

-- C4 listar_eventos_repositorio: filtro por repositório e tipo, do mais recente.
CREATE INDEX ix_events_repository_type_occurred ON project_events (repository_id, type, occurred_at DESC);

-- C5 eventos_sem_decisao: índice parcial só com os PRs mesclados.
CREATE INDEX ix_events_merged_prs ON project_events (repository_id, occurred_at DESC)
    WHERE type = 'PULL_REQUEST' AND state = 'MESCLADO';

-- -----------------------------------------------------------------------------
-- E5 Decisão técnica — contexto, validações e busca textual (R5)
-- description guarda a JUSTIFICATIVA da Entrega 2.
-- -----------------------------------------------------------------------------
ALTER TABLE technical_decisions ADD COLUMN context TEXT;

ALTER TABLE technical_decisions
    ADD CONSTRAINT ck_decisions_title CHECK (char_length(btrim(title)) BETWEEN 5 AND 200) NOT VALID,
    ADD CONSTRAINT ck_decisions_rationale CHECK (char_length(btrim(description)) BETWEEN 10 AND 5000) NOT VALID,
    ADD CONSTRAINT ck_decisions_context CHECK (context IS NULL OR char_length(context) <= 5000),
    ADD CONSTRAINT ck_decisions_status CHECK (status IN ('PROPOSED', 'ACCEPTED', 'DEPRECATED', 'REJECTED'));

-- Vetor de busca mantido pelo próprio banco (coluna gerada): o título pesa mais (A)
-- que o contexto e a justificativa (B). Dicionário português: "decisões" casa com "decisão".
ALTER TABLE technical_decisions
    ADD COLUMN search_vector tsvector GENERATED ALWAYS AS (
        setweight(to_tsvector('portuguese', coalesce(title, '')), 'A') ||
        setweight(to_tsvector('portuguese', coalesce(context, '')), 'B') ||
        setweight(to_tsvector('portuguese', coalesce(description, '')), 'B')
    ) STORED;

-- C1 buscar_decisoes: índice invertido sobre o vetor de busca.
CREATE INDEX ix_decisions_search ON technical_decisions USING GIN (search_vector);

-- C1 (filtro por projeto e ordenação por data) e C6 (contagem por projeto).
DROP INDEX ix_decisions_project_id;
CREATE INDEX ix_decisions_project_date ON technical_decisions (project_id, decision_date DESC);

-- -----------------------------------------------------------------------------
-- E6 Relacionamento — entidade associativa com PK composta (R6)
-- -----------------------------------------------------------------------------
ALTER TABLE decision_event_links DROP COLUMN id;
ALTER TABLE decision_event_links DROP CONSTRAINT ux_decision_event_links;
ALTER TABLE decision_event_links
    ADD CONSTRAINT pk_decision_event_links PRIMARY KEY (decision_id, event_id);
-- ix_decision_event_links_event (event_id), criado na V3, atende C5 e a busca reversa.

-- -----------------------------------------------------------------------------
-- E7 Histórico — ações do projeto (R7)
-- -----------------------------------------------------------------------------
CREATE TABLE project_history (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id  UUID        NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    action      VARCHAR(40) NOT NULL,
    description TEXT        NOT NULL,
    details     JSONB,
    -- clock_timestamp(): duas ações da mesma transação ficam em ordem.
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_history_action CHECK (action IN (
        'PROJETO_CRIADO', 'REPOSITORIO_VINCULADO', 'REPOSITORIO_SINCRONIZADO', 'FALHA_SINCRONIZACAO',
        'DECISAO_REGISTRADA', 'DECISAO_ALTERADA', 'EVENTO_VINCULADO'))
);

-- C3 linha_do_tempo_projeto.
CREATE INDEX ix_history_project_created ON project_history (project_id, created_at DESC);

-- Backfill do histórico com o que já existia antes da V4.
INSERT INTO project_history (project_id, action, description, created_at)
SELECT id, 'PROJETO_CRIADO', format('Projeto "%s" criado', name), created_at
  FROM projects;

INSERT INTO project_history (project_id, action, description, created_at)
SELECT project_id, 'REPOSITORIO_VINCULADO', format('Repositório %s/%s vinculado', owner, name), created_at
  FROM repositories;

INSERT INTO project_history (project_id, action, description, details, created_at)
SELECT project_id, 'DECISAO_REGISTRADA', format('Decisão "%s" registrada', title),
       jsonb_build_object('decisionId', id), created_at
  FROM technical_decisions;

INSERT INTO project_history (project_id, action, description, details, created_at)
SELECT d.project_id, 'EVENTO_VINCULADO', format('%s %s vinculado à decisão "%s"', e.type, e.external_id, d.title),
       jsonb_build_object('decisionId', l.decision_id, 'eventId', l.event_id), l.created_at
  FROM decision_event_links l
  JOIN technical_decisions d ON d.id = l.decision_id
  JOIN project_events e ON e.id = l.event_id;

-- =============================================================================
-- Regras no banco: funções e triggers
-- =============================================================================

-- R7 — grava no histórico, na MESMA transação, cada ação relevante sobre o projeto.
-- Se a escrita principal falhar, o histórico também não fica gravado (e vice-versa).
CREATE OR REPLACE FUNCTION fn_registrar_historico() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_project_id UUID;
    v_anterior   JSONB := '{}'::jsonb;
    v_descricao  TEXT;
BEGIN
    IF TG_TABLE_NAME = 'projects' THEN
        INSERT INTO project_history (project_id, action, description)
        VALUES (NEW.id, 'PROJETO_CRIADO', format('Projeto "%s" criado', NEW.name));

    ELSIF TG_TABLE_NAME = 'repositories' THEN
        INSERT INTO project_history (project_id, action, description, details)
        VALUES (NEW.project_id, 'REPOSITORIO_VINCULADO',
                format('Repositório %s/%s vinculado', NEW.owner, NEW.name),
                jsonb_build_object('repositoryId', NEW.id));

    ELSIF TG_TABLE_NAME = 'technical_decisions' AND TG_OP = 'INSERT' THEN
        INSERT INTO project_history (project_id, action, description, details)
        VALUES (NEW.project_id, 'DECISAO_REGISTRADA',
                format('Decisão "%s" registrada', NEW.title),
                jsonb_build_object('decisionId', NEW.id));

    ELSIF TG_TABLE_NAME = 'technical_decisions' AND TG_OP = 'UPDATE' THEN
        -- Guarda só o valor ANTIGO dos campos que realmente mudaram (o texto antigo não se perde).
        IF NEW.title IS DISTINCT FROM OLD.title THEN
            v_anterior := v_anterior || jsonb_build_object('title', OLD.title);
        END IF;
        IF NEW.context IS DISTINCT FROM OLD.context THEN
            v_anterior := v_anterior || jsonb_build_object('context', OLD.context);
        END IF;
        IF NEW.description IS DISTINCT FROM OLD.description THEN
            v_anterior := v_anterior || jsonb_build_object('description', OLD.description);
        END IF;
        IF v_anterior <> '{}'::jsonb THEN
            INSERT INTO project_history (project_id, action, description, details)
            VALUES (NEW.project_id, 'DECISAO_ALTERADA',
                    format('Decisão "%s" alterada', NEW.title),
                    jsonb_build_object('decisionId', NEW.id, 'anterior', v_anterior));
        END IF;

    ELSIF TG_TABLE_NAME = 'decision_event_links' THEN
        SELECT d.project_id, format('%s %s vinculado à decisão "%s"', e.type, e.external_id, d.title)
          INTO v_project_id, v_descricao
          FROM technical_decisions d, project_events e
         WHERE d.id = NEW.decision_id
           AND e.id = NEW.event_id;
        INSERT INTO project_history (project_id, action, description, details)
        VALUES (v_project_id, 'EVENTO_VINCULADO', v_descricao,
                jsonb_build_object('decisionId', NEW.decision_id, 'eventId', NEW.event_id));
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER trg_historico_projetos
    AFTER INSERT ON projects
    FOR EACH ROW EXECUTE FUNCTION fn_registrar_historico();

CREATE TRIGGER trg_historico_repositorios
    AFTER INSERT ON repositories
    FOR EACH ROW EXECUTE FUNCTION fn_registrar_historico();

CREATE TRIGGER trg_historico_decisoes_insert
    AFTER INSERT ON technical_decisions
    FOR EACH ROW EXECUTE FUNCTION fn_registrar_historico();

CREATE TRIGGER trg_historico_decisoes_update
    AFTER UPDATE OF title, context, description ON technical_decisions
    FOR EACH ROW EXECUTE FUNCTION fn_registrar_historico();

CREATE TRIGGER trg_historico_vinculos
    AFTER INSERT ON decision_event_links
    FOR EACH ROW EXECUTE FUNCTION fn_registrar_historico();

-- R6 — decisão e evento precisam ser do mesmo projeto. A regra fica no banco para valer
-- mesmo fora da API. Erro com código próprio (SN001), traduzido pela aplicação em HTTP 422.
CREATE OR REPLACE FUNCTION fn_validar_vinculo_mesmo_projeto() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_projeto_decisao UUID;
    v_projeto_evento  UUID;
BEGIN
    SELECT d.project_id INTO v_projeto_decisao
      FROM technical_decisions d
     WHERE d.id = NEW.decision_id;

    SELECT r.project_id INTO v_projeto_evento
      FROM project_events e
      JOIN repositories r ON r.id = e.repository_id
     WHERE e.id = NEW.event_id;

    IF v_projeto_decisao IS NULL OR v_projeto_evento IS NULL
       OR v_projeto_decisao <> v_projeto_evento THEN
        RAISE EXCEPTION 'O evento % não pertence ao projeto da decisão %', NEW.event_id, NEW.decision_id
            USING ERRCODE = 'SN001';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER trg_vinculo_mesmo_projeto
    BEFORE INSERT OR UPDATE ON decision_event_links
    FOR EACH ROW EXECUTE FUNCTION fn_validar_vinculo_mesmo_projeto();

-- C1 buscar_decisoes — busca textual em português sobre título, contexto e justificativa.
-- Ordena por relevância (ts_rank) e, no empate, pela data mais recente.
-- Devolve o trecho da justificativa com os termos destacados e o total de resultados.
CREATE OR REPLACE FUNCTION buscar_decisoes(
    p_projeto     UUID,
    p_termo       TEXT,
    p_inicio      DATE,
    p_fim         DATE,
    p_tipo_evento TEXT,
    p_limite      INTEGER,
    p_offset      INTEGER
)
RETURNS TABLE (
    decisao_id      UUID,
    titulo          TEXT,
    trecho          TEXT,
    data_decisao    DATE,
    eventos_ligados BIGINT,
    relevancia      REAL,
    total           BIGINT
)
LANGUAGE sql STABLE AS $$
    WITH consulta AS (
        SELECT websearch_to_tsquery('portuguese', p_termo) AS q
    )
    SELECT d.id,
           d.title::text,
           ts_headline('portuguese', d.description, c.q,
                       'StartSel=<mark>, StopSel=</mark>, MaxWords=35, MinWords=12, MaxFragments=1'),
           d.decision_date,
           (SELECT count(*) FROM decision_event_links l WHERE l.decision_id = d.id),
           ts_rank(d.search_vector, c.q),
           count(*) OVER ()
      FROM technical_decisions d
     CROSS JOIN consulta c
     WHERE d.project_id = p_projeto
       AND d.search_vector @@ c.q
       AND (p_inicio IS NULL OR d.decision_date >= p_inicio)
       AND (p_fim IS NULL OR d.decision_date <= p_fim)
       AND (p_tipo_evento IS NULL OR EXISTS (
               SELECT 1
                 FROM decision_event_links l
                 JOIN project_events e ON e.id = l.event_id
                WHERE l.decision_id = d.id
                  AND e.type = p_tipo_evento))
     ORDER BY ts_rank(d.search_vector, c.q) DESC, d.decision_date DESC, d.id
     LIMIT p_limite OFFSET p_offset
$$;

-- C5 eventos_sem_decisao — PRs mesclados nos últimos N dias sem nenhuma decisão ligada:
-- mudanças que entraram no código sem o motivo registrado.
CREATE OR REPLACE FUNCTION eventos_sem_decisao(p_projeto UUID, p_dias INTEGER)
RETURNS TABLE (
    evento_id   UUID,
    repositorio TEXT,
    numero      TEXT,
    titulo      TEXT,
    autor       TEXT,
    data_evento TIMESTAMP WITH TIME ZONE,
    url         TEXT
)
LANGUAGE sql STABLE AS $$
    SELECT e.id,
           r.owner || '/' || r.name,
           e.external_id::text,
           e.title::text,
           e.author::text,
           e.occurred_at,
           e.url::text
      FROM repositories r
      JOIN project_events e ON e.repository_id = r.id
     WHERE r.project_id = p_projeto
       AND e.type = 'PULL_REQUEST'
       AND e.state = 'MESCLADO'
       AND e.occurred_at >= now() - make_interval(days => p_dias)
       AND NOT EXISTS (SELECT 1 FROM decision_event_links l WHERE l.event_id = e.id)
     ORDER BY e.occurred_at DESC
$$;
