ALTER TABLE projects ADD COLUMN github_repo VARCHAR(200);

CREATE TABLE project_events (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    type VARCHAR(30) NOT NULL,
    external_id VARCHAR(100) NOT NULL,
    title VARCHAR(500) NOT NULL,
    author VARCHAR(120),
    url VARCHAR(500),
    state VARCHAR(30),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    source_updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ux_project_events_source UNIQUE (project_id, type, external_id)
);

CREATE INDEX ix_project_events_project_occurred ON project_events (project_id, occurred_at);

CREATE TABLE decision_event_links (
    id UUID PRIMARY KEY,
    decision_id UUID NOT NULL REFERENCES technical_decisions(id) ON DELETE CASCADE,
    event_id UUID NOT NULL REFERENCES project_events(id) ON DELETE CASCADE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ux_decision_event_links UNIQUE (decision_id, event_id)
);

CREATE INDEX ix_decision_event_links_event ON decision_event_links (event_id);
