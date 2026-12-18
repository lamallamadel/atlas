-- Socle des intégrations (SF-15, lot 1.1) : une seule table pour toutes les applications reliées
-- par un membre (portée USER) ou par l'agence (portée ORG), jetons chiffrés (Jasypt), état du cycle
-- de vie. Les connexions d'agenda (calendar_connection) y seront recopiées au lot 1.4, quand
-- l'agenda passera sur le socle ; d'ici là, elles restent dans leur table.

CREATE TABLE integration_connection (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    -- Vide pour une connexion d'agence (portée ORG).
    user_id VARCHAR(255),
    provider VARCHAR(20) NOT NULL,
    product VARCHAR(20) NOT NULL,
    scope_level VARCHAR(10) NOT NULL,
    -- Identifiant du compte chez l'éditeur (adresse, identifiant de portail…), et ce qu'on en montre.
    account_id VARCHAR(320) NOT NULL,
    account_label VARCHAR(320),
    granted_scopes TEXT,
    access_token_encrypted TEXT,
    refresh_token_encrypted TEXT,
    token_expires_at TIMESTAMP,
    status VARCHAR(20) NOT NULL,
    status_since TIMESTAMP NOT NULL,
    -- Statut d'avant une suspension par l'équipe Atlas, rendu à la levée.
    status_before_suspension VARCHAR(20),
    last_sync_at TIMESTAMP,
    sync_cursor TEXT,
    -- Erreurs passagères : nombre d'échecs de suite, depuis quand, prochain essai (délai croissant ou
    -- délai demandé par l'éditeur après un 429).
    failure_count INT NOT NULL DEFAULT 0,
    failing_since TIMESTAMP,
    next_attempt_at TIMESTAMP,
    last_error_code VARCHAR(64),
    -- Notification « à reconnecter » envoyée une seule fois par épisode.
    reconnect_notified_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    -- R-INT-03 : un même compte externe n'est relié qu'une fois par agence et par produit.
    CONSTRAINT uk_integration_connection_account UNIQUE (org_id, provider, account_id, product)
);

CREATE INDEX idx_integration_connection_user ON integration_connection (org_id, user_id);
CREATE INDEX idx_integration_connection_status ON integration_connection (status, status_since);

-- Connexion en cours : empreinte du paramètre « state » envoyé à l'éditeur, 10 minutes (EX-INT-004).
CREATE TABLE integration_oauth_state (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    provider VARCHAR(20) NOT NULL,
    product VARCHAR(20) NOT NULL,
    scope_level VARCHAR(10) NOT NULL,
    state_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_integration_oauth_state UNIQUE (state_hash)
);

-- Applications autorisées ou interdites par l'administrateur de l'agence (EX-INT-012). Sans ligne,
-- l'application est autorisée.
CREATE TABLE integration_org_setting (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    provider VARCHAR(20) NOT NULL,
    product VARCHAR(20) NOT NULL,
    allowed BOOLEAN NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_integration_org_setting UNIQUE (org_id, provider, product)
);

-- Journal des connexions, erreurs, déconnexions et effacements (EX-INT-014), gardé 12 mois. Jamais
-- de jeton ni de contenu.
CREATE TABLE integration_event (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT,
    user_id VARCHAR(255),
    provider VARCHAR(20) NOT NULL,
    product VARCHAR(20) NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    detail VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_integration_event_org ON integration_event (org_id, created_at);

-- Tenu par l'équipe Atlas : application suspendue pour toutes les agences (EX-INT-016), ou ouverte
-- seulement aux testeurs tant que l'éditeur ne l'a pas vérifiée (EX-INT-015).
CREATE TABLE integration_app_status (
    id BIGSERIAL PRIMARY KEY,
    provider VARCHAR(20) NOT NULL,
    product VARCHAR(20) NOT NULL,
    suspended BOOLEAN NOT NULL DEFAULT FALSE,
    suspended_at TIMESTAMP,
    early_access BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    CONSTRAINT uk_integration_app_status UNIQUE (provider, product)
);

-- Testeurs d'une application en accès anticipé (R-INT-10), inscrits par l'équipe Atlas.
CREATE TABLE integration_tester (
    id BIGSERIAL PRIMARY KEY,
    provider VARCHAR(20) NOT NULL,
    product VARCHAR(20) NOT NULL,
    email VARCHAR(320) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    CONSTRAINT uk_integration_tester UNIQUE (provider, product, email)
);
