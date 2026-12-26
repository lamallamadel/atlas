-- Contrat de gestion (ADR 0015, V1.5) : détail du compte de gestion d'un bailleur. Chaque mois,
-- Atlas prépare la demande de facture des honoraires ; next_period est le prochain mois à préparer.

CREATE TABLE management_contract (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    account_id BIGINT NOT NULL,
    fee_mode VARCHAR(16) NOT NULL,
    monthly_rent_cents BIGINT,
    fee_percent DECIMAL(5, 2),
    flat_fee_cents BIGINT,
    tva_rate INTEGER NOT NULL,
    starts_on DATE NOT NULL,
    ends_on DATE,
    next_period VARCHAR(7) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT fk_management_contract_account FOREIGN KEY (org_id, account_id) REFERENCES account (org_id, id),
    CONSTRAINT ck_management_contract_fee CHECK (
        (fee_mode = 'PERCENT' AND monthly_rent_cents > 0 AND fee_percent > 0 AND fee_percent <= 100
            AND monthly_rent_cents IS NOT NULL AND fee_percent IS NOT NULL AND flat_fee_cents IS NULL)
        OR (fee_mode = 'FLAT' AND flat_fee_cents > 0 AND flat_fee_cents IS NOT NULL
            AND monthly_rent_cents IS NULL AND fee_percent IS NULL)),
    CONSTRAINT ck_management_contract_dates CHECK (ends_on IS NULL OR ends_on >= starts_on)
);
CREATE INDEX idx_management_contract_account ON management_contract (account_id);
CREATE INDEX idx_management_contract_next ON management_contract (next_period);
