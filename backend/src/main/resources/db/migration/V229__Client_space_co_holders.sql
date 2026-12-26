-- ADR 0015, phase 2 : un cotitulaire reçoit son propre lien, en lecture, limité à ce dossier.

ALTER TABLE client_auth_token ADD COLUMN co_holder BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE client_auth_token ADD CONSTRAINT ck_client_auth_token_co_holder CHECK (co_holder = FALSE OR contact_id IS NOT NULL);
