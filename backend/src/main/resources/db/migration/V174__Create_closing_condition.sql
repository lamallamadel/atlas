-- Dernier kilomètre (phase 3) : conditions suspensives et étapes entre le compromis et l'acte,
-- avec leur échéance, la partie qui doit agir, la tâche de l'agent et les rappels au client.
CREATE TABLE closing_condition (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    code VARCHAR(40) NOT NULL,
    label VARCHAR(200) NOT NULL,
    party VARCHAR(16) NOT NULL,
    due_date DATE,
    status VARCHAR(16) NOT NULL,
    position INTEGER NOT NULL,
    remind_client BOOLEAN NOT NULL,
    last_reminder_at TIMESTAMP,
    reminder_count INTEGER NOT NULL,
    reminder_issue VARCHAR(32),
    task_id BIGINT,
    note VARCHAR(500),
    resolved_at TIMESTAMP,
    resolved_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_closing_condition_dossier ON closing_condition (dossier_id, position);
CREATE INDEX idx_closing_condition_due ON closing_condition (status, due_date);
