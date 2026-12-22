-- SF-28 (applications tierces et OAuth), phase 1 : applications privées d'agence.
-- Les jetons sont délivrés par Keycloak (D-OAU-01) : une application = un client Keycloak.
-- Atlas garde la fiche de l'application (agence, portées, adresses de retour) et les
-- autorisations ; aucun secret n'est stocké ici.
CREATE TABLE oauth_app (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    client_id VARCHAR(100) NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    redirect_uris VARCHAR(4000) NOT NULL,
    scopes VARCHAR(255) NOT NULL,
    status VARCHAR(20) NOT NULL,
    secret_rotated_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_oauth_app_client_id UNIQUE (client_id)
);

CREATE INDEX idx_oauth_app_org_status ON oauth_app (org_id, status);

-- Autorisation donnée à une application : par un membre (subject) ou pour l'agence (subject
-- nul, mode serveur à serveur). Retirée, elle n'est jamais réactivée : un nouvel accord crée
-- une nouvelle ligne.
CREATE TABLE oauth_grant (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    app_id BIGINT NOT NULL REFERENCES oauth_app (id),
    subject VARCHAR(255),
    scopes VARCHAR(255) NOT NULL,
    granted_at TIMESTAMP NOT NULL,
    last_used_at TIMESTAMP,
    revoked_at TIMESTAMP,
    revoked_by VARCHAR(255),
    revoke_reason VARCHAR(40),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_oauth_grant_app_subject ON oauth_grant (app_id, subject);
CREATE INDEX idx_oauth_grant_org ON oauth_grant (org_id, revoked_at);

-- L'usage de l'API retient l'application (EX-OAU-020) ; les abonnements créés par une
-- application disparaissent avec son autorisation (EX-OAU-019).
ALTER TABLE api_usage ADD COLUMN oauth_app_id BIGINT;
ALTER TABLE webhook_subscription ADD COLUMN oauth_grant_id BIGINT;

-- Appels par jeton (lot 4.2) : ni l'usage ni l'idempotence n'ont alors de clé d'API.
ALTER TABLE api_usage ALTER COLUMN api_key_id DROP NOT NULL;
ALTER TABLE api_idempotency ALTER COLUMN api_key_id DROP NOT NULL;
CREATE INDEX idx_api_usage_app_date ON api_usage (oauth_app_id, usage_date);
