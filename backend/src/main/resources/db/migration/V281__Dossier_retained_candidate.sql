-- Candidat retenu d'un mandat de location (SF-03 EX-CRM-087 à 089).
--
-- Relie le dossier du mandat de location au dossier du locataire que l'agence retient : l'étape
-- « Dossier complet » se lit alors sur les pièces de ce candidat. Un seul candidat retenu à la
-- fois par mandat ; un même candidat peut être retenu sur plusieurs biens. La ligne disparaît avec
-- l'un ou l'autre des deux dossiers. Aucune reprise : les mandats en cours n'ont pas de candidat
-- retenu tant que l'agence n'en désigne pas.
CREATE TABLE dossier_retained_candidate (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    candidate_dossier_id BIGINT NOT NULL,
    retained_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_dossier_retained_candidate_dossier UNIQUE (dossier_id),
    CONSTRAINT fk_dossier_retained_candidate_dossier FOREIGN KEY (org_id, dossier_id)
        REFERENCES dossier (org_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_dossier_retained_candidate_candidate FOREIGN KEY (org_id, candidate_dossier_id)
        REFERENCES dossier (org_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_dossier_retained_candidate_distinct CHECK (dossier_id <> candidate_dossier_id)
);
CREATE INDEX idx_dossier_retained_candidate_org ON dossier_retained_candidate (org_id);
CREATE INDEX idx_dossier_retained_candidate_candidate
    ON dossier_retained_candidate (candidate_dossier_id);
