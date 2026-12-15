-- SF-14 : parrainage client et programme partenaires (phase 1). Tables de la plateforme, sans
-- filtre d'organisation : l'accès passe par les services (page Parrainage de l'agence, filtrée sur
-- son org_id ; back-office réservé à SUPER_ADMIN). Pas de contrainte CHECK sur les statuts : les
-- valeurs sont celles des énumérations Java. Les règles (durée du lien, essai, plafond, seuil de
-- versement, délais) sont dans la configuration atlas.referral.*.

-- Qui recommande : une agence cliente (type CLIENT, org_id renseigné) ou un partenaire.
CREATE TABLE referral_partner (
    id BIGSERIAL PRIMARY KEY,
    type VARCHAR(16) NOT NULL,
    org_id VARCHAR(255),
    company_name VARCHAR(255) NOT NULL,
    legal_status VARCHAR(32),
    ice VARCHAR(32),
    rc VARCHAR(64),
    contact_name VARCHAR(255),
    contact_email VARCHAR(255),
    contact_phone VARCHAR(50),
    city VARCHAR(100),
    pitch VARCHAR(2000),
    status VARCHAR(16) NOT NULL,
    status_reason VARCHAR(500),
    contract_date DATE,
    consent_text VARCHAR(500),
    consent_at TIMESTAMP,
    show_name BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT ux_referral_partner_org UNIQUE (org_id)
);
CREATE INDEX ix_referral_partner_status ON referral_partner (status);

-- Code et lien (/biz?ref=CODE). Un ancien code reste valable jusqu'à valid_until.
CREATE TABLE referral_code (
    id BIGSERIAL PRIMARY KEY,
    partner_id BIGINT NOT NULL,
    code VARCHAR(16) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    valid_until TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT ux_referral_code_code UNIQUE (code),
    CONSTRAINT fk_referral_code_partner FOREIGN KEY (partner_id) REFERENCES referral_partner (id)
);
CREATE INDEX ix_referral_code_partner ON referral_code (partner_id);

-- Lien entre un recommandant et une demande de démo, puis l'agence créée.
CREATE TABLE referral_attribution (
    id BIGSERIAL PRIMARY KEY,
    partner_id BIGINT NOT NULL,
    code_id BIGINT,
    dossier_id BIGINT,
    referred_org_id VARCHAR(255),
    lead_name VARCHAR(255),
    lead_email VARCHAR(255),
    lead_phone VARCHAR(50),
    source VARCHAR(16) NOT NULL,
    first_click_at TIMESTAMP NOT NULL,
    status VARCHAR(16) NOT NULL,
    reason VARCHAR(500),
    proof VARCHAR(2000),
    signals VARCHAR(500),
    paid_months INT NOT NULL DEFAULT 0,
    annual_paid_at TIMESTAMP,
    qualified_at TIMESTAMP,
    validated_by VARCHAR(255),
    validated_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_referral_attribution_partner FOREIGN KEY (partner_id) REFERENCES referral_partner (id),
    CONSTRAINT fk_referral_attribution_code FOREIGN KEY (code_id) REFERENCES referral_code (id)
);
CREATE INDEX ix_referral_attribution_status ON referral_attribution (status);
CREATE INDEX ix_referral_attribution_partner ON referral_attribution (partner_id);
CREATE INDEX ix_referral_attribution_dossier ON referral_attribution (dossier_id);
CREATE INDEX ix_referral_attribution_org ON referral_attribution (referred_org_id);

-- Ce qui est dû : un mois offert (AVOIR) à une agence cliente, ou une prime (PRIME) à un
-- partenaire. Une seule récompense par attribution, donc par agence filleule.
CREATE TABLE referral_reward (
    id BIGSERIAL PRIMARY KEY,
    attribution_id BIGINT NOT NULL,
    partner_id BIGINT NOT NULL,
    type VARCHAR(16) NOT NULL,
    amount_ht_cents BIGINT NOT NULL,
    plan VARCHAR(16),
    status VARCHAR(16) NOT NULL,
    invoice_id BIGINT,
    payout_id BIGINT,
    -- Prime reprise après versement : versement suivant dont elle a été déduite.
    deducted_payout_id BIGINT,
    acquired_at TIMESTAMP,
    applied_at TIMESTAMP,
    reason VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT ux_referral_reward_attribution UNIQUE (attribution_id),
    CONSTRAINT fk_referral_reward_attribution FOREIGN KEY (attribution_id) REFERENCES referral_attribution (id),
    CONSTRAINT fk_referral_reward_partner FOREIGN KEY (partner_id) REFERENCES referral_partner (id)
);
CREATE INDEX ix_referral_reward_partner ON referral_reward (partner_id, status);

-- Versements trimestriels aux partenaires, contre leur facture. Enregistrés ici seulement : le
-- virement part hors de l'application.
CREATE TABLE referral_payout (
    id BIGSERIAL PRIMARY KEY,
    partner_id BIGINT NOT NULL,
    quarter VARCHAR(7) NOT NULL,
    total_ht_cents BIGINT NOT NULL,
    tva_cents BIGINT NOT NULL,
    invoice_reference VARCHAR(128),
    status VARCHAR(16) NOT NULL,
    paid_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT ux_referral_payout_quarter UNIQUE (partner_id, quarter),
    CONSTRAINT fk_referral_payout_partner FOREIGN KEY (partner_id) REFERENCES referral_partner (id)
);
