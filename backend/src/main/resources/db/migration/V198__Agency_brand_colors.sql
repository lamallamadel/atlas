-- Marque blanche (SF-13, EX-MB-004) : couleurs choisies par l'agence dans Paramètres → Informations.
-- Nulles : les couleurs d'Atlas.
ALTER TABLE organization ADD COLUMN brand_color VARCHAR(7);
ALTER TABLE organization ADD COLUMN accent_color VARCHAR(7);
