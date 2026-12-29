-- R-PROP-14 : un propriétaire supprime son compte. La ligne reste, sans nom ni téléphone, quand un
-- mandat terminé en dépend ; closed_at ferme l'espace aux jetons encore valables.
ALTER TABLE organization ADD COLUMN closed_at TIMESTAMP WITH TIME ZONE;
