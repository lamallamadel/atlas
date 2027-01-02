-- Honoraires d'un mandat de vente conclu hors d'Atlas, sur papier ou de vive voix (SF-03 EX-CRM-086).
--
-- Un mandat signé sur Atlas porte ses honoraires ; un mandat papier ou verbal n'en disait rien, et
-- la carte « Prix et positionnement » ne pouvait pas écrire le net vendeur. L'agence les saisit
-- ici : une ligne au plus par dossier, qui disparaît avec lui. Rien n'est écrit pour les mandats
-- existants : leurs honoraires restent inconnus tant que l'agence ne les saisit pas.
CREATE TABLE dossier_mandate_fee (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    commission_kind VARCHAR(16) NOT NULL,
    commission_value NUMERIC(15, 2) NOT NULL,
    commission_payer VARCHAR(16) NOT NULL,
    updated_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_dossier_mandate_fee_dossier UNIQUE (dossier_id),
    CONSTRAINT fk_dossier_mandate_fee_dossier FOREIGN KEY (org_id, dossier_id)
        REFERENCES dossier (org_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_dossier_mandate_fee_kind CHECK (commission_kind IN ('PERCENT', 'FLAT')),
    CONSTRAINT ck_dossier_mandate_fee_payer CHECK
        (commission_payer IN ('SELLER', 'BUYER', 'SHARED')),
    CONSTRAINT ck_dossier_mandate_fee_value CHECK
        (commission_value > 0 AND (commission_kind <> 'PERCENT' OR commission_value <= 10))
);
CREATE INDEX idx_dossier_mandate_fee_org ON dossier_mandate_fee (org_id);
