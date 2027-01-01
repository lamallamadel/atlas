-- SF-03, décision D17 (EX-CRM-078) : le mandat de location suit son propre parcours après les
-- visites (candidature reçue, dossier complet, accord du bailleur, bail signé). Les mandats en
-- cours aux étapes du mandat de vente reçoivent l'étape qui les remplace :
--   Offre reçue     -> Candidature reçue
--   Négociation     -> Candidature reçue
--   Compromis signé -> Accord du bailleur
-- La reprise n'affirme ni « Dossier complet » ni « Bail signé », que personne n'a constatés.
--
-- Une agence qui a publié et activé son propre workflow pour ce type le garde : ses dossiers ne
-- sont pas touchés (EX-CRM-079).
--
-- Chaque dossier repris reçoit une ligne d'historique signée « reprise-parcours » : c'est le
-- journal de la reprise, et ce que lit le script de retour db/retour/U273__Rent_mandate_journey.sql.
-- Le statut général du dossier (colonne status) ne change pas.

INSERT INTO dossier_status_history
    (org_id, dossier_id, from_status, to_status, from_code, to_code, user_id, reason,
     transitioned_at, created_at)
SELECT d.org_id,
       d.id,
       d.status,
       d.status,
       d.status_code,
       CASE d.status_code
           WHEN 'CRM_COMPROMISE_SIGNED' THEN 'CRM_LANDLORD_APPROVED'
           ELSE 'CRM_APPLICATION_RECEIVED'
       END,
       'reprise-parcours',
       'Reprise : le mandat de location suit son propre parcours.',
       CURRENT_TIMESTAMP,
       CURRENT_TIMESTAMP
FROM dossier d
WHERE d.case_type = 'CRM_MANDATE_RENT'
  AND d.status_code IN ('CRM_OFFER_RECEIVED', 'CRM_NEGOTIATION', 'CRM_COMPROMISE_SIGNED')
  AND NOT EXISTS (SELECT 1
                  FROM workflow_definition w
                  WHERE w.org_id = d.org_id
                    AND w.case_type = 'CRM_MANDATE_RENT'
                    AND w.is_active = TRUE
                    AND w.is_published = TRUE);

UPDATE dossier
SET status_code = CASE status_code
                      WHEN 'CRM_COMPROMISE_SIGNED' THEN 'CRM_LANDLORD_APPROVED'
                      ELSE 'CRM_APPLICATION_RECEIVED'
                  END
WHERE case_type = 'CRM_MANDATE_RENT'
  AND status_code IN ('CRM_OFFER_RECEIVED', 'CRM_NEGOTIATION', 'CRM_COMPROMISE_SIGNED')
  AND NOT EXISTS (SELECT 1
                  FROM workflow_definition w
                  WHERE w.org_id = dossier.org_id
                    AND w.case_type = 'CRM_MANDATE_RENT'
                    AND w.is_active = TRUE
                    AND w.is_published = TRUE);
