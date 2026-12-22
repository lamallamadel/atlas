-- Assistant Atlas IA (étape 1) : conversations d'un utilisateur et leurs messages. Seuls les
-- échanges aboutis sont gardés : le message de l'utilisateur et la réponse, ensemble.
CREATE TABLE assistant_conversation (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    title VARCHAR(200) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_assistant_conversation_user ON assistant_conversation (org_id, user_id, updated_at);

CREATE TABLE assistant_message (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    conversation_id BIGINT NOT NULL REFERENCES assistant_conversation (id) ON DELETE CASCADE,
    role VARCHAR(16) NOT NULL,
    content TEXT NOT NULL,
    -- Outils consultés pour cette réponse, séparés par des virgules (ex. « chercher_dossiers,agenda »).
    tools VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_assistant_message_conversation ON assistant_message (conversation_id, id);
