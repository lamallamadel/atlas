-- Position d'une annonce sur la carte (lot 3). Facultative : sans point, aucune carte n'est montrée.
-- location_precision : EXACT (point précis publié) ou APPROXIMATE (portail : zone d'environ 300 m).
ALTER TABLE annonce ADD COLUMN latitude DOUBLE PRECISION;
ALTER TABLE annonce ADD COLUMN longitude DOUBLE PRECISION;
ALTER TABLE annonce ADD COLUMN location_precision VARCHAR(12);
ALTER TABLE annonce ADD COLUMN district VARCHAR(255);
