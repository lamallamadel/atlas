-- SF-28, applications privées (D-OAU-07) : ce qu'il restait avant les applications publiques.

-- EX-OAU-009, D-OAU-04 : les membres n'autorisent que les applications que l'administrateur a
-- permises. Sans ligne, l'agence est en « seulement les applications permises ».
CREATE TABLE oauth_org_policy (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    member_policy VARCHAR(20) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_oauth_org_policy_org UNIQUE (org_id)
);

-- Applications permises aux membres d'une agence (privées aujourd'hui, publiques plus tard).
CREATE TABLE oauth_org_allowed_app (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    app_id BIGINT NOT NULL REFERENCES oauth_app (id),
    allowed_by VARCHAR(255),
    allowed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_oauth_org_allowed_app UNIQUE (org_id, app_id)
);

-- Les applications créées avant ce réglage restent ouvertes aux membres, comme jusqu'ici.
INSERT INTO oauth_org_allowed_app (org_id, app_id, allowed_by, allowed_at, created_at, updated_at)
SELECT org_id, id, 'V257', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM oauth_app
WHERE kind = 'SERVER' AND status = 'ACTIVE';

-- EX-OAU-003 : après un nouveau secret, l'ancien vaut encore 24 h chez Keycloak. Atlas ne garde
-- que la date de fin, jamais le secret.
ALTER TABLE oauth_app ADD COLUMN previous_secret_until TIMESTAMP WITH TIME ZONE;

-- EX-OAU-020 : un appel par jeton de membre est compté pour ce membre (vide : jeton d'agence).
ALTER TABLE api_usage ADD COLUMN subject VARCHAR(255);
CREATE INDEX idx_api_usage_app_subject_date ON api_usage (oauth_app_id, subject, usage_date);
