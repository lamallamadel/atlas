-- ADR 0015, lot 3 : le consentement suit la personne (contact) et garde le lead où il a été donné ;
-- la demande de facture connaît son compte. dossier_id reste obligatoire pendant la bascule.
-- Les lignes existantes sont complétées au démarrage par DealBackfill, avec leur dossier.

ALTER TABLE consentement ADD COLUMN contact_id BIGINT;
ALTER TABLE consentement ADD COLUMN lead_id BIGINT;
ALTER TABLE consentement ADD CONSTRAINT fk_consentement_contact FOREIGN KEY (org_id, contact_id) REFERENCES contact (org_id, id);
ALTER TABLE consentement ADD CONSTRAINT fk_consentement_lead FOREIGN KEY (org_id, lead_id) REFERENCES lead (org_id, id);
CREATE INDEX idx_consentement_contact ON consentement (contact_id, channel, consent_type);
CREATE INDEX idx_consentement_lead ON consentement (lead_id);

ALTER TABLE fee_invoice_request ADD COLUMN account_id BIGINT;
ALTER TABLE fee_invoice_request ADD CONSTRAINT fk_fee_invoice_request_account FOREIGN KEY (org_id, account_id) REFERENCES account (org_id, id);
CREATE INDEX idx_fee_invoice_request_account ON fee_invoice_request (account_id);
