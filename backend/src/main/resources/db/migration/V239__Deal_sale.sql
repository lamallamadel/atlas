-- Vente ou location conclue : le bien, le prix final et la date, portés par l'affaire.
ALTER TABLE annonce ADD CONSTRAINT uk_annonce_org UNIQUE (org_id, id);
ALTER TABLE opportunity ADD COLUMN annonce_id BIGINT;
ALTER TABLE opportunity ADD COLUMN final_price NUMERIC(15, 2);
ALTER TABLE opportunity ADD COLUMN closed_on DATE;
ALTER TABLE opportunity ADD CONSTRAINT fk_opportunity_annonce FOREIGN KEY (org_id, annonce_id) REFERENCES annonce (org_id, id);
ALTER TABLE opportunity ADD CONSTRAINT ck_opportunity_final_price CHECK (final_price IS NULL OR final_price > 0);
CREATE INDEX idx_opportunity_annonce ON opportunity (org_id, annonce_id);
