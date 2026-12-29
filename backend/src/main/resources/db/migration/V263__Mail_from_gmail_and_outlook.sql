-- SF-17 lot 1 E-mail Gmail et Outlook : les e-mails échangés avec les clients de l'agence, lus
-- dans la boîte du membre, sont rattachés à leurs dossiers (canal EMAIL de la table message).

-- Un e-mail touche parfois plusieurs dossiers (EX-MEL-004) : une ligne message par dossier, avec
-- la même clé mail_key (Message-ID de l'e-mail, ou identifiant de l'éditeur à défaut). Deux
-- membres qui ont reçu le même e-mail ne le rattachent qu'une fois au même dossier.
-- connection_id : boîte qui l'a lu ; vide une fois cette connexion effacée, l'e-mail reste.
-- thread_id : conversation chez l'éditeur (threadId Gmail, conversationId Outlook), propre à la
-- boîte : une conversation suit le dossier où elle a été rattachée (R-MEL-04).
-- attached_by : membre qui l'a rattaché à la main (EX-MEL-006) ; vide pour un rattachement fait
-- par la synchronisation.
ALTER TABLE message ADD COLUMN connection_id BIGINT;
ALTER TABLE message ADD COLUMN thread_id VARCHAR(255);
ALTER TABLE message ADD COLUMN mail_key VARCHAR(512);
ALTER TABLE message ADD COLUMN cc_address VARCHAR(2000);
ALTER TABLE message ADD COLUMN attached_by VARCHAR(255);
ALTER TABLE message ALTER COLUMN to_address TYPE VARCHAR(2000);
ALTER TABLE message ADD CONSTRAINT fk_message_mail_connection FOREIGN KEY (connection_id)
    REFERENCES integration_connection (id) ON DELETE SET NULL;
ALTER TABLE message ADD CONSTRAINT uk_message_mail_dossier UNIQUE (org_id, dossier_id, mail_key);
CREATE INDEX idx_message_mail_thread ON message (org_id, connection_id, thread_id);
CREATE INDEX idx_message_mail_key ON message (org_id, mail_key);

-- Adresses et domaines « privés » d'un membre (EX-MEL-007, R-MEL-02) : un e-mail où l'un d'eux
-- figure n'est jamais rattaché. address : adresse complète ou domaine (sans @), en minuscules.
CREATE TABLE integration_private_sender (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    address VARCHAR(320) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT uk_integration_private_sender UNIQUE (org_id, user_id, address)
);

-- E-mail retiré d'un dossier par un membre (EX-MEL-006) : la synchronisation ne l'y remet pas.
-- Seule la clé de l'e-mail est gardée, jamais son contenu.
CREATE TABLE mail_dossier_removal (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    mail_key VARCHAR(512) NOT NULL,
    removed_by VARCHAR(255),
    removed_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT uk_mail_dossier_removal UNIQUE (org_id, dossier_id, mail_key),
    CONSTRAINT fk_mail_dossier_removal_dossier FOREIGN KEY (org_id, dossier_id)
        REFERENCES dossier (org_id, id) ON DELETE CASCADE
);

-- Tant que Google n'a pas vérifié l'application et que l'audit CASA n'est pas passé, la lecture
-- de Gmail n'est ouverte qu'aux testeurs inscrits (EX-MEL-014). L'équipe Atlas retire cet accès
-- anticipé depuis Plateforme → Applications reliées le jour où les deux sont obtenus.
INSERT INTO integration_app_status (provider, product, suspended, early_access, updated_at, updated_by)
SELECT 'GOOGLE', 'MAIL', FALSE, TRUE, CURRENT_TIMESTAMP, 'V263'
WHERE NOT EXISTS (
    SELECT 1 FROM integration_app_status WHERE provider = 'GOOGLE' AND product = 'MAIL');
