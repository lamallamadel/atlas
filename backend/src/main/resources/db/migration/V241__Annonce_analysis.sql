-- Analyse IA, fraude et doublons hors de la fiche de l'annonce (défaut n° 10) : une analyse
-- n'écrit plus la ligne que l'agent modifie.
CREATE TABLE annonce_analysis (
    annonce_id BIGINT NOT NULL,
    ai_score INTEGER,
    ai_score_details TEXT,
    fraud_score INTEGER,
    fraud_statut VARCHAR(20),
    fraud_alertes ${json_type},
    duplicate_of_id BIGINT,
    duplicate_similarity DOUBLE PRECISION,
    duplicate_statut VARCHAR(20),
    ai_vision_result ${json_type},
    ai_vision_updated_at TIMESTAMP,
    to_check BOOLEAN DEFAULT FALSE,
    CONSTRAINT pk_annonce_analysis PRIMARY KEY (annonce_id),
    CONSTRAINT fk_annonce_analysis_annonce FOREIGN KEY (annonce_id) REFERENCES annonce (id) ON DELETE CASCADE
);

INSERT INTO annonce_analysis (annonce_id, ai_score, ai_score_details, fraud_score, fraud_statut, fraud_alertes,
    duplicate_of_id, duplicate_similarity, duplicate_statut, ai_vision_result, ai_vision_updated_at, to_check)
SELECT id, ai_score, ai_score_details, fraud_score, fraud_statut, fraud_alertes,
    duplicate_of_id, duplicate_similarity, duplicate_statut, ai_vision_result, ai_vision_updated_at, to_check
FROM annonce;

CREATE INDEX idx_annonce_analysis_duplicate_of ON annonce_analysis (duplicate_of_id);

DROP INDEX idx_annonce_org_to_check;
ALTER TABLE annonce DROP COLUMN ai_score;
ALTER TABLE annonce DROP COLUMN ai_score_details;
ALTER TABLE annonce DROP COLUMN fraud_score;
ALTER TABLE annonce DROP COLUMN fraud_statut;
ALTER TABLE annonce DROP COLUMN fraud_alertes;
ALTER TABLE annonce DROP COLUMN duplicate_of_id;
ALTER TABLE annonce DROP COLUMN duplicate_similarity;
ALTER TABLE annonce DROP COLUMN duplicate_statut;
ALTER TABLE annonce DROP COLUMN ai_vision_result;
ALTER TABLE annonce DROP COLUMN ai_vision_updated_at;
ALTER TABLE annonce DROP COLUMN to_check;
