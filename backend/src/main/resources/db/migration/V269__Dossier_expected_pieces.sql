-- Pièces attendues par type de dossier (SF-03 EX-CRM-058 à 063).

-- Pièce à laquelle un document du dossier est rattaché. Plusieurs documents peuvent servir la même
-- pièce (recto et verso d'une pièce d'identité). Vide : le document n'est rattaché à aucune pièce.
ALTER TABLE document ADD COLUMN piece_code VARCHAR(64);
CREATE INDEX idx_document_piece ON document (dossier_id, piece_code);

-- Pièce que l'agent déclare « vue sur place » : qui, et quand (la date est celle de la création).
CREATE TABLE dossier_piece_seen (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    piece_code VARCHAR(64) NOT NULL,
    seen_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_dossier_piece_seen UNIQUE (dossier_id, piece_code),
    CONSTRAINT fk_dossier_piece_seen_dossier FOREIGN KEY (org_id, dossier_id)
        REFERENCES dossier (org_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_dossier_piece_seen_org ON dossier_piece_seen (org_id);

-- Liste des pièces qu'une agence attend pour un type de dossier. Aucune ligne pour un type : le
-- modèle système s'applique. Le code d'une pièce ne change pas ; son libellé et son rang, si.
CREATE TABLE dossier_piece_rule (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    case_type VARCHAR(64) NOT NULL,
    code VARCHAR(64) NOT NULL,
    label VARCHAR(120) NOT NULL,
    display_order INTEGER NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_dossier_piece_rule UNIQUE (org_id, case_type, code)
);
