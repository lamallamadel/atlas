-- Atlas IA, étape 5c : WhatsApp de l'agent. Le numéro n'est relié qu'une fois prouvé : l'agent
-- envoie depuis son téléphone le code affiché dans Atlas (seul son haché est gardé, 15 minutes).
CREATE TABLE assistant_whatsapp_link (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    -- Prénom et rôle d'agence lus dans le jeton quand la personne relie ou ouvre la page :
    -- les questions par WhatsApp gardent les droits de ce rôle.
    user_name VARCHAR(255),
    agency_role VARCHAR(16) NOT NULL,
    -- Numéro prouvé, au format +chiffres ; vide tant que le code n'est pas revenu.
    phone VARCHAR(32),
    code_hash VARCHAR(64),
    code_expires_at TIMESTAMP,
    verified_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_assistant_whatsapp_link_user UNIQUE (org_id, user_id),
    CONSTRAINT uk_assistant_whatsapp_link_phone UNIQUE (org_id, phone)
);

-- Messages WhatsApp d'Atlas IA, sans leur texte : un message reçu une seule fois (Meta peut le
-- renvoyer), et les pages programmées annoncées par le modèle, envoyées en entier à la réponse.
CREATE TABLE assistant_whatsapp_event (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    -- RECU, PAGE_A_ENVOYER, PAGE_ENVOYEE
    kind VARCHAR(20) NOT NULL,
    provider_message_id VARCHAR(255),
    conversation_id BIGINT REFERENCES assistant_conversation (id) ON DELETE CASCADE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_assistant_whatsapp_event_message UNIQUE (provider_message_id)
);

ALTER TABLE assistant_schedule ADD COLUMN whatsapp_enabled BOOLEAN DEFAULT FALSE NOT NULL;
