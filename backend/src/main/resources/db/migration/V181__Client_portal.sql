-- Portail client : accès par lien personnel, documents partagés, demandes reliées aux tâches.

-- Lien d'accès : la colonne token garde le condensé SHA-256 du jeton (recherche) ; le jeton
-- lui-même n'est gardé que chiffré (Jasypt), pour renvoyer le lien au client quand l'agent lui
-- répond. Un lien se révoque, et on sait quand il a servi et par quel canal il est parti.
ALTER TABLE client_auth_token ADD COLUMN revoked_at TIMESTAMP;
ALTER TABLE client_auth_token ADD COLUMN last_used_at TIMESTAMP;
ALTER TABLE client_auth_token ADD COLUMN channel VARCHAR(20);
ALTER TABLE client_auth_token ADD COLUMN created_by VARCHAR(255);
ALTER TABLE client_auth_token ADD COLUMN token_encrypted VARCHAR(1000);
CREATE INDEX idx_client_auth_token_org_dossier ON client_auth_token (org_id, dossier_id);

-- L'agent choisit les documents que le client voit.
ALTER TABLE document ADD COLUMN shared_with_client BOOLEAN DEFAULT FALSE NOT NULL;

-- Une demande de rendez-vous du client crée une tâche pour l'agent.
ALTER TABLE client_appointment_request ADD COLUMN task_id BIGINT;

-- Les anciens liens (jetons JWT en clair) ne correspondent à aucun condensé : on les clôt.
UPDATE client_auth_token SET revoked_at = CURRENT_TIMESTAMP WHERE revoked_at IS NULL;
