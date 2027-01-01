-- Financement de l'acquéreur et solvabilité du locataire (SF-03 EX-CRM-064 à 069).
--
-- Données personnelles financières : une table à part, jamais une colonne de « dossier », pour
-- qu'aucune lecture, aucun export ni aucune API existante ne les emporte par défaut. Une ligne au
-- plus par dossier ; elle disparaît avec lui. Les colonnes d'un type restent vides pour l'autre.
CREATE TABLE dossier_finance (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    -- Acquéreur : apport, crédit envisagé, accord de principe (NONE, IN_PROGRESS, OBTAINED).
    down_payment NUMERIC(14, 2),
    loan_amount NUMERIC(14, 2),
    bank_agreement VARCHAR(16),
    -- Locataire : situation professionnelle, profession, revenu mensuel net.
    employment_status VARCHAR(32),
    occupation VARCHAR(80),
    monthly_net_income NUMERIC(14, 2),
    updated_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_dossier_finance_dossier UNIQUE (dossier_id),
    CONSTRAINT fk_dossier_finance_dossier FOREIGN KEY (org_id, dossier_id)
        REFERENCES dossier (org_id, id) ON DELETE CASCADE,
    -- La base ne connaît que les valeurs que le code écrit (V243).
    CONSTRAINT ck_dossier_finance_bank_agreement CHECK (bank_agreement IN
        ('NONE', 'IN_PROGRESS', 'OBTAINED')),
    CONSTRAINT ck_dossier_finance_employment_status CHECK (employment_status IN
        ('PERMANENT', 'FIXED_TERM', 'CIVIL_SERVANT', 'SELF_EMPLOYED', 'BUSINESS_OWNER', 'RETIRED',
         'STUDENT', 'UNEMPLOYED', 'OTHER'))
);
CREATE INDEX idx_dossier_finance_org ON dossier_finance (org_id);
