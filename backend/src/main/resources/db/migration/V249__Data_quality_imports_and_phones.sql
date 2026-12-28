-- SF-31 Qualité des données, lot 1.

-- EX-QDD-001 à 005 : chaque import (leads, annonces et propriétaires, contacts) laisse une trace,
-- avec la feuille lue et quatre compteurs séparés. success_count reste la somme des fiches créées et
-- complétées, skipped_count les fiches ignorées et error_count les lignes refusées, comme avant.
ALTER TABLE import_job ADD COLUMN kind VARCHAR(20) DEFAULT 'LEADS' NOT NULL;
ALTER TABLE import_job ADD COLUMN sheet_name VARCHAR(255);
ALTER TABLE import_job ADD COLUMN created_count INTEGER DEFAULT 0 NOT NULL;
ALTER TABLE import_job ADD COLUMN completed_count INTEGER DEFAULT 0 NOT NULL;
ALTER TABLE import_job ADD CONSTRAINT ck_import_job_kind CHECK (kind IN ('LEADS', 'LISTINGS', 'CONTACTS'));

-- EX-QDD-032 : l'origine d'une personne importée (fichier, date, auteur) se lit sur sa fiche.
ALTER TABLE contact ADD COLUMN import_job_id BIGINT;
ALTER TABLE contact ADD CONSTRAINT fk_contact_import_job FOREIGN KEY (import_job_id) REFERENCES import_job (id) ON DELETE SET NULL;
ALTER TABLE lead ADD COLUMN import_job_id BIGINT;
ALTER TABLE lead ADD CONSTRAINT fk_lead_import_job FOREIGN KEY (import_job_id) REFERENCES import_job (id) ON DELETE SET NULL;
CREATE INDEX idx_contact_import_job ON contact (import_job_id);
CREATE INDEX idx_lead_import_job ON lead (import_job_id);

-- EX-QDD-014 : valeur d'origine de chaque numéro réécrit au format international par la migration
-- PostgreSQL V250, pour que rien ne change sans trace.
CREATE TABLE normalized_phone (
    id BIGSERIAL PRIMARY KEY,
    table_name VARCHAR(64) NOT NULL,
    row_id BIGINT NOT NULL,
    old_value VARCHAR(50) NOT NULL,
    new_value VARCHAR(50) NOT NULL,
    migration VARCHAR(16) NOT NULL,
    normalized_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);
