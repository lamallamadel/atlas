-- ADR 0015, lot 1 : personnes, clients, affaires et comptes, séparés du dossier.
-- Chaque lien entre tables d'agence porte (org_id, id) : la base refuse qu'une ligne d'une agence en
-- désigne une d'une autre. Le statut reste sur le dossier (ADR 0004) : ni le lead ni l'opportunité
-- n'ont le leur.

ALTER TABLE dossier ADD CONSTRAINT uk_dossier_org UNIQUE (org_id, id);

CREATE TABLE societe (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    ice VARCHAR(15),
    rc_number VARCHAR(40),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_societe_org UNIQUE (org_id, id)
);

CREATE TABLE contact (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    societe_id BIGINT,
    first_name VARCHAR(120),
    last_name VARCHAR(120),
    display_name VARCHAR(255),
    phone VARCHAR(50),
    email VARCHAR(255),
    address VARCHAR(500),
    archived_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_contact_org UNIQUE (org_id, id),
    CONSTRAINT fk_contact_societe FOREIGN KEY (org_id, societe_id) REFERENCES societe (org_id, id)
);

CREATE TABLE campaign (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    starts_on DATE,
    ends_on DATE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_campaign_org UNIQUE (org_id, id)
);

-- campaign_id est facultatif : un appel ou une demande du portail n'ont pas de campagne.
CREATE TABLE lead (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    campaign_id BIGINT,
    contact_id BIGINT,
    name VARCHAR(255),
    phone VARCHAR(50),
    email VARCHAR(255),
    source VARCHAR(100),
    converted_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_lead_org UNIQUE (org_id, id),
    CONSTRAINT fk_lead_campaign FOREIGN KEY (org_id, campaign_id) REFERENCES campaign (org_id, id),
    CONSTRAINT fk_lead_contact FOREIGN KEY (org_id, contact_id) REFERENCES contact (org_id, id)
);

CREATE TABLE campaign_contact (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    campaign_id BIGINT NOT NULL,
    contact_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_campaign_contact_org UNIQUE (org_id, id),
    CONSTRAINT fk_campaign_contact_campaign FOREIGN KEY (org_id, campaign_id) REFERENCES campaign (org_id, id),
    CONSTRAINT fk_campaign_contact_contact FOREIGN KEY (org_id, contact_id) REFERENCES contact (org_id, id),
    CONSTRAINT uk_campaign_contact UNIQUE (campaign_id, contact_id)
);

CREATE TABLE opportunity (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_opportunity_org UNIQUE (org_id, id),
    CONSTRAINT ck_opportunity_kind CHECK (kind IN ('PURCHASE', 'RENTAL', 'MANDATE', 'B2B'))
);

CREATE TABLE contact_opportunity (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    contact_id BIGINT NOT NULL,
    opportunity_id BIGINT NOT NULL,
    role VARCHAR(50) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_contact_opportunity_org UNIQUE (org_id, id),
    CONSTRAINT fk_contact_opportunity_contact FOREIGN KEY (org_id, contact_id) REFERENCES contact (org_id, id),
    CONSTRAINT fk_contact_opportunity_opportunity FOREIGN KEY (org_id, opportunity_id) REFERENCES opportunity (org_id, id),
    CONSTRAINT uk_contact_opportunity UNIQUE (opportunity_id, contact_id, role)
);

CREATE TABLE customer (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    societe_id BIGINT,
    display_name VARCHAR(255),
    archived_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_customer_org UNIQUE (org_id, id),
    CONSTRAINT fk_customer_societe FOREIGN KEY (org_id, societe_id) REFERENCES societe (org_id, id)
);

CREATE TABLE customer_contact (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    customer_id BIGINT NOT NULL,
    contact_id BIGINT NOT NULL,
    role VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_customer_contact_org UNIQUE (org_id, id),
    CONSTRAINT fk_customer_contact_customer FOREIGN KEY (org_id, customer_id) REFERENCES customer (org_id, id),
    CONSTRAINT fk_customer_contact_contact FOREIGN KEY (org_id, contact_id) REFERENCES contact (org_id, id),
    CONSTRAINT uk_customer_contact UNIQUE (customer_id, contact_id),
    CONSTRAINT ck_customer_contact_role CHECK (role IN ('HOLDER', 'CO_HOLDER', 'REPRESENTATIVE'))
);

-- Ce que l'agence gère pour un client. Une affaire peut ouvrir plusieurs comptes (bailleur et
-- locataire, vendeur et acheteur).
CREATE TABLE account (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    customer_id BIGINT NOT NULL,
    opportunity_id BIGINT NOT NULL,
    property_id BIGINT,
    kind VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    opened_at TIMESTAMP NOT NULL,
    closed_at TIMESTAMP,
    close_reason VARCHAR(500),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_account_org UNIQUE (org_id, id),
    CONSTRAINT fk_account_customer FOREIGN KEY (org_id, customer_id) REFERENCES customer (org_id, id),
    CONSTRAINT fk_account_opportunity FOREIGN KEY (org_id, opportunity_id) REFERENCES opportunity (org_id, id),
    CONSTRAINT fk_account_property FOREIGN KEY (property_id) REFERENCES property (id),
    CONSTRAINT uk_account UNIQUE (opportunity_id, customer_id, kind),
    CONSTRAINT ck_account_kind CHECK (kind IN ('SALE', 'PURCHASE', 'MANAGEMENT', 'TENANCY')),
    CONSTRAINT ck_account_status CHECK (status IN ('OPEN', 'ACTIVE', 'SUSPENDED', 'CLOSED')),
    CONSTRAINT ck_account_closed CHECK ((status = 'CLOSED' AND closed_at IS NOT NULL AND close_reason IS NOT NULL)
        OR (status <> 'CLOSED' AND closed_at IS NULL AND close_reason IS NULL))
);

CREATE INDEX idx_contact_phone ON contact (org_id, phone);
CREATE INDEX idx_contact_email ON contact (org_id, email);
CREATE INDEX idx_contact_societe ON contact (societe_id);
CREATE INDEX idx_lead_phone ON lead (org_id, phone);
CREATE INDEX idx_lead_email ON lead (org_id, email);
CREATE INDEX idx_lead_contact ON lead (contact_id);
CREATE INDEX idx_lead_campaign ON lead (campaign_id);
CREATE INDEX idx_campaign_contact_contact ON campaign_contact (contact_id);
CREATE INDEX idx_contact_opportunity_contact ON contact_opportunity (contact_id);
CREATE INDEX idx_customer_societe ON customer (societe_id);
CREATE INDEX idx_customer_contact_contact ON customer_contact (contact_id);
CREATE INDEX idx_account_status ON account (org_id, status);
CREATE INDEX idx_account_customer ON account (customer_id);
CREATE INDEX idx_account_property ON account (property_id);

-- Le dossier est l'enveloppe : un seul par lead et par opportunité. La conversion garde le dossier.
ALTER TABLE dossier ADD COLUMN lead_id BIGINT;
ALTER TABLE dossier ADD COLUMN opportunity_id BIGINT;
ALTER TABLE dossier ADD CONSTRAINT fk_dossier_lead FOREIGN KEY (org_id, lead_id) REFERENCES lead (org_id, id);
ALTER TABLE dossier ADD CONSTRAINT fk_dossier_opportunity FOREIGN KEY (org_id, opportunity_id) REFERENCES opportunity (org_id, id);
ALTER TABLE dossier ADD CONSTRAINT uk_dossier_lead UNIQUE (lead_id);
ALTER TABLE dossier ADD CONSTRAINT uk_dossier_opportunity UNIQUE (opportunity_id);
