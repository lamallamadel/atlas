-- Parcours Playwright 60 : agence PARC-SUIVI, WhatsApp branché (numéro factice), un modèle approuvé,
-- deux acheteurs sans nouvelles depuis le 1er décembre 2026 qui acceptent le suivi de leur demande
-- sur WhatsApp. « Suivi des leads » allumé par le parcours, le passage des clients silencieux leur
-- propose un plan de suivi. Un client silencieux ne se crée pas par l'API : il faut trois jours
-- sans nouvelles. Deux dossiers : la reprise d'un parcours interrompu trouve encore un plan à écarter.
-- L'agence est créée à l'instant du démarrage : son essai court, elle n'est pas en lecture seule.
INSERT INTO organization (org_id, org_type, display_name, verified, created_at, updated_at)
VALUES ('PARC-SUIVI', 'AGENCY', 'Agence Parcours Suivi', FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO whatsapp_provider_config (org_id, api_key_encrypted, api_secret_encrypted, webhook_secret_encrypted,
    phone_number_id, business_account_id, display_phone_number, enabled, created_at, updated_at)
VALUES ('PARC-SUIVI', 'jeton-factice-suivi', 'secret-factice-suivi', 'verification-factice-suivi', 'pn-parcours-suivi', '320060',
    '+212 5 22 00 00 60', TRUE, TIMESTAMP '2026-11-01 00:00:00', TIMESTAMP '2026-11-01 00:00:00');

INSERT INTO whatsapp_template (org_id, name, title, source, language, category, status, created_at, updated_at)
VALUES ('PARC-SUIVI', 'parc_suivi_papiers', 'Papiers du dossier', 'AGENCY', 'fr', 'UTILITY', 'APPROVED',
    TIMESTAMP '2026-11-01 00:00:00', TIMESTAMP '2026-11-01 00:00:00');

INSERT INTO lead (org_id, name, email, phone, source, created_at, updated_at, created_by, updated_by)
VALUES ('PARC-SUIVI', 'Salma Parcours Suivi', NULL, '+212600000601', 'WEBSITE',
    TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00', 'parc-suivi-admin', 'parc-suivi-admin');
INSERT INTO dossier (org_id, lead_id, lead_source, status, case_type, status_code, created_at, updated_at, created_by, updated_by)
VALUES ('PARC-SUIVI', (SELECT MAX(id) FROM lead), 'WEBSITE', 'QUALIFIED', 'CRM_LEAD_BUY', 'CRM_QUALIFIED',
    TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00', 'parc-suivi-admin', 'parc-suivi-admin');

INSERT INTO lead (org_id, name, email, phone, source, created_at, updated_at, created_by, updated_by)
VALUES ('PARC-SUIVI', 'Karim Parcours Suivi', NULL, '+212600000602', 'WEBSITE',
    TIMESTAMP '2026-12-01 10:00:00', TIMESTAMP '2026-12-01 10:00:00', 'parc-suivi-admin', 'parc-suivi-admin');
INSERT INTO dossier (org_id, lead_id, lead_source, status, case_type, status_code, created_at, updated_at, created_by, updated_by)
VALUES ('PARC-SUIVI', (SELECT MAX(id) FROM lead), 'WEBSITE', 'QUALIFIED', 'CRM_LEAD_BUY', 'CRM_QUALIFIED',
    TIMESTAMP '2026-12-01 10:00:00', TIMESTAMP '2026-12-01 10:00:00', 'parc-suivi-admin', 'parc-suivi-admin');

INSERT INTO consentement (org_id, dossier_id, channel, consent_type, status, created_at, updated_at)
SELECT 'PARC-SUIVI', d.id, 'WHATSAPP', 'TRANSACTIONNEL', 'GRANTED', TIMESTAMP '2026-12-01 10:00:00', TIMESTAMP '2026-12-01 10:00:00'
FROM dossier d WHERE d.org_id = 'PARC-SUIVI';
