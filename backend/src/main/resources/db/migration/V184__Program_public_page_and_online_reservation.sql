-- Programmes neufs : page publique (visite virtuelle, compteur de vues) et réservation en ligne
-- par l'acheteur (canal de la réservation).
ALTER TABLE real_estate_program ADD COLUMN virtual_tour_url VARCHAR(1000);
ALTER TABLE real_estate_program ADD COLUMN view_count BIGINT DEFAULT 0 NOT NULL;
ALTER TABLE lot_reservation ADD COLUMN channel VARCHAR(20) DEFAULT 'AGENT' NOT NULL;
