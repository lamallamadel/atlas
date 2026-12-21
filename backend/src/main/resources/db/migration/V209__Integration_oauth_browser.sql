-- Une connexion en cours est liée au navigateur qui l'a demandée (SF-15, EX-INT-004) : empreinte
-- (SHA-256) du secret posé dans un cookie au départ, vérifiée au retour de l'éditeur. Les états
-- déjà en cours (10 minutes au plus) n'en ont pas et sont refusés au retour.
ALTER TABLE integration_oauth_state ADD COLUMN browser_hash VARCHAR(64);
