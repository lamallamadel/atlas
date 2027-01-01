-- SF-33, lot 3 (EX-AGT-100 à 104) : alertes de diffusion d'une annonce.
-- Une alerte dit ce qu'un contrôle sans IA a relevé sur une annonce publiée. Elle ne change jamais
-- l'annonce : un membre corrige, ou ignore en donnant un motif.
-- Une seule alerte ouverte par annonce et par nature : open_slot vaut 1 tant que l'alerte est
-- ouverte et NULL ensuite. H2 comme PostgreSQL tiennent deux NULL pour distincts dans une
-- contrainte d'unicité, ce qui laisse autant d'alertes closes qu'il en faut.
-- detail porte les valeurs relevées (nombre de photos, fourchette, champs vides) ; signature les
-- résume : une alerte ignorée ne revient pas tant que la signature ne change pas.
CREATE TABLE listing_alert (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    annonce_id BIGINT NOT NULL,
    kind VARCHAR(30) NOT NULL,
    severity VARCHAR(10) NOT NULL,
    status VARCHAR(10) DEFAULT 'OPEN' NOT NULL,
    open_slot SMALLINT DEFAULT 1,
    signature VARCHAR(500) NOT NULL,
    detail ${json_type},
    ignore_reason VARCHAR(300),
    detected_at TIMESTAMP WITH TIME ZONE NOT NULL,
    closed_at TIMESTAMP WITH TIME ZONE,
    closed_by VARCHAR(255),
    closed_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT fk_listing_alert_annonce FOREIGN KEY (org_id, annonce_id)
        REFERENCES annonce (org_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_listing_alert_kind CHECK (kind IN ('MISSING_FIELD', 'PHOTOS', 'DUPLICATE',
        'PRICE_OUTLIER', 'FEED_STALE', 'SOLD_STILL_PUBLISHED', 'NO_REQUEST_30D')),
    CONSTRAINT ck_listing_alert_severity CHECK (severity IN ('HIGH', 'MEDIUM', 'LOW')),
    CONSTRAINT ck_listing_alert_status CHECK (status IN ('OPEN', 'FIXED', 'IGNORED')),
    CONSTRAINT ck_listing_alert_open CHECK (
        (status = 'OPEN' AND open_slot = 1 AND closed_at IS NULL)
        OR (status <> 'OPEN' AND open_slot IS NULL AND closed_at IS NOT NULL)),
    CONSTRAINT ck_listing_alert_ignored CHECK (
        status <> 'IGNORED' OR (ignore_reason IS NOT NULL AND closed_by IS NOT NULL)),
    CONSTRAINT uk_listing_alert_open UNIQUE (annonce_id, kind, open_slot)
);

CREATE INDEX idx_listing_alert_org_status ON listing_alert (org_id, status);
