-- SF-33, lot 4 (EX-AGT-080 à 089) : estimation d'un bien à partir des prix affichés.
-- Une estimation garde ce qui a servi au calcul : le bien tel que l'agent l'a confirmé, les
-- annonces comparables sous leur forme réduite, les corrections et la version des règles. Relue
-- plus tard, elle est identique, même si une annonce comparable a été retirée (EX-AGT-089).
-- comparables : pour une annonce d'un autre annonceur, seuls le quartier, la surface et le prix
-- au m² sont écrits ; ni identifiant, ni nom, ni référence (R-AGT-20).
-- Sous trois comparables, aucun chiffre : low, median, high, price_per_m2 et reliability sont
-- NULL ensemble (EX-AGT-083).
-- pitch et pitch_by_ai : l'argumentaire arrive avec la seconde demande du lot 4.
CREATE TABLE valuation (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    annonce_id BIGINT NOT NULL,
    category VARCHAR(255),
    transaction_kind VARCHAR(10) NOT NULL,
    city VARCHAR(255) NOT NULL,
    district VARCHAR(255),
    surface DOUBLE PRECISION NOT NULL,
    floor_band VARCHAR(20),
    property_condition VARCHAR(20),
    scope VARCHAR(10) NOT NULL,
    comparables_count INTEGER NOT NULL,
    low BIGINT,
    median BIGINT,
    high BIGINT,
    price_per_m2 BIGINT,
    reliability VARCHAR(10),
    rules_version INTEGER NOT NULL,
    corrections ${json_type},
    comparables ${json_type},
    pitch TEXT,
    pitch_by_ai BOOLEAN DEFAULT FALSE NOT NULL,
    created_by VARCHAR(255),
    created_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT fk_valuation_annonce FOREIGN KEY (org_id, annonce_id)
        REFERENCES annonce (org_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_valuation_transaction CHECK (transaction_kind IN ('SALE', 'RENT')),
    CONSTRAINT ck_valuation_scope CHECK (scope IN ('DISTRICT', 'CITY')),
    CONSTRAINT ck_valuation_reliability CHECK (reliability IN ('GOOD', 'MEDIUM', 'LOW')),
    CONSTRAINT ck_valuation_floor CHECK (
        floor_band IN ('GROUND', 'LOW', 'HIGH_LIFT', 'HIGH_NO_LIFT')),
    CONSTRAINT ck_valuation_condition CHECK (
        property_condition IN ('neuf', 'bon_etat', 'a_rafraichir', 'a_renover')),
    CONSTRAINT ck_valuation_surface CHECK (surface > 0),
    CONSTRAINT ck_valuation_figures CHECK (
        (comparables_count >= 3 AND low IS NOT NULL AND median IS NOT NULL AND high IS NOT NULL
            AND price_per_m2 IS NOT NULL AND reliability IS NOT NULL
            AND low <= median AND median <= high)
        OR (comparables_count < 3 AND low IS NULL AND median IS NULL AND high IS NULL
            AND price_per_m2 IS NULL AND reliability IS NULL)),
    CONSTRAINT ck_valuation_scope_reliability CHECK (
        reliability IS NULL
        OR (scope = 'CITY' AND reliability = 'LOW')
        OR (scope = 'DISTRICT' AND reliability IN ('GOOD', 'MEDIUM')))
);

CREATE INDEX idx_valuation_annonce ON valuation (org_id, annonce_id, created_at);
CREATE INDEX idx_valuation_org_created ON valuation (org_id, created_at);
