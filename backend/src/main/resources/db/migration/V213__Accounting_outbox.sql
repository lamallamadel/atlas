-- SF-25, lot 2.3 : file comptable propre à la comptabilité, correspondance entre les objets
-- d'Atlas et ceux du logiciel, et journal des échanges sans secret.
-- Une seule opération à la fois par connexion (verrou de ligne sur accounting_connection) ;
-- clé d'idempotence unique par connexion ; une opération attend celle dont elle dépend.

CREATE TABLE accounting_outbox (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT NOT NULL REFERENCES accounting_connection (id),
    operation VARCHAR(24) NOT NULL,
    subject_id BIGINT NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    depends_on_id BIGINT REFERENCES accounting_outbox (id),
    status VARCHAR(16) NOT NULL,
    attempts INTEGER NOT NULL,
    next_attempt_at TIMESTAMP NOT NULL,
    last_error_code VARCHAR(64),
    last_error_message VARCHAR(500),
    synced_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_accounting_outbox_key UNIQUE (connection_id, idempotency_key)
);

CREATE INDEX idx_accounting_outbox_due ON accounting_outbox (status, next_attempt_at);
CREATE INDEX idx_accounting_outbox_conn ON accounting_outbox (connection_id, status);

CREATE TABLE accounting_external_ref (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT NOT NULL REFERENCES accounting_connection (id),
    object_type VARCHAR(24) NOT NULL,
    object_id BIGINT NOT NULL,
    atlas_ref VARCHAR(80) NOT NULL,
    remote_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_accounting_external_ref UNIQUE (connection_id, object_type, object_id)
);

CREATE TABLE accounting_sync_log (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    outbox_id BIGINT NOT NULL REFERENCES accounting_outbox (id),
    operation VARCHAR(24) NOT NULL,
    outcome VARCHAR(16) NOT NULL,
    message VARCHAR(500),
    purged_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_accounting_sync_log_outbox ON accounting_sync_log (outbox_id);
CREATE INDEX idx_accounting_sync_log_created ON accounting_sync_log (created_at);
