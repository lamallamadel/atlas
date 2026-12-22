-- SF-25, lot 2.1 : demandes de facture d'honoraires de l'agence, avoirs et règlements.
-- Atlas ne numérote jamais : legal_number est rendu par le logiciel comptable (lot 2.3).
-- Montants en centimes de MAD. Une facture émise est figée (refus dans l'entité, et trigger
-- PostgreSQL dans migration-postgres).

CREATE TABLE billing_party (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    legal_name VARCHAR(255) NOT NULL,
    address_line VARCHAR(500),
    city VARCHAR(120),
    country VARCHAR(2) NOT NULL,
    ice VARCHAR(15),
    tax_id VARCHAR(20),
    rc_number VARCHAR(40),
    rc_court VARCHAR(120),
    email VARCHAR(255),
    phone VARCHAR(40),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_billing_party_org ON billing_party (org_id, legal_name);

CREATE TABLE fee_invoice_request (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    mandate_id BIGINT,
    billing_party_id BIGINT,
    kind VARCHAR(16) NOT NULL,
    credited_request_id BIGINT,
    status VARCHAR(16) NOT NULL,
    payer VARCHAR(16),
    share_percent INTEGER,
    sale_price_cents BIGINT,
    total_ht_cents BIGINT NOT NULL,
    total_tva_cents BIGINT NOT NULL,
    total_ttc_cents BIGINT NOT NULL,
    paid_cents BIGINT NOT NULL,
    reason VARCHAR(500),
    legal_number VARCHAR(64),
    issued_at TIMESTAMP,
    validated_at TIMESTAMP,
    validated_by VARCHAR(255),
    cancelled_at TIMESTAMP,
    cancel_reason VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT fk_fee_request_party FOREIGN KEY (billing_party_id) REFERENCES billing_party (id),
    CONSTRAINT fk_fee_request_credited
        FOREIGN KEY (credited_request_id) REFERENCES fee_invoice_request (id)
);

CREATE INDEX idx_fee_request_dossier ON fee_invoice_request (dossier_id);
CREATE INDEX idx_fee_request_status ON fee_invoice_request (org_id, status);
CREATE INDEX idx_fee_request_credited ON fee_invoice_request (credited_request_id);

CREATE TABLE fee_invoice_line (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    request_id BIGINT NOT NULL,
    dossier_id BIGINT NOT NULL,
    position INTEGER NOT NULL,
    label VARCHAR(255) NOT NULL,
    fee_kind VARCHAR(24) NOT NULL,
    quantity INTEGER NOT NULL,
    unit_ht_cents BIGINT NOT NULL,
    tva_rate INTEGER NOT NULL,
    total_ht_cents BIGINT NOT NULL,
    total_tva_cents BIGINT NOT NULL,
    total_ttc_cents BIGINT NOT NULL,
    credited_line_id BIGINT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT fk_fee_line_request FOREIGN KEY (request_id) REFERENCES fee_invoice_request (id)
);

CREATE INDEX idx_fee_line_request ON fee_invoice_line (request_id, position);

CREATE TABLE fee_payment (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    request_id BIGINT NOT NULL,
    dossier_id BIGINT NOT NULL,
    method VARCHAR(16) NOT NULL,
    amount_cents BIGINT NOT NULL,
    paid_on DATE NOT NULL,
    reference VARCHAR(64),
    bank VARCHAR(120),
    status VARCHAR(16) NOT NULL,
    cancelled_at TIMESTAMP,
    cancel_reason VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT fk_fee_payment_request FOREIGN KEY (request_id) REFERENCES fee_invoice_request (id)
);

CREATE INDEX idx_fee_payment_request ON fee_payment (request_id);
