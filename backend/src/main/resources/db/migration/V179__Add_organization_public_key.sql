-- Lot 4 : page publique de l'agence sur le portail. La clé publique, tirée au hasard et stable,
-- forme la fin de l'adresse (/agences/<nom>-<clé>) : renommer l'agence ne casse aucun lien, et
-- l'identifiant interne de l'organisation n'est jamais exposé.
ALTER TABLE organization ADD COLUMN public_key VARCHAR(16);
CREATE UNIQUE INDEX ux_organization_public_key ON organization (public_key);
