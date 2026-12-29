-- SF-15, R-INT-02 : une connexion d'agence reste valide quand l'administrateur qui l'a reliée quitte
-- l'agence, mais ses administrateurs sont prévenus, une seule fois, et invités à la relier avec un
-- autre compte. created_by ne suffit pas : le retour de l'éditeur arrive sans session (« system »).

-- Membre qui a relié le compte, mis à jour à chaque nouvelle liaison.
ALTER TABLE integration_connection ADD COLUMN linked_by VARCHAR(255);

-- Avis « relié par un membre parti » déjà envoyé (vide après une nouvelle liaison).
ALTER TABLE integration_connection ADD COLUMN owner_left_notified_at TIMESTAMP WITH TIME ZONE;

-- Connexions d'avant : l'auteur de la ligne, quand il est connu (logiciel comptable, relié depuis
-- l'écran par l'administrateur).
UPDATE integration_connection
SET linked_by = created_by
WHERE created_by IS NOT NULL AND created_by <> 'system';
