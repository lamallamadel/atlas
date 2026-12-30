-- Modèles WhatsApp refaits (SF-09) : un modèle porte son titre lisible, la liste de ses parties
-- variables (codes, dans l'ordre de {{1}}, {{2}}…) et le texte en cours de modification.

-- La ligne partagée « default » ne servait à aucune agence : Meta n'a jamais approuvé ce modèle, et
-- ses variables ({{clientName}}…) ne sont pas celles que Meta remplit.
DELETE FROM template_variable WHERE template_id IN (SELECT id FROM whatsapp_template WHERE org_id = 'default');
DELETE FROM whatsapp_template WHERE org_id = 'default';

ALTER TABLE whatsapp_template ADD COLUMN title VARCHAR(120);
ALTER TABLE whatsapp_template ADD COLUMN source VARCHAR(20) DEFAULT 'AGENCY' NOT NULL;
ALTER TABLE whatsapp_template ADD COLUMN variables ${json_type};
ALTER TABLE whatsapp_template ADD COLUMN draft ${json_type};
ALTER TABLE whatsapp_template ADD COLUMN submitted_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE whatsapp_template ADD COLUMN checked_at TIMESTAMP WITH TIME ZONE;

-- « (arabe) » : la langue a sa colonne, les deux versions d'un modèle portent le même titre.
UPDATE whatsapp_template SET title =
    SUBSTRING(REPLACE(COALESCE(NULLIF(TRIM(description), ''), name), ' (arabe)', ''), 1, 120);
ALTER TABLE whatsapp_template ALTER COLUMN title SET NOT NULL;
UPDATE whatsapp_template SET source = 'ATLAS' WHERE name IN
    ('lead_acknowledgement', 'visit_booking_confirmation', 'closing_condition_reminder', 'atlas_ia_page',
     'client_follow_up', 'property_suggestion', 'visit_feedback');

-- L'identifiant du modèle chez Meta est celui rendu à l'envoi : une seule colonne suffit.
-- « MOCK_… » était un envoi inventé, faute de compte Meta : ces modèles ne sont jamais partis.
UPDATE whatsapp_template SET whatsapp_template_id = meta_submission_id
    WHERE whatsapp_template_id IS NULL AND meta_submission_id IS NOT NULL AND meta_submission_id NOT LIKE 'MOCK%';
UPDATE whatsapp_template SET whatsapp_template_id = NULL WHERE whatsapp_template_id LIKE 'MOCK%';

ALTER TABLE whatsapp_template DROP CONSTRAINT ck_whatsapp_template_status;
UPDATE whatsapp_template SET status = 'APPROVED' WHERE status = 'ACTIVE' AND whatsapp_template_id IS NOT NULL;
UPDATE whatsapp_template SET status = 'DRAFT' WHERE status = 'ACTIVE'
    OR (status IN ('PENDING', 'APPROVED', 'PAUSED', 'INACTIVE') AND whatsapp_template_id IS NULL);
ALTER TABLE whatsapp_template ADD CONSTRAINT ck_whatsapp_template_status CHECK (status IN
    ('DRAFT', 'PENDING', 'APPROVED', 'REJECTED', 'PAUSED', 'INACTIVE'));

-- Catégories de Meta : « transactionnel » n'en est pas une.
UPDATE whatsapp_template SET category = 'UTILITY' WHERE category NOT IN ('MARKETING', 'UTILITY', 'AUTHENTICATION');
ALTER TABLE whatsapp_template ADD CONSTRAINT ck_whatsapp_template_category CHECK (category IN
    ('MARKETING', 'UTILITY', 'AUTHENTICATION'));
ALTER TABLE whatsapp_template ADD CONSTRAINT ck_whatsapp_template_source CHECK (source IN ('ATLAS', 'AGENCY'));

DROP INDEX IF EXISTS idx_whatsapp_template_current_version;
DROP INDEX IF EXISTS idx_whatsapp_template_meta_submission;
ALTER TABLE whatsapp_template DROP COLUMN current_version;
ALTER TABLE whatsapp_template DROP COLUMN meta_submission_id;
ALTER TABLE whatsapp_template DROP COLUMN description;

-- Versions jamais utilisées, et variables à noms libres qu'aucun envoi ne savait remplir.
DROP TABLE whatsapp_template_version;
DROP TABLE template_variable;
