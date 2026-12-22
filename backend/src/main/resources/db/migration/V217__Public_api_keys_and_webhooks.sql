-- SF-20 (API publique, Zapier et Make) : modèle de la vague B2.
-- Clé : limite propre (null = limite de son niveau, comme avant) ; la portée reste dans la
-- colonne `scopes` existante (READ, ou READ,WRITE), lue par le lot 3.1.
ALTER TABLE api_key ADD COLUMN requests_per_minute INTEGER;

-- Création de lead idempotente pendant 24 heures (EX-API-008, lot 3.2).
CREATE TABLE api_idempotency (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    api_key_id BIGINT NOT NULL REFERENCES api_key (id),
    idempotency_key VARCHAR(255) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    response_status INTEGER NOT NULL,
    response_body ${json_type},
    expires_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_api_idempotency_key UNIQUE (org_id, idempotency_key)
);

CREATE INDEX idx_api_idempotency_expires ON api_idempotency (expires_at);

-- Abonnements créés par l'écran ou par l'API (Zapier, Make), et échecs de suite (R-API-07).
ALTER TABLE webhook_subscription ADD COLUMN created_via VARCHAR(10) DEFAULT 'UI' NOT NULL;
ALTER TABLE webhook_subscription ADD COLUMN consecutive_failures INTEGER DEFAULT 0 NOT NULL;
