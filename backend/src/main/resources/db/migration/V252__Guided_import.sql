-- SF-03 Import guidé (EX-CRM-039 à 046).

-- Deux nouveaux imports : sociétés et dossiers (dossier d'un type choisi).
ALTER TABLE import_job DROP CONSTRAINT ck_import_job_kind;
ALTER TABLE import_job ADD CONSTRAINT ck_import_job_kind CHECK (kind IN ('LEADS', 'LISTINGS', 'CONTACTS', 'COMPANIES', 'DOSSIERS'));

-- EX-CRM-045 : un import s'annule en un clic pendant 14 jours. On garde qui l'a annulé et quand.
ALTER TABLE import_job ADD COLUMN cancelled_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE import_job ADD COLUMN cancelled_by VARCHAR(255);

-- Chaque fiche créée par un import (contact, dossier, société), pour pouvoir l'annuler.
CREATE TABLE import_job_record (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    job_id BIGINT NOT NULL,
    entity_type VARCHAR(20) NOT NULL,
    entity_id BIGINT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT fk_import_job_record_job FOREIGN KEY (job_id) REFERENCES import_job (id) ON DELETE CASCADE,
    CONSTRAINT ck_import_job_record_type CHECK (entity_type IN ('CONTACT', 'DOSSIER', 'SOCIETE'))
);
CREATE INDEX idx_import_job_record_job ON import_job_record (job_id);
