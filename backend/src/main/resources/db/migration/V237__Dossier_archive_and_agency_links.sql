-- Archivage des dossiers, secrets chiffrés et liens vers le dossier dans la même agence.

-- « Supprimer » un dossier l'archive : il disparaît des écrans, rien n'est effacé.
ALTER TABLE dossier ADD COLUMN archived_at TIMESTAMP;
ALTER TABLE dossier ADD COLUMN archived_by VARCHAR(255);

-- Secret des webhooks sortants : chiffré, donc plus long que 255 caractères.
ALTER TABLE webhook_subscription ALTER COLUMN secret SET DATA TYPE TEXT;

-- La clé vérifie aussi l'agence. lead_activity n'a pas de colonne agence : inchangée.
ALTER TABLE activity DROP CONSTRAINT fk_activity_dossier;
ALTER TABLE activity ADD CONSTRAINT fk_activity_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE annonce_dossier_match DROP CONSTRAINT fk_adm_dossier;
ALTER TABLE annonce_dossier_match ADD CONSTRAINT fk_adm_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE appointment DROP CONSTRAINT fk_appointment_dossier;
ALTER TABLE appointment ADD CONSTRAINT fk_appointment_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE consentement DROP CONSTRAINT fk_consentement_dossier;
ALTER TABLE consentement ADD CONSTRAINT fk_consentement_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE consentement_event DROP CONSTRAINT fk_consentement_event_dossier;
ALTER TABLE consentement_event ADD CONSTRAINT fk_consentement_event_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE conversation_state DROP CONSTRAINT fk_conversation_state_dossier;
ALTER TABLE conversation_state ADD CONSTRAINT fk_conversation_state_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE document DROP CONSTRAINT fk_document_dossier;
ALTER TABLE document ADD CONSTRAINT fk_document_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE dossier_status_history DROP CONSTRAINT fk_dossier_status_history_dossier;
ALTER TABLE dossier_status_history ADD CONSTRAINT fk_dossier_status_history_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE lead_conversation DROP CONSTRAINT fk_lead_conversation_dossier;
ALTER TABLE lead_conversation ADD CONSTRAINT fk_lead_conversation_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE lead_score DROP CONSTRAINT fk_lead_score_dossier;
ALTER TABLE lead_score ADD CONSTRAINT fk_lead_score_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE message DROP CONSTRAINT fk_message_dossier;
ALTER TABLE message ADD CONSTRAINT fk_message_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE ml_prediction DROP CONSTRAINT fk_ml_prediction_dossier;
ALTER TABLE ml_prediction ADD CONSTRAINT fk_ml_prediction_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE notification DROP CONSTRAINT fk_notification_dossier;
ALTER TABLE notification ADD CONSTRAINT fk_notification_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE partie_prenante DROP CONSTRAINT fk_partie_prenante_dossier;
ALTER TABLE partie_prenante ADD CONSTRAINT fk_partie_prenante_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE signature_request DROP CONSTRAINT fk_signature_request_dossier;
ALTER TABLE signature_request ADD CONSTRAINT fk_signature_request_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE task DROP CONSTRAINT fk_task_dossier;
ALTER TABLE task ADD CONSTRAINT fk_task_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;
ALTER TABLE visit_proposal DROP CONSTRAINT fk_visit_proposal_dossier;
ALTER TABLE visit_proposal ADD CONSTRAINT fk_visit_proposal_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id) ON DELETE CASCADE;

-- Un effacement physique est refusé tant que ces lignes citent le dossier (avant : lien vidé).
ALTER TABLE outbound_message DROP CONSTRAINT fk_outbound_message_dossier;
ALTER TABLE outbound_message ADD CONSTRAINT fk_outbound_message_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id);
ALTER TABLE document_workflow DROP CONSTRAINT fk_document_workflow_dossier;
ALTER TABLE document_workflow ADD CONSTRAINT fk_document_workflow_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id);
ALTER TABLE lot_reservation DROP CONSTRAINT fk_reservation_dossier;
ALTER TABLE lot_reservation ADD CONSTRAINT fk_reservation_dossier FOREIGN KEY (org_id, dossier_id) REFERENCES dossier (org_id, id);
