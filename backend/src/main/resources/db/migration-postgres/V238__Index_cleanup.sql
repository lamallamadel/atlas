-- PostgreSQL seulement : H2 crée lui-même l'index de chaque clé étrangère.

-- Copies exactes d'un autre index de la même table.
DROP INDEX IF EXISTS idx_api_key_key_hash;
DROP INDEX IF EXISTS idx_client_auth_token_token;
DROP INDEX IF EXISTS idx_coop_member_member_number;
DROP INDEX IF EXISTS idx_annonce_org_id_status;
DROP INDEX IF EXISTS idx_dossier_org_id_status;
DROP INDEX IF EXISTS idx_lead_score_dossier_id;
DROP INDEX IF EXISTS idx_outbound_attempt_next_retry;
DROP INDEX IF EXISTS idx_outbound_message_status_attempts;
DROP INDEX IF EXISTS idx_whatsapp_rate_limit_reset;
DROP INDEX IF EXISTS idx_custom_domain_domain;
DROP INDEX IF EXISTS idx_organization_settings_org_id;
DROP INDEX IF EXISTS idx_rate_limit_tier_org_id;
DROP INDEX IF EXISTS idx_session_org_phone;
DROP INDEX IF EXISTS idx_sms_provider_config_org_id;
DROP INDEX IF EXISTS idx_sms_rate_limit_org_id;
DROP INDEX IF EXISTS idx_stripe_subscription_customer;
DROP INDEX IF EXISTS idx_stripe_subscription_org_id;
DROP INDEX IF EXISTS idx_system_config_key;
DROP INDEX IF EXISTS idx_user_preferences_user_org;
DROP INDEX IF EXISTS idx_user_preferences_v2_user_id;
DROP INDEX IF EXISTS idx_whatsapp_provider_config_org_id;
DROP INDEX IF EXISTS idx_white_label_org_id;
DROP INDEX IF EXISTS idx_workflow_state_code;
DROP INDEX IF EXISTS ux_referential_org_category_code;
DROP INDEX IF EXISTS idx_template_version_number;

-- Clés étrangères sans index.
CREATE INDEX IF NOT EXISTS idx_fk_accounting_connection_integration_connection_id ON accounting_connection (integration_connection_id);
CREATE INDEX IF NOT EXISTS idx_fk_accounting_outbox_depends_on_id ON accounting_outbox (depends_on_id);
CREATE INDEX IF NOT EXISTS idx_fk_accounting_recon_finding_connection_id ON accounting_recon_finding (connection_id);
CREATE INDEX IF NOT EXISTS idx_fk_api_idempotency_api_key_id ON api_idempotency (api_key_id);
CREATE INDEX IF NOT EXISTS idx_fk_assistant_action_message_id ON assistant_action (message_id);
CREATE INDEX IF NOT EXISTS idx_fk_assistant_schedule_run_conversation_id ON assistant_schedule_run (conversation_id);
CREATE INDEX IF NOT EXISTS idx_fk_assistant_whatsapp_event_conversation_id ON assistant_whatsapp_event (conversation_id);
CREATE INDEX IF NOT EXISTS idx_fk_calendar_busy_block_connection_id ON calendar_busy_block (connection_id);
CREATE INDEX IF NOT EXISTS idx_fk_consentement_dossier_id ON consentement (dossier_id);
CREATE INDEX IF NOT EXISTS idx_fk_consentement_partie_prenante_id ON consentement (partie_prenante_id);
CREATE INDEX IF NOT EXISTS idx_fk_contact_opportunity_property_owner_id ON contact_opportunity (property_owner_id);
CREATE INDEX IF NOT EXISTS idx_fk_document_workflow_dossier_id ON document_workflow (dossier_id);
CREATE INDEX IF NOT EXISTS idx_fk_document_workflow_template_id ON document_workflow (template_id);
CREATE INDEX IF NOT EXISTS idx_fk_dossier_workflow_definition_id ON dossier (workflow_definition_id);
CREATE INDEX IF NOT EXISTS idx_fk_fee_invoice_request_billing_party_id ON fee_invoice_request (billing_party_id);
CREATE INDEX IF NOT EXISTS idx_fk_lead_conversation_link_conversation_id ON lead_conversation_link (conversation_id);
CREATE INDEX IF NOT EXISTS idx_fk_mandate_request_property_id ON mandate_request (property_id);
CREATE INDEX IF NOT EXISTS idx_fk_opportunity_property_id ON opportunity (property_id);
CREATE INDEX IF NOT EXISTS idx_fk_referral_attribution_code_id ON referral_attribution (code_id);
CREATE INDEX IF NOT EXISTS idx_fk_signature_request_signed_document_id ON signature_request (signed_document_id);
CREATE INDEX IF NOT EXISTS idx_fk_signature_request_template_id ON signature_request (template_id);
CREATE INDEX IF NOT EXISTS idx_fk_workflow_definition_parent_version_id ON workflow_definition (parent_version_id);
CREATE INDEX IF NOT EXISTS idx_fk_fee_invoice_line_dossier_id ON fee_invoice_line (dossier_id);
CREATE INDEX IF NOT EXISTS idx_fk_fee_payment_dossier_id ON fee_payment (dossier_id);
CREATE INDEX IF NOT EXISTS idx_fk_scheduled_workflow_action_dossier_id ON scheduled_workflow_action (dossier_id);

-- Dossiers archivés, exclus de presque toutes les lectures.
CREATE INDEX IF NOT EXISTS idx_dossier_archived ON dossier (id) WHERE archived_at IS NOT NULL;
