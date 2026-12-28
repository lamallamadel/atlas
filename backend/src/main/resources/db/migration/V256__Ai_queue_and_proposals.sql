-- SF-27 (A11, A13) : travaux préparés par Atlas en arrière-plan, et ce qu'il propose à l'agent.
CREATE TABLE agent_task (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    kind VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    due_at TIMESTAMP WITH TIME ZONE NOT NULL,
    priority INTEGER NOT NULL,
    attempts INTEGER NOT NULL,
    -- Pris par une exécution jusque-là ; au-delà, une autre le reprend.
    leased_until TIMESTAMP WITH TIME ZONE,
    -- Un seul travail en attente par dossier et par genre ; vidé dès qu'il est pris.
    open_key VARCHAR(120),
    -- Heure de l'appel au modèle, pour le plafond du jour.
    called_at TIMESTAMP WITH TIME ZONE,
    reason VARCHAR(200),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_agent_task_open UNIQUE (open_key),
    CONSTRAINT ck_agent_task_kind CHECK (kind IN ('READ_CRITERIA', 'DRAFT_FOLLOW_UP')),
    CONSTRAINT ck_agent_task_status CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED')),
    CONSTRAINT fk_agent_task_dossier FOREIGN KEY (org_id, dossier_id)
        REFERENCES dossier (org_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_agent_task_due ON agent_task (status, due_at);
CREATE INDEX idx_agent_task_called ON agent_task (org_id, called_at);

CREATE TABLE ai_proposal (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    kind VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    -- Pourquoi Atlas le propose, en une phrase.
    reason VARCHAR(300) NOT NULL,
    -- Critères et citations, ou brouillon de message, en JSON.
    content TEXT NOT NULL,
    annonce_id BIGINT,
    decided_by VARCHAR(255),
    decided_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT ck_ai_proposal_kind CHECK (kind IN ('CRITERIA', 'FOLLOW_UP')),
    CONSTRAINT ck_ai_proposal_status CHECK (status IN ('PROPOSED', 'ACCEPTED', 'DISMISSED')),
    CONSTRAINT fk_ai_proposal_dossier FOREIGN KEY (org_id, dossier_id)
        REFERENCES dossier (org_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_ai_proposal_dossier ON ai_proposal (org_id, dossier_id, status);
