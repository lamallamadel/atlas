-- Budget prévu d'une campagne, en dirhams entiers : il sert au coût par lead. Facultatif.
ALTER TABLE campaign ADD COLUMN budget INTEGER;
ALTER TABLE campaign ADD CONSTRAINT ck_campaign_budget CHECK (budget >= 1);

-- Relances envoyées aux contacts d'une campagne : quand, par qui, en quelle langue, et combien de
-- messages sont partis ou ont été refusés. Le détail de chaque message reste dans son dossier.
CREATE TABLE campaign_send (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    campaign_id BIGINT NOT NULL,
    language VARCHAR(8) NOT NULL,
    queued INTEGER NOT NULL,
    refused INTEGER NOT NULL,
    sent_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_campaign_send_org UNIQUE (org_id, id),
    CONSTRAINT fk_campaign_send_campaign FOREIGN KEY (org_id, campaign_id) REFERENCES campaign (org_id, id),
    CONSTRAINT ck_campaign_send_language CHECK (language IN ('fr', 'ar')),
    CONSTRAINT ck_campaign_send_counts CHECK (queued >= 0 AND refused >= 0)
);
CREATE INDEX idx_campaign_send_campaign ON campaign_send (org_id, campaign_id);
