-- Estimation de l'agence sur un mandat de vente (SF-03 EX-CRM-070 à 075).
--
-- Une fourchette basse et haute, revue par l'agence au fil du mandat. Une table à part, jamais une
-- colonne de « dossier » ni du bien : l'espace du propriétaire, l'API publique et les exports n'en
-- savent rien tant que personne ne le décide (R-CRM-21). Une ligne au plus par dossier ; elle
-- disparaît avec lui. Les conditions de location, elles, restent celles de l'annonce
-- (annonce.rules_json) : rien n'est ajouté ici pour un mandat de location.
CREATE TABLE dossier_mandate_estimate (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    estimate_low NUMERIC(15, 2) NOT NULL,
    estimate_high NUMERIC(15, 2) NOT NULL,
    updated_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_dossier_mandate_estimate_dossier UNIQUE (dossier_id),
    CONSTRAINT fk_dossier_mandate_estimate_dossier FOREIGN KEY (org_id, dossier_id)
        REFERENCES dossier (org_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_dossier_mandate_estimate_range CHECK
        (estimate_low > 0 AND estimate_low <= estimate_high)
);
CREATE INDEX idx_dossier_mandate_estimate_org ON dossier_mandate_estimate (org_id);
