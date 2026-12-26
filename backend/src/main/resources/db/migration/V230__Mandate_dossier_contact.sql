-- ADR 0015, retrait des anciennes colonnes, étape 1 : un mandat n'a pas de lead, et son affaire ne
-- naît qu'à la signature. Son propriétaire est un contact dès l'ouverture du dossier.
-- Vide : dossier issu d'un lead, ou propriétaire anonyme.

ALTER TABLE dossier ADD COLUMN contact_id BIGINT;
ALTER TABLE dossier ADD CONSTRAINT fk_dossier_contact FOREIGN KEY (org_id, contact_id) REFERENCES contact (org_id, id);
CREATE INDEX idx_dossier_contact ON dossier (org_id, contact_id);

-- Mandats déjà signés : la personne principale de leur affaire. Les autres sont rattrapés au
-- démarrage (DealBackfill).
UPDATE dossier SET contact_id = (
    SELECT co.contact_id FROM contact_opportunity co WHERE co.id = (
        SELECT MIN(first_link.id) FROM contact_opportunity first_link
        WHERE first_link.opportunity_id = dossier.opportunity_id))
WHERE lead_id IS NULL AND opportunity_id IS NOT NULL;
