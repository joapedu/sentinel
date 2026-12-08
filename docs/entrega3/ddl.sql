-- =============================================================================
-- SENTINEL — DDL consolidado do esquema lógico (Entrega 3, IMD0401)
--
-- Este arquivo mostra o ESTADO FINAL do banco depois das migrações Flyway
-- V1 a V4, num script único e legível, para o relatório e para o .zip.
-- A fonte de verdade continua sendo services/core/quarkus/src/main/resources/db/migration/
-- (é o que a aplicação executa). Num banco vazio, este script cria o mesmo esquema.
--
-- SGBD: PostgreSQL 16 (Docker local: postgres:16-alpine; gerenciado: Neon).
-- =============================================================================

-- -----------------------------------------------------------------------------
-- E1 USUÁRIO (R1)
-- -----------------------------------------------------------------------------
CREATE TABLE users (
    id            UUID PRIMARY KEY,
    email         VARCHAR(320) NOT NULL,
    name          VARCHAR(100) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,          -- bcrypt; a senha nunca é guardada
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_users_name CHECK (char_length(btrim(name)) BETWEEN 2 AND 100)
);
CREATE UNIQUE INDEX ux_users_email ON users (email);   -- A1: email não repete

-- -----------------------------------------------------------------------------
-- E8 SESSÃO (R8) — 1:N com Usuário, participação total da Sessão
-- revogada (Entrega 2) = revoked_at IS NOT NULL (atributo derivado)
-- -----------------------------------------------------------------------------
CREATE TABLE refresh_sessions (
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES users (id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,         -- SHA-256 do token; C7/A3 buscam por ele
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT ck_sessions_expiry CHECK (expires_at > created_at)
);
CREATE INDEX ix_refresh_sessions_user_id ON refresh_sessions (user_id);

-- -----------------------------------------------------------------------------
-- E2 PROJETO (R1, R2) — 1:N com Usuário, participação total do Projeto
-- -----------------------------------------------------------------------------
CREATE TABLE projects (
    id          UUID PRIMARY KEY,
    owner_id    UUID         NOT NULL REFERENCES users (id),
    name        VARCHAR(120) NOT NULL,
    description VARCHAR(1000),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_projects_name CHECK (char_length(btrim(name)) BETWEEN 3 AND 120)
);
CREATE INDEX ix_projects_owner_id ON projects (owner_id);                       -- C6
CREATE UNIQUE INDEX ux_projects_owner_name ON projects (owner_id, lower(name));   -- A4

-- -----------------------------------------------------------------------------
-- E3 REPOSITÓRIO (R3) — 1:N com Projeto, participação total do Repositório
-- -----------------------------------------------------------------------------
CREATE TABLE repositories (
    id              UUID PRIMARY KEY,
    project_id      UUID         NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    owner           VARCHAR(39)  NOT NULL,
    name            VARCHAR(100) NOT NULL,
    url             VARCHAR(500) NOT NULL,
    last_synced_at  TIMESTAMP WITH TIME ZONE,      -- ultima_sincronizacao
    sync_started_at TIMESTAMP WITH TIME ZONE,      -- trava da sincronização (A6)
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT ck_repositories_owner CHECK (owner ~ '^[A-Za-z0-9-]+$'),
    CONSTRAINT ck_repositories_name  CHECK (name ~ '^[A-Za-z0-9_.-]+$')
);
-- A5: o mesmo repositório não se repete no projeto; também serve às buscas por projeto (C4, C6).
CREATE UNIQUE INDEX ux_repositories_project_repo ON repositories (project_id, lower(owner), lower(name));

-- -----------------------------------------------------------------------------
-- E4 EVENTO TÉCNICO (R4) — 1:N com Repositório, participação total do Evento
-- -----------------------------------------------------------------------------
CREATE TABLE project_events (
    id                UUID PRIMARY KEY,
    repository_id     UUID         NOT NULL REFERENCES repositories (id) ON DELETE CASCADE,
    type              VARCHAR(30)  NOT NULL,
    external_id       VARCHAR(100) NOT NULL,       -- número da issue/PR ou SHA do commit
    title             VARCHAR(500) NOT NULL,
    description       TEXT,
    author            VARCHAR(120),
    url               VARCHAR(500),
    state             VARCHAR(30),
    occurred_at       TIMESTAMP WITH TIME ZONE NOT NULL,   -- data_evento
    source_updated_at TIMESTAMP WITH TIME ZONE NOT NULL,   -- última atualização no GitHub
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ux_project_events_source UNIQUE (repository_id, type, external_id),   -- R4, upsert
    CONSTRAINT ck_events_type CHECK (type IN ('ISSUE', 'PULL_REQUEST', 'COMMIT')),
    CONSTRAINT ck_events_state CHECK (state IN ('ABERTO', 'FECHADO', 'MESCLADO')),
    CONSTRAINT ck_events_state_by_type CHECK ((type = 'COMMIT') = (state IS NULL)),
    CONSTRAINT ck_events_merged_only_pr CHECK (state <> 'MESCLADO' OR type = 'PULL_REQUEST')
);
CREATE INDEX ix_events_repository_type_occurred ON project_events (repository_id, type, occurred_at DESC);  -- C4
CREATE INDEX ix_events_merged_prs ON project_events (repository_id, occurred_at DESC)
    WHERE type = 'PULL_REQUEST' AND state = 'MESCLADO';                                                    -- C5

-- -----------------------------------------------------------------------------
-- E5 DECISÃO TÉCNICA (R5) — 1:N com Projeto, participação total da Decisão
-- description = justificativa (Entrega 2)
-- -----------------------------------------------------------------------------
CREATE TABLE technical_decisions (
    id            UUID PRIMARY KEY,
    project_id    UUID         NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    title         VARCHAR(200) NOT NULL,
    context       TEXT,
    description   TEXT         NOT NULL,
    status        VARCHAR(30)  NOT NULL,
    author        VARCHAR(120) NOT NULL,
    decision_date DATE         NOT NULL,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    search_vector tsvector GENERATED ALWAYS AS (
        setweight(to_tsvector('portuguese', coalesce(title, '')), 'A') ||
        setweight(to_tsvector('portuguese', coalesce(context, '')), 'B') ||
        setweight(to_tsvector('portuguese', coalesce(description, '')), 'B')
    ) STORED,
    CONSTRAINT ck_decisions_title CHECK (char_length(btrim(title)) BETWEEN 5 AND 200),
    CONSTRAINT ck_decisions_rationale CHECK (char_length(btrim(description)) BETWEEN 10 AND 5000),
    CONSTRAINT ck_decisions_context CHECK (context IS NULL OR char_length(context) <= 5000),
    CONSTRAINT ck_decisions_status CHECK (status IN ('PROPOSED', 'ACCEPTED', 'DEPRECATED', 'REJECTED'))
);
CREATE INDEX ix_decisions_status ON technical_decisions (status);
CREATE INDEX ix_decisions_project_date ON technical_decisions (project_id, decision_date DESC);  -- C1, C6
CREATE INDEX ix_decisions_search ON technical_decisions USING GIN (search_vector);              -- C1

-- -----------------------------------------------------------------------------
-- E6 RELACIONAMENTO (R6) — entidade associativa do N:M Decisão–Evento
-- -----------------------------------------------------------------------------
CREATE TABLE decision_event_links (
    decision_id UUID NOT NULL REFERENCES technical_decisions (id) ON DELETE CASCADE,
    event_id    UUID NOT NULL REFERENCES project_events (id) ON DELETE CASCADE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,     -- data_vinculo
    CONSTRAINT pk_decision_event_links PRIMARY KEY (decision_id, event_id)   -- A8: não repete
);
CREATE INDEX ix_decision_event_links_event ON decision_event_links (event_id);   -- C5 (NOT EXISTS)

-- -----------------------------------------------------------------------------
-- E7 HISTÓRICO (R7) — 1:N com Projeto, participação total do Histórico
-- -----------------------------------------------------------------------------
CREATE TABLE project_history (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id  UUID        NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    action      VARCHAR(40) NOT NULL,
    description TEXT        NOT NULL,
    details     JSONB,                                   -- valores antigos, totais da carga
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_history_action CHECK (action IN (
        'PROJETO_CRIADO', 'REPOSITORIO_VINCULADO', 'REPOSITORIO_SINCRONIZADO', 'FALHA_SINCRONIZACAO',
        'DECISAO_REGISTRADA', 'DECISAO_ALTERADA', 'EVENTO_VINCULADO'))
);
CREATE INDEX ix_history_project_created ON project_history (project_id, created_at DESC);   -- C3

-- =============================================================================
-- Regras no banco
-- =============================================================================

-- R7: histórico gravado na mesma transação da escrita principal.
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
        VALUES (NEW.project_id, 'DECISAO_REGISTRADA', format('Decisão "%s" registrada', NEW.title),
                jsonb_build_object('decisionId', NEW.id));
    ELSIF TG_TABLE_NAME = 'technical_decisions' AND TG_OP = 'UPDATE' THEN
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
            VALUES (NEW.project_id, 'DECISAO_ALTERADA', format('Decisão "%s" alterada', NEW.title),
                    jsonb_build_object('decisionId', NEW.id, 'anterior', v_anterior));
        END IF;
    ELSIF TG_TABLE_NAME = 'decision_event_links' THEN
        SELECT d.project_id, format('%s %s vinculado à decisão "%s"', e.type, e.external_id, d.title)
          INTO v_project_id, v_descricao
          FROM technical_decisions d, project_events e
         WHERE d.id = NEW.decision_id AND e.id = NEW.event_id;
        INSERT INTO project_history (project_id, action, description, details)
        VALUES (v_project_id, 'EVENTO_VINCULADO', v_descricao,
                jsonb_build_object('decisionId', NEW.decision_id, 'eventId', NEW.event_id));
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER trg_historico_projetos AFTER INSERT ON projects
    FOR EACH ROW EXECUTE FUNCTION fn_registrar_historico();
CREATE TRIGGER trg_historico_repositorios AFTER INSERT ON repositories
    FOR EACH ROW EXECUTE FUNCTION fn_registrar_historico();
CREATE TRIGGER trg_historico_decisoes_insert AFTER INSERT ON technical_decisions
    FOR EACH ROW EXECUTE FUNCTION fn_registrar_historico();
CREATE TRIGGER trg_historico_decisoes_update AFTER UPDATE OF title, context, description ON technical_decisions
    FOR EACH ROW EXECUTE FUNCTION fn_registrar_historico();
CREATE TRIGGER trg_historico_vinculos AFTER INSERT ON decision_event_links
    FOR EACH ROW EXECUTE FUNCTION fn_registrar_historico();

-- R6: decisão e evento do mesmo projeto (SQLSTATE próprio SN001 → HTTP 422).
CREATE OR REPLACE FUNCTION fn_validar_vinculo_mesmo_projeto() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_projeto_decisao UUID;
    v_projeto_evento  UUID;
BEGIN
    SELECT d.project_id INTO v_projeto_decisao FROM technical_decisions d WHERE d.id = NEW.decision_id;
    SELECT r.project_id INTO v_projeto_evento
      FROM project_events e JOIN repositories r ON r.id = e.repository_id
     WHERE e.id = NEW.event_id;
    IF v_projeto_decisao IS NULL OR v_projeto_evento IS NULL OR v_projeto_decisao <> v_projeto_evento THEN
        RAISE EXCEPTION 'O evento % não pertence ao projeto da decisão %', NEW.event_id, NEW.decision_id
            USING ERRCODE = 'SN001';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER trg_vinculo_mesmo_projeto BEFORE INSERT OR UPDATE ON decision_event_links
    FOR EACH ROW EXECUTE FUNCTION fn_validar_vinculo_mesmo_projeto();

-- C1 buscar_decisoes
CREATE OR REPLACE FUNCTION buscar_decisoes(
    p_projeto UUID, p_termo TEXT, p_inicio DATE, p_fim DATE, p_tipo_evento TEXT, p_limite INTEGER, p_offset INTEGER)
RETURNS TABLE (decisao_id UUID, titulo TEXT, trecho TEXT, data_decisao DATE,
               eventos_ligados BIGINT, relevancia REAL, total BIGINT)
LANGUAGE sql STABLE AS $$
    WITH consulta AS (SELECT websearch_to_tsquery('portuguese', p_termo) AS q)
    SELECT d.id, d.title::text,
           ts_headline('portuguese', d.description, c.q,
                       'StartSel=<mark>, StopSel=</mark>, MaxWords=35, MinWords=12, MaxFragments=1'),
           d.decision_date,
           (SELECT count(*) FROM decision_event_links l WHERE l.decision_id = d.id),
           ts_rank(d.search_vector, c.q),
           count(*) OVER ()
      FROM technical_decisions d CROSS JOIN consulta c
     WHERE d.project_id = p_projeto
       AND d.search_vector @@ c.q
       AND (p_inicio IS NULL OR d.decision_date >= p_inicio)
       AND (p_fim IS NULL OR d.decision_date <= p_fim)
       AND (p_tipo_evento IS NULL OR EXISTS (
               SELECT 1 FROM decision_event_links l JOIN project_events e ON e.id = l.event_id
                WHERE l.decision_id = d.id AND e.type = p_tipo_evento))
     ORDER BY ts_rank(d.search_vector, c.q) DESC, d.decision_date DESC, d.id
     LIMIT p_limite OFFSET p_offset
$$;

-- C5 eventos_sem_decisao
CREATE OR REPLACE FUNCTION eventos_sem_decisao(p_projeto UUID, p_dias INTEGER)
RETURNS TABLE (evento_id UUID, repositorio TEXT, numero TEXT, titulo TEXT, autor TEXT,
               data_evento TIMESTAMP WITH TIME ZONE, url TEXT)
LANGUAGE sql STABLE AS $$
    SELECT e.id, r.owner || '/' || r.name, e.external_id::text, e.title::text, e.author::text, e.occurred_at, e.url::text
      FROM repositories r JOIN project_events e ON e.repository_id = r.id
     WHERE r.project_id = p_projeto
       AND e.type = 'PULL_REQUEST' AND e.state = 'MESCLADO'
       AND e.occurred_at >= now() - make_interval(days => p_dias)
       AND NOT EXISTS (SELECT 1 FROM decision_event_links l WHERE l.event_id = e.id)
     ORDER BY e.occurred_at DESC
$$;
