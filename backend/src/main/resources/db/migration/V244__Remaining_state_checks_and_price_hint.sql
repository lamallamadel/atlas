-- États des autres tables tenus par la base, comme ceux de V243 (défaut n° 9). Restent libres : les
-- états des workflows, définis par chaque agence, et message.status, que l'application n'écrit pas.
ALTER TABLE accounting_outbox ADD CONSTRAINT ck_accounting_outbox_status CHECK (status IN
    ('PENDING', 'IN_PROGRESS', 'SYNCED', 'FAILED', 'MANUAL_REVIEW', 'CANCELLED'));
ALTER TABLE ab_test_experiment ADD CONSTRAINT ck_ab_test_experiment_status CHECK (status IN
    ('RUNNING', 'STOPPED'));
ALTER TABLE agency_feedback ADD CONSTRAINT ck_agency_feedback_status CHECK (status IN
    ('ANSWERED', 'DISMISSED'));
ALTER TABLE agency_request ADD CONSTRAINT ck_agency_request_status CHECK (status IN
    ('PENDING', 'ACCEPTED', 'REJECTED'));
ALTER TABLE agency_subscription ADD CONSTRAINT ck_agency_subscription_status CHECK (status IN
    ('TRIAL', 'ACTIVE', 'CANCELLED', 'COMPLIMENTARY'));
ALTER TABLE annonce ADD CONSTRAINT ck_annonce_status CHECK (status IN
    ('DRAFT', 'PUBLISHED', 'SUSPENDED', 'ARCHIVED', 'ACTIVE', 'PAUSED'));
ALTER TABLE annonce ADD CONSTRAINT ck_annonce_moderation_status CHECK (moderation_status IN
    ('MOD_PENDING', 'MOD_APPROVED', 'MOD_REJECTED'));
ALTER TABLE annonce_dossier_match ADD CONSTRAINT ck_annonce_dossier_match_status CHECK (status IN
    ('NEW', 'SEEN', 'DISMISSED'));
ALTER TABLE annonce_media ADD CONSTRAINT ck_annonce_media_analysis_status CHECK (analysis_status IN
    ('PENDING', 'DONE', 'FAILED', 'REJECTED'));
ALTER TABLE annonce_report ADD CONSTRAINT ck_annonce_report_status CHECK (status IN
    ('OPEN', 'CLOSED'));
ALTER TABLE api_key ADD CONSTRAINT ck_api_key_status CHECK (status IN
    ('ACTIVE', 'REVOKED', 'EXPIRED'));
ALTER TABLE appointment_reminder_metrics ADD CONSTRAINT ck_appointment_reminder_metrics_status CHECK (status IN
    ('SENT', 'DELIVERED', 'FAILED'));
ALTER TABLE assistant_action ADD CONSTRAINT ck_assistant_action_status CHECK (status IN
    ('PROPOSEE', 'FAITE', 'ANNULEE'));
