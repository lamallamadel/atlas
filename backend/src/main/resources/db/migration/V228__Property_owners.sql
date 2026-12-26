-- ADR 0015, lot 5 : le bien appartient à ses propriétaires, jamais à l'agence. property n'a plus
-- d'agence : owner_org_id est l'espace du propriétaire (vide s'il n'utilise pas Atlas) et
-- entered_by_org_id l'agence qui a saisi la fiche, sans droit de propriété.

ALTER TABLE property RENAME COLUMN org_id TO owner_org_id;
ALTER TABLE property ALTER COLUMN owner_org_id DROP NOT NULL;
ALTER TABLE property ADD COLUMN entered_by_org_id VARCHAR(255);
ALTER TABLE property ADD CONSTRAINT ck_property_origin CHECK (owner_org_id IS NOT NULL OR entered_by_org_id IS NOT NULL);
CREATE INDEX idx_property_entered_by ON property (entered_by_org_id);

ALTER TABLE annonce ADD CONSTRAINT fk_annonce_property FOREIGN KEY (property_id) REFERENCES property (id);

-- Une ligne peut exister sans identité (propriétaire anonyme). La quote-part n'est écrite qu'ici.
CREATE TABLE bien_proprietaire (
    id BIGSERIAL PRIMARY KEY,
    property_id BIGINT NOT NULL,
    owner_org_id VARCHAR(255),
    share_percent NUMERIC(5, 2),
    started_on DATE NOT NULL,
    ended_on DATE,
    created_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    CONSTRAINT fk_bien_proprietaire_property FOREIGN KEY (property_id) REFERENCES property (id),
    CONSTRAINT ck_bien_proprietaire_share CHECK (share_percent IS NULL OR (share_percent > 0 AND share_percent <= 100)),
    CONSTRAINT ck_bien_proprietaire_dates CHECK (ended_on IS NULL OR ended_on >= started_on)
);
CREATE INDEX idx_bien_proprietaire_property ON bien_proprietaire (property_id);

INSERT INTO bien_proprietaire (property_id, owner_org_id, started_on, created_at)
SELECT id, owner_org_id, CAST(created_at AS DATE), created_at FROM property;

-- Comment le bien a été confié, et lequel.
ALTER TABLE opportunity ADD COLUMN origin VARCHAR(16);
ALTER TABLE opportunity ADD COLUMN property_id BIGINT;
ALTER TABLE opportunity ADD CONSTRAINT ck_opportunity_origin CHECK (origin IS NULL OR origin IN ('ATLAS', 'PAPER', 'VERBAL'));
ALTER TABLE opportunity ADD CONSTRAINT fk_opportunity_property FOREIGN KEY (property_id) REFERENCES property (id);
CREATE INDEX idx_opportunity_property ON opportunity (org_id, property_id);

ALTER TABLE contact_opportunity ADD COLUMN property_owner_id BIGINT;
ALTER TABLE contact_opportunity ADD CONSTRAINT fk_contact_opportunity_owner FOREIGN KEY (property_owner_id) REFERENCES bien_proprietaire (id);

-- Nom vu seulement de celui qui l'a saisi, des managers et de l'administrateur.
ALTER TABLE contact ADD COLUMN confidential BOOLEAN DEFAULT FALSE NOT NULL;
