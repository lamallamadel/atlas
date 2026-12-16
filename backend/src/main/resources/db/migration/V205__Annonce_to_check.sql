-- Annonces « à vérifier » : doublon ou risque de fraude signalé, pas encore validé par un manager.
ALTER TABLE annonce ADD COLUMN to_check BOOLEAN DEFAULT FALSE NOT NULL;

-- Les loyers étaient comparés aux prix de vente au m² : ces scores de fraude étaient faux.
-- Ils sont effacés ; l'analyse repart au prochain enregistrement de l'annonce.
UPDATE annonce SET fraud_score = NULL, fraud_statut = NULL, fraud_alertes = NULL
 WHERE type IN ('RENT', 'RENTAL', 'LEASE', 'SEASONAL');

UPDATE annonce SET to_check = TRUE
 WHERE status <> 'ARCHIVED'
   AND (fraud_statut IN ('SUSPECT', 'FRAUDULEUX')
        OR (duplicate_statut IS NOT NULL AND duplicate_of_id IS NOT NULL));

CREATE INDEX idx_annonce_org_to_check ON annonce (org_id, to_check);
