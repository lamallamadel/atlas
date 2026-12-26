-- ADR 0015, retrait des anciennes colonnes, étape 2 : le nom, le téléphone et l'e-mail d'un dossier
-- se lisent sur la fiche de la personne (lead, ou contact du propriétaire pour un mandat).
-- Rien n'est perdu : ce que seul le dossier portait passe d'abord sur la fiche.

ALTER TABLE lead ADD COLUMN details ${json_type};

-- Dossiers sans lead (d'avant l'ADR 0015, pas encore rattrapés au démarrage).
ALTER TABLE lead ADD COLUMN source_dossier_id BIGINT;
INSERT INTO lead (org_id, name, source, created_at, updated_at, created_by, updated_by, source_dossier_id)
SELECT org_id, lead_name, lead_source, created_at, updated_at, created_by, updated_by, id
FROM dossier
WHERE lead_id IS NULL AND (case_type IS NULL OR case_type NOT IN ('CRM_MANDATE_SALE', 'CRM_MANDATE_RENT'));
UPDATE dossier SET lead_id = (SELECT l.id FROM lead l WHERE l.source_dossier_id = dossier.id)
WHERE lead_id IS NULL AND id IN (SELECT l.source_dossier_id FROM lead l WHERE l.source_dossier_id IS NOT NULL);
ALTER TABLE lead DROP COLUMN source_dossier_id;

UPDATE lead SET
    name = (SELECT MAX(d.lead_name) FROM dossier d WHERE d.lead_id = lead.id),
    phone = (SELECT MAX(d.lead_phone) FROM dossier d WHERE d.lead_id = lead.id),
    email = (SELECT MAX(d.lead_email) FROM dossier d WHERE d.lead_id = lead.id),
    details = (SELECT d.lead_details FROM dossier d WHERE d.id = (SELECT MIN(f.id) FROM dossier f WHERE f.lead_id = lead.id))
WHERE id IN (SELECT d.lead_id FROM dossier d WHERE d.lead_id IS NOT NULL);

-- Mandats dont le propriétaire est nommé mais n'a pas encore de fiche.
ALTER TABLE contact ADD COLUMN source_dossier_id BIGINT;
INSERT INTO contact (org_id, display_name, phone, email, confidential, created_at, updated_at, created_by, updated_by, source_dossier_id)
SELECT org_id, lead_name, lead_phone, lead_email, FALSE, created_at, updated_at, created_by, updated_by, id
FROM dossier
WHERE contact_id IS NULL AND opportunity_id IS NULL
  AND case_type IN ('CRM_MANDATE_SALE', 'CRM_MANDATE_RENT')
  AND COALESCE(lead_name, lead_phone, lead_email) IS NOT NULL
  AND COALESCE(lead_name, '') <> 'Bien confié à l''agence';
UPDATE dossier SET contact_id = (SELECT c.id FROM contact c WHERE c.source_dossier_id = dossier.id)
WHERE contact_id IS NULL AND id IN (SELECT c.source_dossier_id FROM contact c WHERE c.source_dossier_id IS NOT NULL);
ALTER TABLE contact DROP COLUMN source_dossier_id;

DROP INDEX IF EXISTS idx_dossier_lead_name_fts;
DROP INDEX IF EXISTS idx_dossier_org_id_lead_phone;
DROP INDEX IF EXISTS idx_dossier_lead_phone;
DROP INDEX IF EXISTS idx_dossier_lead_email;
ALTER TABLE dossier DROP COLUMN lead_name;
ALTER TABLE dossier DROP COLUMN lead_phone;
ALTER TABLE dossier DROP COLUMN lead_email;
ALTER TABLE dossier DROP COLUMN lead_details;
