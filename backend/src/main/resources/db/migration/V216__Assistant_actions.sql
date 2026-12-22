-- Assistant Atlas IA (étape 2) : actions proposées par l'assistant. Rien n'est fait sans le clic
-- de l'utilisateur sur « Confirmer » ; la confirmation passe par la route habituelle (accord du
-- client, validation d'un manager, agence en lecture seule).
CREATE TABLE assistant_action (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    conversation_id BIGINT NOT NULL REFERENCES assistant_conversation (id) ON DELETE CASCADE,
    message_id BIGINT NOT NULL REFERENCES assistant_message (id) ON DELETE CASCADE,
    user_id VARCHAR(255) NOT NULL,
    -- WHATSAPP, TACHE, RENDEZ_VOUS, STATUT
    kind VARCHAR(20) NOT NULL,
    dossier_id BIGINT,
    -- Ce qui sera fait, en JSON (texte du message, date, statut visé…).
    payload TEXT NOT NULL,
    summary VARCHAR(300) NOT NULL,
    -- PROPOSEE, FAITE, ANNULEE
    status VARCHAR(16) NOT NULL,
    -- Ce qui s'est passé : résultat, ou raison du dernier refus (la carte reste proposée).
    outcome VARCHAR(500),
    link VARCHAR(200),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_assistant_action_conversation ON assistant_action (conversation_id, id);
CREATE INDEX idx_assistant_action_dossier ON assistant_action (dossier_id);
