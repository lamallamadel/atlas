-- Retour de V273 (SF-03, EX-CRM-078) : à lancer à la main, avant de redéployer la version
-- précédente du backend. Ce dossier n'est pas lu par Flyway.
--
-- Chaque mandat de location repris retrouve l'étape qu'il avait, lue dans la ligne d'historique
-- que la reprise a écrite. Un dossier qui a bougé depuis n'est pas touché : il est listé par la
-- requête de contrôle en fin de script, à traiter à la main.

UPDATE dossier
SET status_code = (SELECT h.from_code
                   FROM dossier_status_history h
                   WHERE h.id = (SELECT MAX(h2.id)
                                 FROM dossier_status_history h2
                                 WHERE h2.dossier_id = dossier.id
                                   AND h2.user_id = 'reprise-parcours'))
WHERE case_type = 'CRM_MANDATE_RENT'
  AND EXISTS (SELECT 1
              FROM dossier_status_history h
              WHERE h.dossier_id = dossier.id
                AND h.user_id = 'reprise-parcours'
                AND h.to_code = dossier.status_code
                AND h.id = (SELECT MAX(h2.id)
                            FROM dossier_status_history h2
                            WHERE h2.dossier_id = dossier.id));

DELETE FROM dossier_status_history
WHERE user_id = 'reprise-parcours'
  AND EXISTS (SELECT 1
              FROM dossier d
              WHERE d.id = dossier_status_history.dossier_id
                AND d.status_code = dossier_status_history.from_code);

-- Contrôle : mandats de location encore à une étape du nouveau parcours (repris puis déplacés,
-- ou créés depuis). L'ancienne version ne sait pas les faire avancer.
SELECT d.id, d.org_id, d.status_code
FROM dossier d
WHERE d.case_type = 'CRM_MANDATE_RENT'
  AND d.status_code IN ('CRM_APPLICATION_RECEIVED', 'CRM_APPLICATION_COMPLETE',
                        'CRM_LANDLORD_APPROVED', 'CRM_LEASE_SIGNED');
