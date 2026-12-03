-- Paramètres, lot 3 : liens privés de diffusion. Un flux d'annonces par portail (Mubawab, Avito)
-- et par agence, un agenda iCal par membre. Le jeton secret fait office de clé : le portail ou le
-- calendrier lit l'adresse sans en-tête. Régénérer le jeton coupe l'ancienne adresse.
CREATE TABLE integration_feed (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    user_id VARCHAR(255),
    token VARCHAR(64) NOT NULL,
    last_fetched_at TIMESTAMP,
    fetch_count BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_integration_feed_token UNIQUE (token)
);

CREATE INDEX idx_integration_feed_org_kind ON integration_feed (org_id, kind, user_id);
