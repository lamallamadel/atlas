-- SF-03, décisions d'Adel du 2026-12-27.

-- D1 : un lien rempli vers un mandat ou un bien doit pointer vers une ligne qui existe. Les liens
-- restent facultatifs. Un lien d'annonce vers un mandat absent est vidé avant la clé, et sa valeur
-- gardée dans cleared_link, pour que rien ne se perde sans trace.
CREATE TABLE cleared_link (
    id BIGSERIAL PRIMARY KEY,
    table_name VARCHAR(64) NOT NULL,
    row_id BIGINT NOT NULL,
    column_name VARCHAR(64) NOT NULL,
    old_value BIGINT NOT NULL,
    migration VARCHAR(16) NOT NULL,
    cleared_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

INSERT INTO cleared_link (table_name, row_id, column_name, old_value, migration)
SELECT 'annonce', a.id, 'mandate_id', a.mandate_id, 'V246'
FROM annonce a
WHERE a.mandate_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM mandate m WHERE m.id = a.mandate_id);

UPDATE annonce SET mandate_id = NULL
WHERE mandate_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM mandate m WHERE m.id = annonce.mandate_id);

ALTER TABLE annonce ADD CONSTRAINT fk_annonce_mandate FOREIGN KEY (mandate_id) REFERENCES mandate (id);

-- mandate.property_id est obligatoire depuis V167 : rien à vider. Aucun code n'efface un bien ;
-- si un mandat citait un bien absent, cette clé arrêterait la migration au lieu de le cacher.
ALTER TABLE mandate ADD CONSTRAINT fk_mandate_property FOREIGN KEY (property_id) REFERENCES property (id);

-- D2 : un lead peut exister sans contact ; un consentement se rattache au contact ou au lead.
-- Le dossier reste admis : le mandat d'un propriétaire anonyme n'a ni contact ni lead.
ALTER TABLE consentement DROP CONSTRAINT ck_consentement_owner;
ALTER TABLE consentement ADD CONSTRAINT ck_consentement_owner
    CHECK (contact_id IS NOT NULL OR lead_id IS NOT NULL OR dossier_id IS NOT NULL);

-- D3 : chaque message est relié aussi au client principal de son dossier (même règle que
-- DealConversionService.personOf), sans perdre son lien au dossier.
ALTER TABLE message ADD COLUMN contact_id BIGINT;

-- Dossier avec une affaire : la personne principale de l'affaire (premier lien).
UPDATE message SET contact_id = (
    SELECT co.contact_id FROM contact_opportunity co
    WHERE co.id = (
        SELECT MIN(c2.id) FROM contact_opportunity c2
        JOIN dossier d ON d.opportunity_id = c2.opportunity_id
        WHERE d.id = message.dossier_id))
WHERE contact_id IS NULL;

-- Sans affaire : la personne connue du lead.
UPDATE message SET contact_id = (
    SELECT l.contact_id FROM dossier d JOIN lead l ON l.id = d.lead_id
    WHERE d.id = message.dossier_id AND d.opportunity_id IS NULL)
WHERE contact_id IS NULL;

-- Sans affaire ni lead (mandat) : le propriétaire du dossier.
UPDATE message SET contact_id = (
    SELECT d.contact_id FROM dossier d
    WHERE d.id = message.dossier_id AND d.opportunity_id IS NULL AND d.lead_id IS NULL)
WHERE contact_id IS NULL;

ALTER TABLE message ADD CONSTRAINT fk_message_contact FOREIGN KEY (org_id, contact_id) REFERENCES contact (org_id, id);
CREATE INDEX idx_message_contact ON message (org_id, contact_id);