ALTER TABLE client_appointment_request ADD CONSTRAINT ck_client_appointment_request_status CHECK (status IN
    ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED'));
ALTER TABLE closing_condition ADD CONSTRAINT ck_closing_condition_status CHECK (status IN
    ('PENDING', 'MET', 'WAIVED', 'FAILED'));
ALTER TABLE consentement ADD CONSTRAINT ck_consentement_status CHECK (status IN
    ('GRANTED', 'DENIED', 'PENDING', 'REVOKED', 'EXPIRED'));
ALTER TABLE consentement_event ADD CONSTRAINT ck_consentement_event_old_status CHECK (old_status IN
    ('GRANTED', 'DENIED', 'PENDING', 'REVOKED', 'EXPIRED'));
ALTER TABLE consentement_event ADD CONSTRAINT ck_consentement_event_new_status CHECK (new_status IN
    ('GRANTED', 'DENIED', 'PENDING', 'REVOKED', 'EXPIRED'));
ALTER TABLE conversation_state ADD CONSTRAINT ck_conversation_state_state CHECK (state IN
    ('AWAITING_CONFIRMATION', 'CONFIRMED', 'RESCHEDULED', 'CANCELLED', 'EXPIRED'));
ALTER TABLE coop_contribution ADD CONSTRAINT ck_coop_contribution_status CHECK (status IN
    ('PENDING', 'PAID', 'OVERDUE', 'CANCELLED'));
ALTER TABLE coop_lot ADD CONSTRAINT ck_coop_lot_status CHECK (status IN
    ('AVAILABLE', 'RESERVED', 'SOLD'));
ALTER TABLE coop_member ADD CONSTRAINT ck_coop_member_status CHECK (status IN
    ('ACTIVE', 'INACTIVE', 'SUSPENDED', 'PENDING'));
ALTER TABLE coop_project ADD CONSTRAINT ck_coop_project_status CHECK (status IN
    ('PLANNING', 'IN_PROGRESS', 'COMPLETED', 'ON_HOLD', 'CANCELLED'));
ALTER TABLE data_export_request ADD CONSTRAINT ck_data_export_request_status CHECK (status IN
    ('pending', 'processing', 'completed', 'failed'));
ALTER TABLE document_workflow ADD CONSTRAINT ck_document_workflow_status CHECK (status IN
    ('DRAFT', 'ACTIVE', 'PAUSED', 'COMPLETED', 'CANCELLED', 'FAILED'));
ALTER TABLE import_job ADD CONSTRAINT ck_import_job_status CHECK (status IN
    ('IN_PROGRESS', 'COMPLETED', 'FAILED'));
ALTER TABLE integration_connection ADD CONSTRAINT ck_integration_connection_status CHECK (status IN
    ('CONNECTEE', 'INCOMPLETE', 'EN_ERREUR', 'A_RECONNECTER', 'DECONNECTEE', 'SUSPENDUE'));
ALTER TABLE integration_connection ADD CONSTRAINT ck_integration_connection_status_before_suspension CHECK (status_before_suspension IN
    ('CONNECTEE', 'INCOMPLETE', 'EN_ERREUR', 'A_RECONNECTER', 'DECONNECTEE', 'SUSPENDUE'));
ALTER TABLE lot_reservation ADD CONSTRAINT ck_lot_reservation_status CHECK (status IN
    ('PENDING', 'CONFIRMED', 'CANCELLED'));
ALTER TABLE oauth_app ADD CONSTRAINT ck_oauth_app_status CHECK (status IN
    ('ACTIVE', 'DELETED'));
ALTER TABLE organization ADD CONSTRAINT ck_organization_verification_status CHECK (verification_status IN
    ('PENDING', 'REJECTED'));
ALTER TABLE outbound_attempt ADD CONSTRAINT ck_outbound_attempt_status CHECK (status IN
    ('TRYING', 'SUCCESS', 'FAILED'));
ALTER TABLE outbound_message ADD CONSTRAINT ck_outbound_message_status CHECK (status IN
    ('QUEUED', 'SENDING', 'SENT', 'DELIVERED', 'FAILED', 'CANCELLED', 'THROTTLED'));
ALTER TABLE portal_alert ADD CONSTRAINT ck_portal_alert_status CHECK (status IN
    ('ACTIVE', 'STOPPED'));
ALTER TABLE program_lot ADD CONSTRAINT ck_program_lot_status CHECK (status IN
    ('AVAILABLE', 'RESERVED', 'SOLD'));
ALTER TABLE property ADD CONSTRAINT ck_property_verification_status CHECK (verification_status IN
    ('NONE', 'PENDING', 'VERIFIED', 'REJECTED'));
ALTER TABLE real_estate_program ADD CONSTRAINT ck_real_estate_program_status CHECK (status IN
    ('DRAFT', 'ACTIVE', 'COMPLETED', 'CANCELLED'));
ALTER TABLE referral_attribution ADD CONSTRAINT ck_referral_attribution_status CHECK (status IN
    ('EN_ATTENTE', 'QUALIFIEE', 'REJETEE', 'ANNULEE'));
ALTER TABLE referral_partner ADD CONSTRAINT ck_referral_partner_status CHECK (status IN
    ('CANDIDAT', 'ACTIF', 'SUSPENDU', 'CLOS', 'REFUSE'));
ALTER TABLE referral_partner ADD CONSTRAINT ck_referral_partner_legal_status CHECK (legal_status IN
    ('SOCIETE', 'AUTO_ENTREPRENEUR', 'PARTICULIER'));
ALTER TABLE referral_payout ADD CONSTRAINT ck_referral_payout_status CHECK (status IN
    ('PREPARE', 'VERSE'));
ALTER TABLE referral_reward ADD CONSTRAINT ck_referral_reward_status CHECK (status IN
    ('EN_ATTENTE', 'ACQUISE', 'VERSEE', 'REPRISE'));
ALTER TABLE scheduled_report ADD CONSTRAINT ck_scheduled_report_last_status CHECK (last_status IN
    ('SUCCESS', 'FAILED'));
ALTER TABLE status_change_request ADD CONSTRAINT ck_status_change_request_status CHECK (status IN
    ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'EXPIRED'));
