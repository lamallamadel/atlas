-- ADR 0015 (V1.5) : un consentement tient à la personne et des honoraires de gestion au compte ;
-- le dossier devient facultatif. Il reste toujours l'un des deux.

ALTER TABLE consentement ALTER COLUMN dossier_id DROP NOT NULL;
ALTER TABLE consentement ADD CONSTRAINT ck_consentement_owner CHECK (dossier_id IS NOT NULL OR contact_id IS NOT NULL);
ALTER TABLE consentement_event ALTER COLUMN dossier_id DROP NOT NULL;

ALTER TABLE fee_invoice_request ALTER COLUMN dossier_id DROP NOT NULL;
ALTER TABLE fee_invoice_request ADD CONSTRAINT ck_fee_request_owner CHECK (dossier_id IS NOT NULL OR account_id IS NOT NULL);
-- Mois facturé (AAAA-MM), pour des honoraires de gestion.
ALTER TABLE fee_invoice_request ADD COLUMN fee_period VARCHAR(7);
ALTER TABLE fee_invoice_line ALTER COLUMN dossier_id DROP NOT NULL;
ALTER TABLE fee_payment ALTER COLUMN dossier_id DROP NOT NULL;
