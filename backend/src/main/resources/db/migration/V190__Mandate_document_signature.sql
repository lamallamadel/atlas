-- Document de mandat généré depuis le modèle (spec 13, UC-P7 étape 4) et signature en ligne.
-- Un seul document par mandat : il est figé dès qu'il est généré ; son empreinte SHA-256 est
-- celle que chaque signataire approuve. Le document signé ajoute l'annexe des preuves.
CREATE TABLE mandate_document (
    id BIGSERIAL PRIMARY KEY,
    mandate_id BIGINT NOT NULL,
    template_version VARCHAR(40) NOT NULL,
    template_validated BOOLEAN NOT NULL,
    content_html TEXT NOT NULL,
    content_sha256 VARCHAR(64) NOT NULL,
    signed_html TEXT,
    signed_sha256 VARCHAR(64),
    created_at TIMESTAMP NOT NULL,
    completed_at TIMESTAMP,
    CONSTRAINT uq_mandate_document_mandate UNIQUE (mandate_id)
);

-- Une signature par partie (OWNER, AGENCY) et par document. Les preuves restent ici :
-- méthode, niveau au sens de la loi 43-20, empreinte approuvée, horodatage, canal du code,
-- adresse IP et navigateur. Le numéro de téléphone n'est gardé que masqué.
CREATE TABLE mandate_signature (
    id BIGSERIAL PRIMARY KEY,
    document_id BIGINT NOT NULL,
    mandate_id BIGINT NOT NULL,
    signer_role VARCHAR(16) NOT NULL,
    signer_org_id VARCHAR(255) NOT NULL,
    signer_user_id VARCHAR(255),
    signer_name VARCHAR(255),
    signer_phone_masked VARCHAR(32),
    method VARCHAR(32) NOT NULL,
    signature_level VARCHAR(16) NOT NULL,
    otp_channel VARCHAR(16),
    provider VARCHAR(64),
    provider_reference VARCHAR(255),
    consent_text VARCHAR(1000) NOT NULL,
    document_sha256 VARCHAR(64) NOT NULL,
    ip_address VARCHAR(64),
    user_agent VARCHAR(500),
    signed_at TIMESTAMP NOT NULL,
    CONSTRAINT uq_mandate_signature_role UNIQUE (document_id, signer_role)
);

CREATE INDEX idx_mandate_signature_mandate ON mandate_signature (mandate_id);
