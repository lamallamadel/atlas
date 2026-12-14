-- Avis des agences (vague 3 du plan « 5 CRM », action 15). Une ligne par agence : l'avis de
-- l'administrateur après 30 jours, ou son « plus tard » (redemandé 30 jours après). L'accord de
-- publication est explicite, décoché par défaut ; le texte accepté et l'heure sont gardés.
CREATE TABLE agency_feedback (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255),
    status VARCHAR(16) NOT NULL,
    rating INTEGER,
    comment TEXT,
    publication_consent BOOLEAN NOT NULL DEFAULT FALSE,
    consent_text VARCHAR(500),
    consent_at TIMESTAMP,
    dismissed_until TIMESTAMP,
    answered_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uq_agency_feedback_org UNIQUE (org_id)
);
