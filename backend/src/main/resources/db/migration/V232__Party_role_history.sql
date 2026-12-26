-- ADR 0015, retrait des anciennes colonnes, étape 3 : le contact garde les informations d'une
-- personne, partie_prenante garde l'historique de son rôle dans un dossier.
-- contact_id vide : la personne du dossier elle-même, tant que son lead n'est pas qualifié.

ALTER TABLE lead ADD COLUMN first_name VARCHAR(255);
ALTER TABLE lead ADD COLUMN last_name VARCHAR(255);
ALTER TABLE lead ADD COLUMN address VARCHAR(500);

ALTER TABLE partie_prenante ADD COLUMN contact_id BIGINT;
ALTER TABLE partie_prenante ADD COLUMN started_at TIMESTAMP;
ALTER TABLE partie_prenante ADD COLUMN ended_at TIMESTAMP;
ALTER TABLE partie_prenante ADD COLUMN of_lead BOOLEAN DEFAULT FALSE NOT NULL;
UPDATE partie_prenante SET started_at = created_at;
UPDATE partie_prenante SET name = TRIM(CONCAT(COALESCE(first_name, ''), ' ', COALESCE(last_name, '')))
WHERE name IS NULL AND COALESCE(first_name, last_name) IS NOT NULL;

-- 1. La personne principale : au moins un point commun avec sa fiche, et aucune contradiction.
UPDATE partie_prenante SET contact_id = (
    SELECT c.id FROM dossier d LEFT JOIN lead l ON l.id = d.lead_id AND l.converted_at IS NOT NULL
    JOIN contact c ON c.id = COALESCE(d.contact_id, l.contact_id)
    WHERE d.id = partie_prenante.dossier_id AND c.org_id = partie_prenante.org_id AND c.confidential = FALSE
      AND (LOWER(c.display_name) = LOWER(partie_prenante.name) OR c.phone = partie_prenante.phone OR LOWER(c.email) = LOWER(partie_prenante.email))
      AND COALESCE(LOWER(c.display_name), LOWER(partie_prenante.name), '') = COALESCE(LOWER(partie_prenante.name), LOWER(c.display_name), '')
      AND COALESCE(c.phone, partie_prenante.phone, '') = COALESCE(partie_prenante.phone, c.phone, '')
      AND COALESCE(LOWER(c.email), LOWER(partie_prenante.email), '') = COALESCE(LOWER(partie_prenante.email), LOWER(c.email), ''));

UPDATE partie_prenante SET of_lead = TRUE
WHERE contact_id IS NULL AND id IN (
    SELECT p.id FROM partie_prenante p JOIN dossier d ON d.id = p.dossier_id
    JOIN lead l ON l.id = d.lead_id AND l.converted_at IS NULL
    WHERE (LOWER(l.name) = LOWER(p.name) OR l.phone = p.phone OR LOWER(l.email) = LOWER(p.email))
      AND COALESCE(LOWER(l.name), LOWER(p.name), '') = COALESCE(LOWER(p.name), LOWER(l.name), '')
      AND COALESCE(l.phone, p.phone, '') = COALESCE(p.phone, l.phone, '')
      AND COALESCE(LOWER(l.email), LOWER(p.email), '') = COALESCE(LOWER(p.email), LOWER(l.email), ''));

-- Ce que la fiche ne disait pas encore.
UPDATE contact SET
    first_name = COALESCE(first_name, (SELECT MAX(SUBSTRING(p.first_name, 1, 120)) FROM partie_prenante p WHERE p.contact_id = contact.id)),
    last_name = COALESCE(last_name, (SELECT MAX(SUBSTRING(p.last_name, 1, 120)) FROM partie_prenante p WHERE p.contact_id = contact.id)),
    display_name = COALESCE(display_name, (SELECT MAX(p.name) FROM partie_prenante p WHERE p.contact_id = contact.id)),
    phone = COALESCE(phone, (SELECT MAX(p.phone) FROM partie_prenante p WHERE p.contact_id = contact.id)),
    email = COALESCE(email, (SELECT MAX(p.email) FROM partie_prenante p WHERE p.contact_id = contact.id)),
    address = COALESCE(address, (SELECT MAX(p.address) FROM partie_prenante p WHERE p.contact_id = contact.id))
WHERE id IN (SELECT p.contact_id FROM partie_prenante p WHERE p.contact_id IS NOT NULL);

