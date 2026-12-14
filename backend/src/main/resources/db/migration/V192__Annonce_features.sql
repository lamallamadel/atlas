-- Caractéristiques déclarées d'un bien (lot 1 du module annonces). Toutes facultatives : une
-- colonne vide veut dire « non renseigné », jamais une valeur par défaut.
ALTER TABLE annonce ADD COLUMN rooms INTEGER;
ALTER TABLE annonce ADD COLUMN bedrooms INTEGER;
ALTER TABLE annonce ADD COLUMN bathrooms INTEGER;
ALTER TABLE annonce ADD COLUMN floor INTEGER;
ALTER TABLE annonce ADD COLUMN total_floors INTEGER;
ALTER TABLE annonce ADD COLUMN year_built INTEGER;
ALTER TABLE annonce ADD COLUMN furnished BOOLEAN;
ALTER TABLE annonce ADD COLUMN property_condition VARCHAR(20);
ALTER TABLE annonce ADD COLUMN land_surface DOUBLE PRECISION;
ALTER TABLE annonce ADD COLUMN features_json ${json_type};
