-- Suggestions d'action (phase 2) : une ligne par règle déclenchée sur un dossier ouvert, avec les
-- chiffres de l'agence qui la justifient. Calculées d'abord sans être montrées (mode observation),
-- puis mesurées : que deviennent les dossiers dont la situation a été corrigée, et les autres ?
CREATE TABLE next_action_signal (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    rule_code VARCHAR(32) NOT NULL,
    stage_code VARCHAR(64),
    evidence ${json_type},
    detected_at TIMESTAMP NOT NULL,
    resolved_at TIMESTAMP,
    resolution VARCHAR(16),
    shown_at TIMESTAMP,
    feedback VARCHAR(16),
    feedback_by VARCHAR(255),
    feedback_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_next_action_signal_dossier ON next_action_signal (dossier_id, rule_code);
CREATE INDEX idx_next_action_signal_org ON next_action_signal (org_id, detected_at);
