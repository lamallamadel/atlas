-- Passage de statut soumis à la validation d'un manager : la demande d'un agent attend ici la
-- décision (validée : le passage s'applique au nom du manager ; refusée ; retirée ; périmée si le
-- dossier a changé de statut entre-temps).
CREATE TABLE status_change_request (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    from_code VARCHAR(64),
    to_code VARCHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL,
    requested_by VARCHAR(255),
    loss_reason VARCHAR(255),
    won_reason VARCHAR(255),
    reason TEXT,
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    decision_note TEXT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_status_change_request_org ON status_change_request (org_id, status);
CREATE INDEX idx_status_change_request_dossier ON status_change_request (dossier_id, status);
