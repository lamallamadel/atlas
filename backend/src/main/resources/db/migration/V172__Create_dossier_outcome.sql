-- Issue des dossiers clos (gagné ou perdu) : la donnée d'apprentissage d'Atlas. Une ligne par
-- dossier, écrite à la clôture et rattrapée chaque nuit. Les variables sont figées à un horizon fixe
-- après l'arrivée du dossier (« état à 3 jours ») pour que le modèle n'apprenne pas de ce qui se
-- passe après coup ; un dossier clos avant cet horizon est compté mais n'entraîne pas le modèle.
CREATE TABLE dossier_outcome (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    outcome VARCHAR(8) NOT NULL,
    reason_code VARCHAR(100),
    case_type VARCHAR(64),
    dossier_created_at TIMESTAMP NOT NULL,
    closed_at TIMESTAMP NOT NULL,
    days_to_close INTEGER NOT NULL,
    learnable BOOLEAN NOT NULL,
    feature_version VARCHAR(32) NOT NULL,
    features ${json_type},
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_dossier_outcome_dossier UNIQUE (dossier_id)
);

CREATE INDEX idx_dossier_outcome_org ON dossier_outcome (org_id, outcome);
CREATE INDEX idx_dossier_outcome_learnable ON dossier_outcome (learnable, feature_version);
