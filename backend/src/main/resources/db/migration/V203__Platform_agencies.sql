-- SF-26, lot 2 : demandes d'ouverture d'agence et accès support. Tables de la plateforme, sans
-- filtre d'organisation : routes SUPER_ADMIN, sauf le dépôt public d'une demande.

CREATE TABLE agency_request (
    id BIGSERIAL PRIMARY KEY,
    agency_name VARCHAR(255) NOT NULL,
    city VARCHAR(120) NOT NULL,
    first_name VARCHAR(120) NOT NULL,
    last_name VARCHAR(120) NOT NULL,
    email VARCHAR(255) NOT NULL,
    phone VARCHAR(32) NOT NULL,
    team_size VARCHAR(50),
    message VARCHAR(2000),
    consent_text VARCHAR(500) NOT NULL,
    consent_at TIMESTAMP NOT NULL,
    status VARCHAR(16) NOT NULL,
    decision_note VARCHAR(500),
    decided_at TIMESTAMP,
    decided_by VARCHAR(255),
    org_id VARCHAR(255),
    created_at TIMESTAMP NOT NULL
);
CREATE INDEX ix_agency_request_status ON agency_request (status, created_at);
CREATE INDEX ix_agency_request_email ON agency_request (email);

-- Un accès ouvert = closed_at vide et expires_at à venir.
CREATE TABLE platform_support_access (
    id BIGSERIAL PRIMARY KEY,
    actor_id VARCHAR(255) NOT NULL,
    org_id VARCHAR(255) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    opened_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    closed_at TIMESTAMP
);
CREATE INDEX ix_platform_support_access_actor ON platform_support_access (actor_id, expires_at);
