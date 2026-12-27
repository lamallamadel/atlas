-- Défauts de la cartographie : type de dossier obligatoire, vrais liens vers le dossier, rôle écrit
-- une seule fois, coordonnées lues sur la fiche de la personne.

-- 1. Type de dossier obligatoire.
UPDATE dossier SET case_type = 'CRM_LEAD_RENT'
WHERE (case_type IS NULL OR TRIM(case_type) = '')
  AND annonce_id IN (SELECT a.id FROM annonce a WHERE a.type IN ('RENT', 'RENTAL', 'LEASE', 'SEASONAL'));
UPDATE dossier SET case_type = 'CRM_LEAD_BUY' WHERE case_type IS NULL OR TRIM(case_type) = '';
ALTER TABLE dossier ALTER COLUMN case_type SET NOT NULL;

-- 2. Rôle d'un contact dans une affaire : partie_prenante seule. contact_opportunity garde la
-- personne principale (première ligne de l'affaire) et les propriétaires du bien.
INSERT INTO partie_prenante (org_id, dossier_id, contact_id, role, started_at, created_at, updated_at, created_by, updated_by)
SELECT co.org_id, d.id, co.contact_id, co.role, co.created_at, co.created_at, co.updated_at, co.created_by, co.updated_by
FROM contact_opportunity co
JOIN dossier d ON d.opportunity_id = co.opportunity_id
JOIN contact c ON c.id = co.contact_id AND c.confidential = FALSE
WHERE co.property_owner_id IS NULL
  AND co.id <> (SELECT MIN(f.id) FROM contact_opportunity f WHERE f.opportunity_id = co.opportunity_id)
  AND NOT EXISTS (
      SELECT 1 FROM partie_prenante p
      WHERE p.dossier_id = d.id AND p.contact_id = co.contact_id AND p.role = co.role AND p.ended_at IS NULL);

UPDATE contact_opportunity SET property_owner_id = (
    SELECT MIN(o.property_owner_id) FROM contact_opportunity o
    WHERE o.opportunity_id = contact_opportunity.opportunity_id AND o.contact_id = contact_opportunity.contact_id)
WHERE property_owner_id IS NULL;

DELETE FROM contact_opportunity
WHERE id NOT IN (SELECT m.id FROM (SELECT MIN(f.id) AS id FROM contact_opportunity f GROUP BY f.opportunity_id) m)
  AND (property_owner_id IS NULL
       OR id NOT IN (SELECT k.id FROM (SELECT MIN(g.id) AS id FROM contact_opportunity g GROUP BY g.opportunity_id, g.contact_id) k));

ALTER TABLE contact_opportunity DROP CONSTRAINT uk_contact_opportunity;
ALTER TABLE contact_opportunity DROP COLUMN role;
ALTER TABLE contact_opportunity ADD CONSTRAINT uk_contact_opportunity UNIQUE (opportunity_id, contact_id);

-- 3. Coordonnées recopiées : la fiche de la personne (ou l'agence parrainée) les porte déjà.
ALTER TABLE client_auth_token DROP COLUMN client_email;
ALTER TABLE client_auth_token DROP COLUMN client_phone;
DROP INDEX IF EXISTS idx_visit_booking_phone;
ALTER TABLE visit_booking DROP COLUMN phone;
ALTER TABLE referral_attribution DROP COLUMN lead_name;
ALTER TABLE referral_attribution DROP COLUMN lead_email;
ALTER TABLE referral_attribution DROP COLUMN lead_phone;

-- 4. Liens vers le dossier. La clé (org_id, dossier_id) refuse aussi un lien entre deux agences.
-- Données de travail : elles partent avec le dossier.
ALTER TABLE assistant_action ADD CONSTRAINT fk_assistant_action_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE client_appointment_request ADD CONSTRAINT fk_client_appointment_request_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE client_auth_token ADD CONSTRAINT fk_client_auth_token_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE client_satisfaction_survey ADD CONSTRAINT fk_client_satisfaction_survey_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE client_secure_message ADD CONSTRAINT fk_client_secure_message_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE closing_condition ADD CONSTRAINT fk_closing_condition_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE compromis_clause ADD CONSTRAINT fk_compromis_clause_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE consent_request ADD CONSTRAINT fk_consent_request_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE dossier_outcome ADD CONSTRAINT fk_dossier_outcome_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE next_action_signal ADD CONSTRAINT fk_next_action_signal_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE scheduled_workflow_action ADD CONSTRAINT fk_scheduled_workflow_action_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE status_change_request ADD CONSTRAINT fk_status_change_request_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE visit_booking ADD CONSTRAINT fk_visit_booking_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE voice_call ADD CONSTRAINT fk_voice_call_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE workflow_transition ADD CONSTRAINT fk_workflow_transition_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;

-- Preuves : elles bloquent la suppression du dossier.
ALTER TABLE fee_invoice_request ADD CONSTRAINT fk_fee_invoice_request_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id);
ALTER TABLE fee_invoice_line ADD CONSTRAINT fk_fee_invoice_line_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id);
ALTER TABLE fee_payment ADD CONSTRAINT fk_fee_payment_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id);
ALTER TABLE mandate ADD CONSTRAINT fk_mandate_dossier FOREIGN KEY (agency_org_id, dossier_id) REFERENCES dossier (org_id, id);
ALTER TABLE referral_attribution ADD CONSTRAINT fk_referral_attribution_dossier FOREIGN KEY (dossier_id) REFERENCES dossier (id);
