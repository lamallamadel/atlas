-- ADR 0015, lot 4 : le lien de l'espace client appartient à une personne et ouvre ses dossiers.
-- Vide : le lien n'ouvre que le dossier où il a été créé.

ALTER TABLE client_auth_token ADD COLUMN contact_id BIGINT;
ALTER TABLE client_auth_token ADD CONSTRAINT fk_client_auth_token_contact FOREIGN KEY (org_id, contact_id) REFERENCES contact (org_id, id);
CREATE INDEX idx_client_auth_token_contact ON client_auth_token (org_id, contact_id);
