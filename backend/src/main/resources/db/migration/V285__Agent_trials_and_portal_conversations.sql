-- Les échanges ne conservent que des codes de sujets, jamais le texte du visiteur.
CREATE TABLE portal_conversation (
    id VARCHAR(36) PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    mode VARCHAR(12) NOT NULL,
    language VARCHAR(8) NOT NULL,
    lines VARCHAR(1024) NOT NULL,
    message_count INTEGER NOT NULL CHECK (message_count BETWEEN 0 AND 30),
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_portal_expiration ON portal_conversation(expires_at);
CREATE TABLE portal_ai_spend (
    period_start DATE PRIMARY KEY, reserved_centimes BIGINT NOT NULL
);
CREATE TABLE agent_trial (
    id BIGSERIAL PRIMARY KEY, org_id VARCHAR(255) NOT NULL,
    agent_key VARCHAR(30) NOT NULL, passed BOOLEAN NOT NULL, tested_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_agent_trial ON agent_trial(org_id,agent_key,id);