UPDATE lead SET
    first_name = (SELECT MAX(p.first_name) FROM partie_prenante p JOIN dossier d ON d.id = p.dossier_id WHERE p.of_lead = TRUE AND d.lead_id = lead.id),
    last_name = (SELECT MAX(p.last_name) FROM partie_prenante p JOIN dossier d ON d.id = p.dossier_id WHERE p.of_lead = TRUE AND d.lead_id = lead.id),
    address = (SELECT MAX(p.address) FROM partie_prenante p JOIN dossier d ON d.id = p.dossier_id WHERE p.of_lead = TRUE AND d.lead_id = lead.id),
    name = COALESCE(name, (SELECT MAX(p.name) FROM partie_prenante p JOIN dossier d ON d.id = p.dossier_id WHERE p.of_lead = TRUE AND d.lead_id = lead.id)),
    phone = COALESCE(phone, (SELECT MAX(p.phone) FROM partie_prenante p JOIN dossier d ON d.id = p.dossier_id WHERE p.of_lead = TRUE AND d.lead_id = lead.id)),
    email = COALESCE(email, (SELECT MAX(p.email) FROM partie_prenante p JOIN dossier d ON d.id = p.dossier_id WHERE p.of_lead = TRUE AND d.lead_id = lead.id))
WHERE id IN (SELECT d.lead_id FROM partie_prenante p JOIN dossier d ON d.id = p.dossier_id WHERE p.of_lead = TRUE);

-- 2. Les autres personnes d'une affaire : la conversion leur a déjà créé un contact.
UPDATE partie_prenante SET contact_id = (
    SELECT MIN(c.id) FROM dossier d JOIN contact_opportunity co ON co.opportunity_id = d.opportunity_id
    JOIN contact c ON c.id = co.contact_id
    WHERE d.id = partie_prenante.dossier_id AND co.org_id = partie_prenante.org_id AND co.role = partie_prenante.role
      AND COALESCE(c.display_name, '') = COALESCE(partie_prenante.name, '')
      AND COALESCE(c.phone, '') = COALESCE(partie_prenante.phone, '')
      AND COALESCE(c.email, '') = COALESCE(partie_prenante.email, ''))
WHERE contact_id IS NULL AND of_lead = FALSE;

-- 3. Toutes les autres reçoivent leur contact, jamais fusionné avec un contact ressemblant.
ALTER TABLE contact ADD COLUMN source_party_id BIGINT;
INSERT INTO contact (org_id, first_name, last_name, display_name, phone, email, address, confidential, created_at, updated_at, created_by, updated_by, source_party_id)
SELECT org_id, SUBSTRING(first_name, 1, 120), SUBSTRING(last_name, 1, 120), name, phone, email, address, FALSE, created_at, updated_at, created_by, updated_by, id
FROM partie_prenante WHERE contact_id IS NULL AND of_lead = FALSE;
UPDATE partie_prenante SET contact_id = (SELECT c.id FROM contact c WHERE c.source_party_id = partie_prenante.id)
WHERE contact_id IS NULL AND of_lead = FALSE;
INSERT INTO contact_opportunity (org_id, contact_id, opportunity_id, role, created_at, updated_at, created_by, updated_by)
SELECT p.org_id, c.id, d.opportunity_id, p.role, p.created_at, p.updated_at, p.created_by, p.updated_by
FROM contact c JOIN partie_prenante p ON p.id = c.source_party_id JOIN dossier d ON d.id = p.dossier_id
WHERE d.opportunity_id IS NOT NULL;
ALTER TABLE contact DROP COLUMN source_party_id;

DROP INDEX IF EXISTS idx_partie_prenante_phone;
DROP INDEX IF EXISTS idx_partie_prenante_email;
ALTER TABLE partie_prenante DROP COLUMN of_lead;
ALTER TABLE partie_prenante DROP COLUMN name;
ALTER TABLE partie_prenante DROP COLUMN first_name;
ALTER TABLE partie_prenante DROP COLUMN last_name;
ALTER TABLE partie_prenante DROP COLUMN email;
ALTER TABLE partie_prenante DROP COLUMN phone;
ALTER TABLE partie_prenante DROP COLUMN address;
ALTER TABLE partie_prenante ALTER COLUMN started_at SET NOT NULL;
ALTER TABLE partie_prenante ADD CONSTRAINT fk_partie_prenante_contact FOREIGN KEY (org_id, contact_id) REFERENCES contact (org_id, id);
CREATE INDEX idx_partie_prenante_contact ON partie_prenante (org_id, contact_id);
