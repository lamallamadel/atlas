-- SF-33, lot 4.3, deuxième demande (EX-AGT-091, 092, 093, 095 ; T-AGT-07) : une agence estime le
-- bien d'une demande de mandat d'un particulier, avant toute annonce.
-- subject_kind dit sur quoi porte l'estimation : ANNONCE (une annonce de l'agence) ou
-- MANDATE_REQUEST (le bien d'une demande de mandat). Une estimation d'annonce a son annonce et
-- pas de demande ; une estimation de demande n'a pas d'annonce.
-- mandate_request_id est un simple identifiant, sans clé étrangère : la demande appartient au
-- particulier, pas à l'agence. Il est vidé quand la demande disparaît (compte du particulier
-- supprimé) ; l'agence garde alors son estimation, sans lien vers la demande (EX-AGT-095).
-- L'estimation ne garde du particulier que le bien confirmé : ni nom, ni coordonnées, ni titre
-- foncier.
ALTER TABLE valuation ALTER COLUMN annonce_id DROP NOT NULL;
ALTER TABLE valuation ADD COLUMN subject_kind VARCHAR(20) DEFAULT 'ANNONCE' NOT NULL;
ALTER TABLE valuation ADD COLUMN mandate_request_id BIGINT;
ALTER TABLE valuation ADD CONSTRAINT ck_valuation_subject CHECK (
    (subject_kind = 'ANNONCE' AND annonce_id IS NOT NULL AND mandate_request_id IS NULL)
    OR (subject_kind = 'MANDATE_REQUEST' AND annonce_id IS NULL));

CREATE INDEX idx_valuation_mandate_request
    ON valuation (org_id, mandate_request_id, created_at);

-- La proposition dit si sa fourchette vient du calcul : les deux montants sont alors ceux d'une
-- estimation que l'agence a gardée pour cette demande. Le particulier lit la mention « Calculé
-- sur des prix affichés, pas sur des prix de vente. » dans ce cas seulement (EX-AGT-093).
ALTER TABLE mandate_proposal ADD COLUMN estimate_from_valuation BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE mandate_proposal ADD CONSTRAINT ck_mandate_proposal_estimate_source CHECK (
    estimate_from_valuation = FALSE
    OR (estimate_min IS NOT NULL AND estimate_max IS NOT NULL));
