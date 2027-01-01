-- SF-33, lot 3, seconde demande (EX-AGT-101, EX-AGT-105) : contrôle de nuit.
-- Une alerte « flux non lu » porte sur le flux d'un portail, pas sur une annonce : annonce_id est
-- alors NULL et portal dit lequel. Toutes les autres natures gardent une annonce et pas de portail.
-- Une seule alerte ouverte par agence et par portail : deux NULL étant distincts dans une
-- contrainte d'unicité, la clé (org_id, portal, kind, open_slot) ne gêne ni les alertes d'annonce
-- (portal NULL) ni les alertes closes (open_slot NULL). Le contrôle dit « portal IS NOT NULL » en
-- toutes lettres : un IN sur NULL vaut « inconnu », et un CHECK laisse passer l'inconnu.
ALTER TABLE listing_alert ALTER COLUMN annonce_id DROP NOT NULL;
ALTER TABLE listing_alert ADD COLUMN portal VARCHAR(16);
ALTER TABLE listing_alert ADD CONSTRAINT ck_listing_alert_target CHECK (
    (kind = 'FEED_STALE' AND annonce_id IS NULL AND portal IS NOT NULL
        AND portal IN ('MUBAWAB', 'AVITO'))
    OR (kind <> 'FEED_STALE' AND annonce_id IS NOT NULL AND portal IS NULL));
ALTER TABLE listing_alert ADD CONSTRAINT uk_listing_alert_feed_open
    UNIQUE (org_id, portal, kind, open_slot);

-- Dernier contrôle de chaque annonce : le chiffre « Annonces contrôlées » de la carte de l'agent
-- compte les annonces contrôlées au moins une fois sur 7 jours. Une ligne par annonce, récrite à
-- chaque contrôle ; elle part avec l'annonce.
CREATE TABLE listing_check (
    annonce_id BIGINT PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    checked_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_listing_check_annonce FOREIGN KEY (org_id, annonce_id)
        REFERENCES annonce (org_id, id) ON DELETE CASCADE
);

CREATE INDEX idx_listing_check_org_date ON listing_check (org_id, checked_at);
