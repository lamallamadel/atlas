-- Alertes du portail sans compte : un acquéreur ou un locataire laisse son numéro WhatsApp et ses
-- critères, avec un consentement explicite (loi 09-08). Objet de la plateforme, sans organisation
-- d'agence : la recherche couvre toutes les agences, comme le portail.
CREATE TABLE portal_alert (
    id BIGSERIAL PRIMARY KEY,
    token VARCHAR(36) NOT NULL,
    phone VARCHAR(32) NOT NULL,
    locale VARCHAR(8) NOT NULL,
    criteria ${json_type} NOT NULL,
    status VARCHAR(16) NOT NULL,
    consent_text VARCHAR(1000) NOT NULL,
    consent_at TIMESTAMP NOT NULL,
    last_annonce_id BIGINT,
    last_sent_at TIMESTAMP,
    sent_count INTEGER NOT NULL,
    stopped_at TIMESTAMP,
    stop_reason VARCHAR(32),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_portal_alert_token UNIQUE (token)
);

CREATE INDEX idx_portal_alert_status ON portal_alert (status);
CREATE INDEX idx_portal_alert_phone ON portal_alert (phone);
