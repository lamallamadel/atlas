-- SF-33, lot 4, seconde demande (EX-AGT-087, 088) : argumentaire de l'estimation et avis de
-- valeur en PDF.
-- pitch : le texte gardé avec l'estimation, écrit une fois, au moment du calcul. pitch_by_ai dit
-- s'il a été rédigé par un modèle. pitch_rejection dit pourquoi le texte d'un modèle a été écarté
-- au profit du texte sans IA : AMOUNT (un nombre absent du calcul), ADVERTISER (le nom d'un autre
-- annonceur ou d'un portail), CONTACT (lien, adresse, téléphone), LENGTH.
-- Sans chiffre, aucun texte (EX-AGT-083). Un texte écarté n'est jamais « rédigé par l'IA ».
ALTER TABLE valuation ADD COLUMN pitch_rejection VARCHAR(20);
ALTER TABLE valuation ADD CONSTRAINT ck_valuation_pitch CHECK (
    (pitch IS NULL AND pitch_by_ai = FALSE AND pitch_rejection IS NULL)
    OR (pitch IS NOT NULL AND median IS NOT NULL
        AND (pitch_rejection IS NULL
            OR (pitch_by_ai = FALSE
                AND pitch_rejection IN ('AMOUNT', 'ADVERTISER', 'CONTACT', 'LENGTH')))));
ALTER TABLE valuation ADD CONSTRAINT uk_valuation_org UNIQUE (org_id, id);

-- Un avis de valeur produit en PDF : qui, quand, pour quelle estimation. Le fichier se fabrique
-- dans le navigateur (T-AGT-01) et n'est pas gardé ; cette ligne sert le chiffre de la carte
-- « Estimation du bien » et la trace de ce qui est sorti de l'agence.
CREATE TABLE valuation_pdf (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    valuation_id BIGINT NOT NULL,
    created_by VARCHAR(255),
    created_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT fk_valuation_pdf_valuation FOREIGN KEY (org_id, valuation_id)
        REFERENCES valuation (org_id, id) ON DELETE CASCADE
);

CREATE INDEX idx_valuation_pdf_org_created ON valuation_pdf (org_id, created_at);
CREATE INDEX idx_valuation_pdf_valuation ON valuation_pdf (org_id, valuation_id);
