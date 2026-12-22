-- SF-25, lot 2.4 : écarts trouvés par le contrôle quotidien (jamais corrigés seuls, R-CPT-10) et
-- dernier avertissement envoyé avant l'expiration de la clé d'API (EX-CPT-020).

CREATE TABLE accounting_recon_finding (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT NOT NULL REFERENCES accounting_connection (id),
    request_id BIGINT NOT NULL REFERENCES fee_invoice_request (id),
    kind VARCHAR(32) NOT NULL,
    atlas_value VARCHAR(120),
    remote_value VARCHAR(120),
    message VARCHAR(500) NOT NULL,
    detected_at TIMESTAMP NOT NULL,
    resolved_at TIMESTAMP,
    resolved_by VARCHAR(255),
    resolution VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_accounting_recon_open ON accounting_recon_finding (org_id, resolved_at);
CREATE INDEX idx_accounting_recon_request ON accounting_recon_finding (request_id, kind);

ALTER TABLE accounting_connection ADD COLUMN key_warned_days INTEGER;