ALTER TABLE tenant_provisioning ADD CONSTRAINT ck_tenant_provisioning_status CHECK (status IN
    ('pending', 'in_progress', 'completed', 'failed'));
ALTER TABLE visit_booking ADD CONSTRAINT ck_visit_booking_status CHECK (status IN
    ('BOOKED', 'CANCELLED'));
ALTER TABLE visit_proposal ADD CONSTRAINT ck_visit_proposal_status CHECK (status IN
    ('PROPOSED', 'ACCEPTED', 'CANCELLED'));
ALTER TABLE voice_call ADD CONSTRAINT ck_voice_call_status CHECK (status IN
    ('RINGING_AGENT', 'CONNECTING', 'ENDED', 'AGENT_UNREACHED', 'FAILED'));
ALTER TABLE webhook_delivery ADD CONSTRAINT ck_webhook_delivery_status CHECK (status IN
    ('PENDING', 'SUCCESS', 'FAILED', 'RETRY'));
ALTER TABLE webhook_subscription ADD CONSTRAINT ck_webhook_subscription_status CHECK (status IN
    ('ACTIVE', 'PAUSED', 'DISABLED'));
ALTER TABLE whatsapp_template ADD CONSTRAINT ck_whatsapp_template_status CHECK (status IN
    ('ACTIVE', 'INACTIVE', 'PENDING', 'APPROVED', 'REJECTED', 'PAUSED', 'DRAFT'));
ALTER TABLE white_label_config ADD CONSTRAINT ck_white_label_config_ssl_certificate_status CHECK (ssl_certificate_status IN
    ('pending', 'active', 'expired', 'failed'));
ALTER TABLE workflow_simulation ADD CONSTRAINT ck_workflow_simulation_status CHECK (status IN
    ('RUNNING', 'COMPLETED', 'FAILED'));
ALTER TABLE workflow_step ADD CONSTRAINT ck_workflow_step_status CHECK (status IN
    ('PENDING', 'IN_PROGRESS', 'APPROVED', 'REJECTED', 'SKIPPED', 'COMPLETED'));

-- Suggestion de prix de la nuit : l'agent l'accepte ou l'ignore, Atlas ne change plus un prix seul.
ALTER TABLE annonce_analysis ADD COLUMN price_hint VARCHAR(8);
ALTER TABLE annonce_analysis ADD COLUMN price_hint_answered_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE annonce_analysis ADD CONSTRAINT ck_annonce_analysis_price_hint CHECK (price_hint IN ('UP', 'DOWN'));
