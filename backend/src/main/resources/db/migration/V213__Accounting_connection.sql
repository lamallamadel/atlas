-- SF-25, lot 2.2 : logiciel comptable relié par l'agence (Odoo d'abord) et correspondances.
-- La clé d'API reste dans integration_connection (chiffrée, jamais renvoyée) ; cette table garde
-- ce qu'il faut pour parler au logiciel et ce qu'Atlas en a lu. Les correspondances associent
-- les taux de TVA, les modes de règlement et les types d'honoraires aux identifiants du
-- logiciel, avec un compte CGNC indicatif à confirmer par le comptable.

CREATE TABLE accounting_connection (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    integration_connection_id BIGINT NOT NULL REFERENCES integration_connection (id),
    provider VARCHAR(16) NOT NULL,
    transport VARCHAR(16) NOT NULL,
    base_url VARCHAR(500) NOT NULL,
    database_name VARCHAR(120),
    login VARCHAR(255),
    remote_user_id BIGINT,
    server_version VARCHAR(40),
    company_id BIGINT,
    company_name VARCHAR(255),
    company_vat VARCHAR(40),
    company_registry VARCHAR(40),
    key_expires_on DATE,
    lock_date DATE,
    tax_lock_date DATE,
    setup_json ${json_type},
    setup_read_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_accounting_connection_org UNIQUE (org_id)
);

CREATE TABLE accounting_tax_mapping (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT NOT NULL REFERENCES accounting_connection (id),
    tva_rate INTEGER NOT NULL,
    valid_from DATE,
    remote_id BIGINT NOT NULL,
    remote_label VARCHAR(255),
    cgnc_account VARCHAR(10),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_accounting_tax_mapping_conn ON accounting_tax_mapping (connection_id);

CREATE TABLE accounting_journal_mapping (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT NOT NULL REFERENCES accounting_connection (id),
    journal_usage VARCHAR(24) NOT NULL,
    remote_id BIGINT NOT NULL,
    remote_label VARCHAR(255),
    cgnc_account VARCHAR(10),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_accounting_journal_mapping UNIQUE (connection_id, journal_usage)
);

CREATE TABLE accounting_fee_mapping (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT NOT NULL REFERENCES accounting_connection (id),
    fee_kind VARCHAR(24) NOT NULL,
    remote_id BIGINT NOT NULL,
    remote_label VARCHAR(255),
    cgnc_account VARCHAR(10),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_accounting_fee_mapping UNIQUE (connection_id, fee_kind)
);
