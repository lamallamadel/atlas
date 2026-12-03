-- Lot 5 : abonnement des agences (offre par paliers : Essentiel, Agence, Réseau), factures en MAD
-- avec TVA, paiement par carte (Stripe) ou par virement. Pas de filtre d'organisation : la
-- plateforme lit toutes les agences, l'accès passe par le service.
CREATE TABLE agency_subscription (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    status VARCHAR(16) NOT NULL,
    plan VARCHAR(16),
    billing_period VARCHAR(16),
    extra_users INT NOT NULL DEFAULT 0,
    payment_method VARCHAR(16),
    trial_ends_at TIMESTAMP NOT NULL,
    paid_until TIMESTAMP,
    cancel_at_period_end BOOLEAN NOT NULL DEFAULT FALSE,
    stripe_customer_id VARCHAR(64),
    stripe_subscription_id VARCHAR(64),
    last_notice VARCHAR(64),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT ux_agency_subscription_org UNIQUE (org_id)
);

CREATE TABLE agency_invoice (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    number VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    plan VARCHAR(16) NOT NULL,
    billing_period VARCHAR(16) NOT NULL,
    extra_users INT NOT NULL DEFAULT 0,
    period_start TIMESTAMP NOT NULL,
    period_end TIMESTAMP NOT NULL,
    amount_ht_cents BIGINT NOT NULL,
    tva_cents BIGINT NOT NULL,
    amount_ttc_cents BIGINT NOT NULL,
    payment_method VARCHAR(16) NOT NULL,
    issued_at TIMESTAMP NOT NULL,
    due_at TIMESTAMP NOT NULL,
    paid_at TIMESTAMP,
    payment_reference VARCHAR(128),
    stripe_invoice_id VARCHAR(64),
    customer_name VARCHAR(255),
    customer_address VARCHAR(500),
    customer_ice VARCHAR(32),
    lines_json VARCHAR(2000) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT ux_agency_invoice_number UNIQUE (number),
    CONSTRAINT ux_agency_invoice_stripe UNIQUE (stripe_invoice_id)
);
CREATE INDEX ix_agency_invoice_org ON agency_invoice (org_id, issued_at);

-- Numérotation continue des factures, par année (ATL-2026-00001).
CREATE TABLE agency_invoice_counter (
    invoice_year INT PRIMARY KEY,
    last_value INT NOT NULL
);

-- Agences déjà inscrites : 14 jours d'essai à compter de la mise en service, jamais rétroactifs.
INSERT INTO agency_subscription (org_id, status, extra_users, trial_ends_at, cancel_at_period_end, created_at, updated_at)
SELECT org_id, 'TRIAL', 0, CURRENT_TIMESTAMP + INTERVAL '14' DAY, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM organization
WHERE org_type NOT IN ('OWNER', 'PLATFORM');
