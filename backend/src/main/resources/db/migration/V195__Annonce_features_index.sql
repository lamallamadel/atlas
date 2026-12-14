-- Équipements d'une annonce sous forme de texte « ,piscine,jardin, » : permet au portail de filtrer
-- en base (LIKE) sans requête JSON, donc de la même façon sur H2 et PostgreSQL. Tenu à jour par
-- Annonce.setFeatures ; la colonne features_json reste la source.
ALTER TABLE annonce ADD COLUMN features_index VARCHAR(400);
