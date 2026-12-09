-- Téléphonie par Twilio (appel « pont ») : compte et numéro de l'agence (jeton chiffré), appels
-- lancés depuis un dossier, notés seuls à la fin (issue, durée).
CREATE TABLE voice_provider_config (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    account_sid VARCHAR(64) NOT NULL,
    auth_token_encrypted TEXT NOT NULL,
    caller_number VARCHAR(32) NOT NULL,
    friendly_name VARCHAR(255),
    enabled BOOLEAN NOT NULL,
    verified_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_voice_provider_config_org UNIQUE (org_id)
);

CREATE TABLE voice_call (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    agent_id VARCHAR(255) NOT NULL,
    token VARCHAR(64) NOT NULL,
    provider_call_sid VARCHAR(64),
    status VARCHAR(20) NOT NULL,
    outcome VARCHAR(20),
    duration_seconds INTEGER,
    activity_id BIGINT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_voice_call_token UNIQUE (token)
);

CREATE INDEX idx_voice_call_dossier ON voice_call (dossier_id);
