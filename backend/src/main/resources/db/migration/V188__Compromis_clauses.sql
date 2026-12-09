-- Conditions particulières d'un compromis : clauses validées par l'agent (rédigées par lui ou
-- proposées par le LLM du brain puis relues), reprises dans le projet de compromis.
CREATE TABLE compromis_clause (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    position INTEGER NOT NULL,
    text VARCHAR(1500) NOT NULL,
    ai_drafted BOOLEAN NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_compromis_clause_dossier ON compromis_clause (org_id, dossier_id);
