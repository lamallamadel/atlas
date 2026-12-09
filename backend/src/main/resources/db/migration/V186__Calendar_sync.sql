-- Synchronisation des agendas Google et Outlook (par membre de l'agence) : connexion OAuth (jetons
-- chiffrés), rendez-vous Atlas poussés comme événements, plages occupées relevées pour ne pas
-- proposer de visite pendant un rendez-vous personnel.
CREATE TABLE calendar_connection (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    provider VARCHAR(20) NOT NULL,
    account_email VARCHAR(320),
    access_token_encrypted TEXT,
    refresh_token_encrypted TEXT,
    token_expires_at TIMESTAMP,
    status VARCHAR(20) NOT NULL,
    last_sync_at TIMESTAMP,
    last_error VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_calendar_connection_user UNIQUE (org_id, user_id)
);

CREATE TABLE calendar_oauth_state (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    provider VARCHAR(20) NOT NULL,
    state_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_calendar_oauth_state UNIQUE (state_hash)
);

CREATE TABLE calendar_event_link (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT NOT NULL REFERENCES calendar_connection (id) ON DELETE CASCADE,
    appointment_id BIGINT NOT NULL,
    external_id VARCHAR(1024) NOT NULL,
    content_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_calendar_event_link UNIQUE (connection_id, appointment_id)
);

CREATE TABLE calendar_busy_block (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT NOT NULL REFERENCES calendar_connection (id) ON DELETE CASCADE,
    user_id VARCHAR(255) NOT NULL,
    start_at TIMESTAMP NOT NULL,
    end_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_calendar_busy_block_user ON calendar_busy_block (org_id, user_id, start_at);
