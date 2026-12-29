# Dictionnaire des tables (généré)

- Type : référence générée, ne pas modifier à la main
- Source de vérité : les migrations Flyway ; schéma réel : `\d+ <table>` dans psql
- Généré par : `python3 scripts/docs/generer_dictionnaire_donnees.py`

184 migrations lues, 174 tables présentes, 11 supprimées depuis.

Lecture approchée : une colonne ajoutée par une instruction inhabituelle peut manquer. La colonne `org_id` signale une table cloisonnée par agence.

| Table | Créée | Modifiée | Agence (`org_id`) | Colonnes |
|---|---|---|---|---|
| `ab_test_experiment` | V119 | V123 | oui | id, org_id, experiment_name, description, control_method, treatment_method, traffic_split, status, started_at, ended_at, control_metrics, treatment_metrics, winner, confidence_level, created_at, updated_at, created_by, updated_by |
| `account` | V225 | — | oui | id, org_id, customer_id, opportunity_id, property_id, kind, status, opened_at, closed_at, close_reason, created_at, updated_at, created_by, updated_by |
| `accounting_connection` | V213 | V215 | oui | id, org_id, integration_connection_id, provider, transport, base_url, database_name, login, remote_user_id, server_version, company_id, company_name, company_vat, company_registry, key_expires_on, lock_date, tax_lock_date, setup_json, setup_read_at, created_at, updated_at, created_by, updated_by, key_warned_days |
| `accounting_external_ref` | V214 | — | oui | id, org_id, connection_id, object_type, object_id, atlas_ref, remote_id, created_at, updated_at, created_by, updated_by |
| `accounting_fee_mapping` | V213 | — | oui | id, org_id, connection_id, fee_kind, remote_id, remote_label, cgnc_account, created_at, updated_at, created_by, updated_by |
| `accounting_journal_mapping` | V213 | — | oui | id, org_id, connection_id, journal_usage, remote_id, remote_label, cgnc_account, created_at, updated_at, created_by, updated_by |
| `accounting_outbox` | V214 | — | oui | id, org_id, connection_id, operation, subject_id, idempotency_key, depends_on_id, status, attempts, next_attempt_at, last_error_code, last_error_message, synced_at, created_at, updated_at, created_by, updated_by |
| `accounting_recon_finding` | V215 | — | oui | id, org_id, connection_id, request_id, kind, atlas_value, remote_value, message, detected_at, resolved_at, resolved_by, resolution, created_at, updated_at, created_by, updated_by |
| `accounting_sync_log` | V214 | — | oui | id, org_id, outbox_id, operation, outcome, message, purged_at, created_at, updated_at, created_by, updated_by |
| `accounting_tax_mapping` | V213 | — | oui | id, org_id, connection_id, tva_rate, valid_from, remote_id, remote_label, cgnc_account, created_at, updated_at, created_by, updated_by |
| `activity` | V9 | V30, V110 | oui | id, org_id, type, content, dossier_id, visibility, created_at, updated_at, created_by, updated_by, metadata, region |
| `agency_feedback` | V191 | — | oui | id, org_id, user_id, status, rating, comment, publication_consent, consent_text, consent_at, dismissed_until, answered_at, created_at, updated_at |
| `agency_invoice` | V180 | — | oui | id, org_id, number, status, plan, billing_period, extra_users, period_start, period_end, amount_ht_cents, tva_cents, amount_ttc_cents, payment_method, issued_at, due_at, paid_at, payment_reference, stripe_invoice_id, customer_name, customer_address, customer_ice, lines_json, created_at, updated_at |
| `agency_invoice_counter` | V180 | — |  | invoice_year, last_value |
| `agency_profile` | V167 | — | oui | id, org_id, display_name, description, languages, property_types, transactions, created_at, updated_at, created_by, updated_by |
| `agency_request` | V203 | — | oui | id, agency_name, city, first_name, last_name, email, phone, team_size, message, consent_text, consent_at, status, decision_note, decided_at, decided_by, org_id, created_at |
| `agency_review` | V168 | — |  | id, mandate_id, owner_org_id, agency_org_id, rating, comment, created_at |
| `agency_subscription` | V180 | V196 | oui | id, org_id, status, plan, billing_period, extra_users, payment_method, trial_ends_at, paid_until, cancel_at_period_end, stripe_customer_id, stripe_subscription_id, last_notice, created_at, updated_at, founder_until |
| `agency_zone` | V167 | — | oui | id, org_id, city, district, created_at, updated_at, created_by, updated_by |
| `analytics_metric` | V117 | — | oui | id, org_id, metric_type, category, metric_date, metric_value, count_value, dimensions, metadata, created_at |
| `annonce` | V1 | V195, V204, V205, V241 … | oui | id, org_id, title, description, category, city, price, currency, status, created_at, updated_at, created_by, updated_by, photos_json, rules_json, type, address, surface, meta_json, region, virtual_tour_url, property_id, publisher_kind, moderation_status, moderation_note, moderated_by, moderated_at, mandate_id, rooms, bedrooms, bathrooms, floor, total_floors, year_built, furnished, property_condition, land_surface, features_json, latitude, longitude, location_precision, district, video_url, features_index, platform_held_at, platform_hold_message |
| `annonce_analysis` | V241 | — |  | annonce_id, ai_score, ai_score_details, fraud_score, fraud_statut, fraud_alertes, duplicate_of_id, duplicate_similarity, duplicate_statut, ai_vision_result, ai_vision_updated_at, to_check |
| `annonce_dossier_match` | V152 | V153, V154, V155 | oui | id, org_id, annonce_id, dossier_id, score, reasons, alerts, status, notified_at, created_at, updated_at, created_by, updated_by, pitched_at, pitch_channel, pitch_message_id, reply_intent, reply_excerpt, reply_at, reply_message_id, proposed_start, proposed_end, visit_appointment_id, follow_up_kind, follow_up_notified_at, follow_up_done_at |
| `annonce_media` | V150 | — | oui | id, org_id, annonce_id, media_type, source, storage_path, external_url, file_name, content_type, file_size, position, analysis_status, analysis, analysis_engine, analysis_error, analyzed_at, created_at, updated_at, created_by, updated_by |
| `annonce_report` | V159 | V204 | oui | id, org_id, annonce_id, reason_code, comment, reporter_email, ip_address, user_agent, status, resolution, resolution_comment, closed_by, closed_at, created_at, closed_by_platform |
| `api_idempotency` | V218 | — | oui | id, org_id, api_key_id, idempotency_key, request_hash, response_status, response_body, expires_at, created_at, updated_at, created_by, updated_by |
| `api_key` | V118 | V218 | oui | id, org_id, name, key_hash, key_prefix, status, tier, description, scopes, last_used_at, expires_at, created_at, updated_at, created_by, updated_by, requests_per_minute |
| `api_usage` | V118 | V189, V219 | oui | id, org_id, api_key_id, usage_date, endpoint, request_count, success_count, error_count, avg_response_time_ms, created_at, updated_at, created_by, updated_by, rate_limited_count, oauth_app_id |
| `appointment` | V4 | V132, V134, V142 | oui | id, org_id, dossier_id, start_time, end_time, location, assigned_to, notes, status, created_at, updated_at, created_by, updated_by, reminder_sent, reminder_channels, template_code, reminder_strategy |
| `appointment_reminder_metrics` | V136 | V142, V145 | oui | id, org_id, appointment_id, channel, template_code, agent_id, status, sent_at, delivered_at, read_at, failed_reason, no_show_occurred, created_at, updated_at, reminder_strategy, no_show_probability, created_by, updated_by |
| `assistant_action` | V216 | — | oui | id, org_id, conversation_id, message_id, user_id, kind, dossier_id, payload, summary, status, outcome, link, created_at, updated_at, created_by, updated_by |
| `assistant_conversation` | V210 | — | oui | id, org_id, user_id, title, created_at, updated_at, created_by, updated_by |
| `assistant_message` | V210 | V220 | oui | id, org_id, conversation_id, role, content, tools, created_at, updated_at, created_by, updated_by, attachments |
| `assistant_schedule` | V217 | V221 | oui | id, org_id, user_id, user_name, user_email, kind, enabled, email_enabled, last_run_at, created_at, updated_at, created_by, updated_by, whatsapp_enabled |
| `assistant_schedule_run` | V217 | — | oui | id, org_id, schedule_id, run_key, conversation_id, created_at, updated_at, created_by, updated_by |
| `assistant_whatsapp_event` | V221 | — | oui | id, org_id, user_id, kind, provider_message_id, conversation_id, created_at, updated_at, created_by, updated_by |
| `assistant_whatsapp_link` | V221 | — | oui | id, org_id, user_id, user_name, agency_role, phone, code_hash, code_expires_at, verified_at, created_at, updated_at, created_by, updated_by |
| `audit_event` | V1 | V2, V110 | oui | id, org_id, entity_type, entity_id, action, user_id, changes, created_at, updated_at, created_by, updated_by, diff_json, region |
| `bien_proprietaire` | V228 | — |  | id, property_id, owner_org_id, share_percent, started_on, ended_on, created_at, created_by |
| `billing_party` | V211 | — | oui | id, org_id, kind, legal_name, address_line, city, country, ice, tax_id, rc_number, rc_court, email, phone, created_at, updated_at, created_by, updated_by |
| `calendar_busy_block` | V186 | V208, V240 | oui | id, org_id, user_id, start_at, end_at, created_at, updated_at, created_by, updated_by, integration_connection_id |
| `calendar_event_link` | V186 | V208, V240, V260 | oui | id, org_id, appointment_id, meeting_id, external_id, content_hash, created_at, updated_at, created_by, updated_by, integration_connection_id |
| `campaign` | V225 | — | oui | id, org_id, name, starts_on, ends_on, created_at, updated_at, created_by, updated_by |
| `campaign_contact` | V225 | — | oui | id, org_id, campaign_id, contact_id, created_at, updated_at, created_by, updated_by |
| `client_appointment_request` | V115 | V181 | oui | id, org_id, dossier_id, proposed_start_time, proposed_end_time, preferred_location, notes, status, agent_response, appointment_id, responded_at, responded_by, created_at, task_id |
| `client_auth_token` | V115 | V181, V227, V229, V236 | oui | id, token, org_id, dossier_id, expires_at, used_at, created_at, revoked_at, last_used_at, channel, created_by, token_encrypted, contact_id, co_holder |
| `client_satisfaction_survey` | V115 | — | oui | id, org_id, dossier_id, trigger_type, trigger_entity_id, overall_rating, communication_rating, responsiveness_rating, professionalism_rating, comments, additional_data, completed_at, created_at |
| `client_secure_message` | V115 | — | oui | id, org_id, dossier_id, from_client, encrypted_content, initialization_vector, sender_id, read_at, created_at |
| `closing_condition` | V174 | — | oui | id, org_id, dossier_id, code, label, party, due_date, status, position, remind_client, last_reminder_at, reminder_count, reminder_issue, task_id, note, resolved_at, resolved_by, created_at, updated_at, created_by, updated_by |
| `comment` | V36 | — | oui | id, thread_id, content, mentions_json, org_id, created_at, updated_at, created_by, updated_by |
| `comment_thread` | V36 | — | oui | id, entity_type, entity_id, title, resolved, resolved_at, resolved_by, org_id, created_at, updated_at, created_by, updated_by |
| `compromis_clause` | V188 | — | oui | id, org_id, dossier_id, position, text, ai_drafted, created_at, updated_at, created_by, updated_by |
| `consent_request` | V156 | — | oui | id, org_id, dossier_id, channel, consent_type, token_hash, expires_at, answered_at, decision, consentement_id, created_by, created_at |
| `consentement` | V1 | V2, V10, V133, V226 | oui | id, org_id, dossier_id, partie_prenante_id, consent_type, granted, granted_at, revoked_at, created_at, updated_at, created_by, updated_by, meta_json, channel, status, expires_at, contact_id, lead_id |
| `consentement_event` | V138 | — | oui | id, org_id, dossier_id, consentement_id, event_type, channel, consent_type, old_status, new_status, metadata, created_at, created_by |
| `contact` | V225 | V228, V231, V232 | oui | id, org_id, societe_id, first_name, last_name, display_name, phone, email, address, archived_at, created_at, updated_at, created_by, updated_by, confidential |
| `contact_opportunity` | V225 | V228, V236 | oui | id, org_id, contact_id, opportunity_id, created_at, updated_at, created_by, updated_by, property_owner_id |
| `contract_template` | V113 | — | oui | id, org_id, template_name, template_type, file_name, storage_path, file_size, description, signature_fields, is_active, docusign_template_id, created_at, updated_at, created_by, updated_by |
| `conversation_state` | V137 | V145 | oui | id, org_id, phone_number, state, context_data, appointment_id, dossier_id, expires_at, created_at, updated_at, created_by, updated_by |
| `coop_contribution` | V32 | — | oui | id, org_id, member_id, project_id, type, amount, currency, status, due_date, payment_date, reference_number, description, meta, created_at, updated_at, created_by, updated_by |
| `coop_group` | V32 | — | oui | id, org_id, name, description, registration_number, address, city, postal_code, country, phone, email, website, created_at, updated_at, created_by, updated_by |
| `coop_lot` | V32 | — | oui | id, org_id, project_id, member_id, lot_number, description, surface_area, floor_number, bedrooms, bathrooms, price, currency, status, meta, created_at, updated_at, created_by, updated_by |
| `coop_member` | V32 | — | oui | id, org_id, group_id, first_name, last_name, email, phone, address, city, postal_code, date_of_birth, member_number, join_date, status, meta, created_at, updated_at, created_by, updated_by |
| `coop_project` | V32 | — | oui | id, org_id, group_id, name, description, location, city, postal_code, status, start_date, expected_completion_date, completion_date, total_budget, currency, meta, created_at, updated_at, created_by, updated_by |
| `custom_domain_mapping` | V114 | — | oui | id, org_id, domain, subdomain, is_primary, dns_configured, dns_verified_at, cname_target, txt_verification_code, ssl_enabled, ssl_provider, ssl_certificate_arn, ssl_issued_at, ssl_expires_at, ssl_auto_renew, status, last_verification_attempt, verification_attempts, created_at, updated_at |
| `custom_query` | V117 | — | oui | id, org_id, name, description, sql_query, parameters, is_public, category, execution_count, avg_execution_time_ms, is_approved, approved_by, created_at, updated_at, created_by, updated_by |
| `customer` | V225 | — | oui | id, org_id, societe_id, display_name, archived_at, created_at, updated_at, created_by, updated_by |
| `customer_contact` | V225 | — | oui | id, org_id, customer_id, contact_id, role, created_at, updated_at, created_by, updated_by |
| `data_export_request` | V114 | — | oui | id, org_id, request_type, requester_email, requester_user_id, export_format, include_documents, include_audit_logs, status, processing_started_at, processing_completed_at, export_file_path, export_file_size_bytes, download_url, download_url_expires_at, download_count, max_downloads, error_message, created_at, updated_at |
| `document` | V18 | V19, V110, V181 | oui | id, org_id, dossier_id, file_name, file_type, file_size, storage_path, uploaded_by, content_type, created_at, updated_at, created_by, updated_by, category, region, shared_with_client |
| `document_audit` | V124 | — | oui | id, org_id, document_id, workflow_id, version_id, action_type, action_by, action_at, description, metadata, ip_address, user_agent, created_at, updated_at, created_by, updated_by |
| `document_version` | V125 | — | oui | id, org_id, document_id, version_number, file_name, file_size, storage_path, content_type, checksum, version_notes, is_current, metadata, uploaded_by, created_at, updated_at, created_by, updated_by |
| `document_workflow` | V126 | — | oui | id, org_id, document_id, dossier_id, template_id, workflow_name, workflow_type, status, current_step_order, workflow_config, context_data, initiated_by, started_at, completed_at, cancelled_at, cancellation_reason, property_value, requires_additional_approval, created_at, updated_at, created_by, updated_by |
| `dossier` | V1 | V225, V230, V231, V237 … | oui | id, org_id, annonce_id, lead_source, status, created_at, updated_at, created_by, updated_by, score, source, notes, case_type, status_code, loss_reason, won_reason, region, workflow_definition_id, workflow_version, locale, search_criteria, search_criteria_updated_at, assigned_to, assigned_to_name, assigned_at, lead_id, opportunity_id, contact_id, archived_at, archived_by |
| `dossier_outcome` | V172 | — | oui | id, org_id, dossier_id, outcome, reason_code, case_type, dossier_created_at, closed_at, days_to_close, learnable, feature_version, features, created_at, updated_at, created_by, updated_by |
| `dossier_status_history` | V5 | V40, V161 | oui | id, org_id, dossier_id, from_status, to_status, user_id, reason, transitioned_at, created_at, created_by, updated_by, from_code, to_code |
| `email_provider_config` | V20 | — | oui | id, org_id, provider_type, smtp_host, smtp_port, smtp_username, smtp_password_encrypted, from_email, from_name, api_key_encrypted, webhook_secret_encrypted, enabled, use_tls, use_ssl, reply_to_email, created_at, updated_at, created_by, updated_by |
| `feature_flag` | V114 | — | oui | id, org_id, feature_key, feature_name, feature_description, enabled, available_in_plans, requires_addon, rollout_percentage, user_segments, created_at, updated_at |
| `fee_invoice_line` | V211 | — | oui | id, org_id, request_id, dossier_id, position, label, fee_kind, quantity, unit_ht_cents, tva_rate, total_ht_cents, total_tva_cents, total_ttc_cents, credited_line_id, created_at, updated_at, created_by, updated_by |
| `fee_invoice_request` | V211 | V226, V233 | oui | id, org_id, dossier_id, mandate_id, billing_party_id, kind, credited_request_id, status, payer, share_percent, sale_price_cents, total_ht_cents, total_tva_cents, total_ttc_cents, paid_cents, reason, legal_number, issued_at, validated_at, validated_by, cancelled_at, cancel_reason, created_at, updated_at, created_by, updated_by, account_id, fee_period |
| `fee_payment` | V211 | — | oui | id, org_id, request_id, dossier_id, method, amount_cents, paid_on, reference, bank, status, cancelled_at, cancel_reason, created_at, updated_at, created_by, updated_by |
| `filter_preset` | V35 | V40 | oui | id, name, filter_type, description, filter_config, is_shared, is_predefined, created_by, org_id, created_at, updated_at, updated_by |
| `import_job` | V21 | — | oui | id, org_id, filename, status, total_rows, success_count, error_count, skipped_count, error_report, created_at, updated_at, created_by, updated_by |
| `inbound_message` | V137 | V145 | oui | id, org_id, phone_number, message_body, provider_message_id, received_at, processed_at, created_at, updated_at, created_by, updated_by |
| `integration_app_status` | V207 | — |  | id, provider, product, suspended, suspended_at, early_access, updated_at, updated_by |
| `integration_connection` | V207 | — | oui | id, org_id, user_id, provider, product, scope_level, account_id, account_label, granted_scopes, access_token_encrypted, refresh_token_encrypted, token_expires_at, status, status_since, status_before_suspension, last_sync_at, sync_cursor, failure_count, failing_since, next_attempt_at, last_error_code, reconnect_notified_at, created_at, updated_at, created_by, updated_by |
| `integration_event` | V207 | — | oui | id, org_id, connection_id, user_id, provider, product, event_type, detail, created_at, updated_at, created_by, updated_by |
| `integration_feed` | V177 | — | oui | id, org_id, kind, user_id, token, last_fetched_at, fetch_count, created_at, updated_at, created_by, updated_by |
| `integration_oauth_state` | V207 | V209 | oui | id, org_id, user_id, provider, product, scope_level, state_hash, expires_at, created_at, updated_at, created_by, updated_by, browser_hash |
| `integration_org_setting` | V207 | — | oui | id, org_id, provider, product, allowed, created_at, updated_at, created_by, updated_by |
| `integration_tester` | V207 | — |  | id, provider, product, email, created_at, created_by |
| `lead` | V225 | V231, V232 | oui | id, org_id, campaign_id, contact_id, name, phone, email, source, converted_at, created_at, updated_at, created_by, updated_by, details, first_name, last_name, address |
| `lead_activity` | V108 | — |  | id, dossier_id, activity_type, description, score_impact, created_at |
| `lead_conversation` | V166 | — | oui | id, org_id, dossier_id, owner_last_read_at, prospect_last_read_at, owner_alerted_at, prospect_alerted_at, created_at, updated_at, created_by, updated_by |
| `lead_conversation_link` | V166 | — |  | id, conversation_id, token_hash, expires_at, created_at, last_used_at, revoked_at |
| `lead_score` | V109 | — | oui | id, org_id, dossier_id, total_score, source_score, response_time_score, engagement_score, property_match_score, score_breakdown, last_calculated_at, created_at, updated_at, created_by, updated_by |
| `lead_scoring_config` | V109 | V224 | oui | id, org_id, config_name, is_active, auto_qualification_threshold, source_weights, engagement_weights, property_match_weights, response_time_weight, fast_response_minutes, medium_response_minutes, created_at, updated_at, created_by, updated_by, auto_qualification_enabled |
| `llm_provider_config` | V222 | — | oui | id, org_id, provider, model, base_url, api_key_encrypted, verified_at, alerted_at, transfer_accepted_at, created_at, updated_at, created_by, updated_by |
| `lot_reservation` | V147 | V184 | oui | id, org_id, lot_id, dossier_id, status, deposit_amount, reservation_date, expiry_date, contract_url, created_at, updated_at, created_by, updated_by, version, channel |
| `management_contract` | V235 | — | oui | id, org_id, account_id, fee_mode, monthly_rent_cents, fee_percent, flat_fee_cents, tva_rate, starts_on, ends_on, next_period, created_at, updated_at, created_by, updated_by |
| `mandate` | V167 | V168 |  | id, owner_org_id, agency_org_id, property_id, request_id, proposal_id, agent_user_id, mandate_type, duration_months, commission_kind, commission_value, commission_payer, status, starts_at, ends_at, signed_at, ended_at, end_reason, dossier_id, created_at, updated_at, ended_by, expiry_alerted_at |
| `mandate_document` | V190 | — |  | id, mandate_id, template_version, template_validated, content_html, content_sha256, signed_html, signed_sha256, created_at, completed_at |
| `mandate_invitation` | V168 | — |  | id, request_id, agency_org_id, kind, score, created_at, seen_at |
| `mandate_offer` | V169 | — |  | id, mandate_id, owner_org_id, agency_org_id, amount, currency, buyer_summary, conditions, valid_until, status, counter_amount, owner_comment, created_by, created_at, decided_at, updated_at |
| `mandate_proposal` | V167 | — |  | id, request_id, agency_org_id, agent_user_id, agent_name, mandate_type, duration_months, commission_kind, commission_value, commission_payer, services, estimate_min, estimate_max, message, status, decided_at, owner_last_read_at, agency_last_read_at, owner_alerted_at, created_at, updated_at |
| `mandate_request` | V167 | V168 |  | id, owner_org_id, property_id, visibility, target_agency_org_id, objective, city, district, expected_price, currency, deadline, mandate_types, services, commission_note, availability, languages, message, status, max_proposals, opened_at, expires_at, target_declined_at, created_at, updated_at, idle_alerted_at |
| `mandate_signature` | V190 | — |  | id, document_id, mandate_id, signer_role, signer_org_id, signer_user_id, signer_name, signer_phone_masked, method, signature_level, otp_channel, provider, provider_reference, consent_text, document_sha256, ip_address, user_agent, signed_at |
| `marketplace_message` | V167 | — |  | id, proposal_id, author_side, author_user_id, author_name, body, created_at |
| `message` | V1 | V7, V10, V11, V20 | oui | id, org_id, dossier_id, sender, recipient, content, message_type, status, created_at, updated_at, created_by, updated_by, provider_message_id, channel, direction, timestamp, from_address, to_address, subject, html_content, text_content, attachments_json |
| `message_quota_usage` | V197 | — | oui | id, org_id, period, used_units, pack_units, alert_level, created_at, updated_at |
| `message_template` | V37 | — | oui | id, org_id, name, category, channel, subject, content, variables, usage_count, is_active, created_at, updated_at, created_by, updated_by |
| `ml_model_version` | V119 | V127 | oui | id, org_id, version, model_type, is_active, metrics, hyperparameters, training_data_size, trained_at, activated_at, deactivated_at, notes, created_at, updated_at, created_by, updated_by |
| `ml_prediction` | V119 | V127 | oui | id, org_id, dossier_id, model_version, prediction, conversion_probability, confidence, recommended_action, feature_contributions, predicted_at, actual_outcome, outcome_recorded_at, created_at, updated_at, created_by, updated_by |
| `next_action_signal` | V173 | — | oui | id, org_id, dossier_id, rule_code, stage_code, evidence, detected_at, resolved_at, resolution, shown_at, feedback, feedback_by, feedback_at, created_at, updated_at, created_by, updated_by |
| `notification` | V6 | V10, V33 | oui | id, org_id, type, status, template_id, variables, recipient, subject, error_message, retry_count, max_retries, sent_at, created_at, updated_at, created_by, updated_by, dossier_id, read_at, message, action_url |
| `oauth_app` | V219 | V223 | oui | id, org_id, client_id, name, description, redirect_uris, scopes, status, secret_rotated_at, created_at, updated_at, created_by, updated_by, kind, assistant |
| `oauth_grant` | V219 | — | oui | id, org_id, app_id, subject, scopes, granted_at, last_used_at, revoked_at, revoked_by, revoke_reason, created_at, updated_at, created_by, updated_by |
| `opportunity` | V225 | V228, V239 | oui | id, org_id, kind, created_at, updated_at, created_by, updated_by, origin, property_id, annonce_id, final_price, closed_on |
| `organization` | V110 | V176, V179, V198, V202 … | oui | id, version, org_id, org_type, display_name, verified, owner_user_id, owner_phone, terms_version, terms_accepted_at, created_at, updated_at, verification_status, verification_rc, verification_ice, verification_contact, verification_requested_at, verification_note, address_line, city, contact_phone, contact_email, website, logo_path, logo_content_type, public_key, brand_color, accent_color, suspended_at |
| `organization_settings` | V43 | V139, V146 | oui | id, org_id, settings, version, created_at, updated_at, whatsapp_quota_tier, verified_pro |
| `outbound_attempt` | V13 | — | oui | id, org_id, outbound_message_id, attempt_no, status, error_code, error_message, provider_response_json, next_retry_at, created_at, updated_at, created_by, updated_by |
| `outbound_message` | V13 | V130, V131 | oui | id, org_id, dossier_id, channel, direction, to_recipient, template_code, subject, payload_json, status, provider_message_id, idempotency_key, attempt_count, max_attempts, error_code, error_message, created_at, updated_at, created_by, updated_by, session_id, run_id, hypothesis_id, sent_at, delivered_at, read_at |
| `partie_prenante` | V1 | V2, V3, V12, V232 | oui | id, org_id, dossier_id, created_at, updated_at, created_by, updated_by, meta_json, role, contact_id, started_at, ended_at |
| `phone_verification` | V165 | — |  | id, phone, purpose, code_hash, channel, attempts, expires_at, consumed_at, ip_address, created_at |
| `platform_journal` | V202 | — | oui | id, occurred_at, actor_id, actor_name, action, org_id, target, reason |
| `platform_support_access` | V203 | — | oui | id, actor_id, org_id, reason, opened_at, expires_at, closed_at |
| `portal_alert` | V171 | — |  | id, token, phone, locale, criteria, status, consent_text, consent_at, last_annonce_id, last_sent_at, sent_count, stopped_at, stop_reason, created_at, updated_at |
| `program_lot` | V147 | — | oui | id, org_id, program_id, lot_number, type, surface, floor_number, bedrooms, bathrooms, price, status, plan_image_url, virtual_tour_url, created_at, updated_at, created_by, updated_by, version |
| `property` | V164 | V228 |  | id, owner_org_id, title, property_type, transaction_type, city, district, address, surface, rooms, expected_price, currency, description, land_title_number, verification_status, created_at, updated_at, created_by, updated_by, entered_by_org_id |
| `rate_limit_tier` | V23 | — | oui | id, org_id, tier_name, requests_per_minute, description, created_at, updated_at, created_by, updated_by |
| `real_estate_program` | V147 | V184 | oui | id, org_id, name, description, location, city, status, delivery_date, total_lots, available_lots, min_price, currency, brochure_url, created_at, updated_at, created_by, updated_by, version, virtual_tour_url, view_count |
| `referential` | V14 | V27 | oui | id, org_id, category, code, label, description, display_order, is_active, is_system, created_at, updated_at, created_by, updated_by, version, last_change_type |
| `referential_version` | V103 (PostgreSQL) | — | oui | id, org_id, referential_id, category, code, label, description, display_order, is_active, is_system, change_type, change_reason, created_at, updated_at, created_by, updated_by |
| `referral_attribution` | V199 | V236 |  | id, partner_id, code_id, dossier_id, referred_org_id, source, first_click_at, status, reason, proof, signals, paid_months, annual_paid_at, qualified_at, validated_by, validated_at, created_at, updated_at |
| `referral_code` | V199 | — |  | id, partner_id, code, active, valid_until, created_at |
| `referral_partner` | V199 | — | oui | id, type, org_id, company_name, legal_status, ice, rc, contact_name, contact_email, contact_phone, city, pitch, status, status_reason, contract_date, consent_text, consent_at, show_name, created_at, updated_at |
| `referral_payout` | V199 | — |  | id, partner_id, quarter, total_ht_cents, tva_cents, invoice_reference, status, paid_at, created_at, updated_at |
| `referral_reward` | V199 | — |  | id, attribution_id, partner_id, type, amount_ht_cents, plan, status, invoice_id, payout_id, deducted_payout_id, acquired_at, applied_at, reason, created_at, updated_at |
| `scheduled_report` | V117 | — | oui | id, org_id, name, description, report_type, frequency, format, recipients, parameters, day_of_week, day_of_month, hour_of_day, enabled, last_run_at, next_run_at, last_status, last_error, run_count, created_at, updated_at, created_by, updated_by |
| `signature_request` | V113 | — | oui | id, org_id, dossier_id, template_id, envelope_id, status, signers, subject, email_message, sent_at, viewed_at, signed_at, completed_at, declined_at, voided_at, declined_reason, voided_reason, signed_document_id, certificate_path, audit_trail, workflow_triggered, expires_at, created_at, updated_at, created_by, updated_by |
| `sms_provider_config` | V31 | V197 | oui | id, org_id, provider_type, twilio_account_sid, twilio_auth_token_encrypted, twilio_from_number, aws_access_key_encrypted, aws_secret_key_encrypted, aws_region, aws_sender_id, webhook_secret_encrypted, enabled, created_at, updated_at, created_by, updated_by, billing_mode |
| `sms_rate_limit` | V31 | — | oui | id, org_id, quota_limit, messages_sent_count, rate_limit_window_seconds, reset_at, throttle_until, created_at, updated_at, created_by, updated_by |
| `societe` | V225 | — | oui | id, org_id, name, ice, rc_number, created_at, updated_at, created_by, updated_by |
| `status_change_request` | V185 | — | oui | id, org_id, dossier_id, from_code, to_code, status, requested_by, loss_reason, won_reason, reason, decided_by, decided_at, decision_note, created_at, updated_at, created_by, updated_by |
| `suggestion_feedback` | V37 | — | oui | id, org_id, user_id, suggestion_type, context_type, context_id, was_accepted, feedback_text, created_at, created_by, updated_by |
| `suggestion_template` | V37 | — | oui | id, org_id, trigger_condition, suggestion_type, title, description, action_type, action_payload, priority, is_active, created_at, updated_at, created_by, updated_by |
| `system_config` | V43 | — |  | id, config_key, config_value, category, encrypted, created_at, updated_at |
| `task` | V22 | — | oui | id, org_id, dossier_id, assigned_to, title, description, due_date, priority, status, completed_at, created_at, updated_at, created_by, updated_by |
| `template_variable` | V25 | — | oui | id, org_id, template_id, variable_name, component_type, position, example_value, description, is_required, created_at, updated_at, created_by, updated_by |
| `tenant_onboarding` | V114 | — | oui | id, org_id, user_id, completed_steps, current_step, total_steps, progress_percent, onboarding_started_at, onboarding_completed_at, profile_completed, branding_configured, first_dossier_created, team_member_invited, integration_configured, workflow_configured, dismissed_tooltips, watched_tutorials, created_at, updated_at |
| `tenant_provisioning` | V114 | — | oui | id, org_id, status, provisioning_step, progress_percent, plan_tier, admin_user_email, admin_user_name, company_name, include_sample_data, sample_data_generated, provisioning_started_at, provisioning_completed_at, error_message, created_at, updated_at |
| `tenant_usage` | V114 | — | oui | id, org_id, period_start, period_end, email_messages_sent, sms_messages_sent, whatsapp_messages_sent, total_messages_sent, documents_storage_bytes, attachments_storage_bytes, total_storage_bytes, active_users, api_calls, dossiers_created, created_at, updated_at |
| `user_behavior_pattern` | V37 | — | oui | id, org_id, user_id, action_type, context_type, context_id, frequency_count, last_performed_at, created_at, updated_at, created_by, updated_by |
| `user_preferences` | V34 | V107, V110, V240 | oui | id, user_id, org_id, dashboard_layout, widget_settings, general_preferences, theme, language, role_template, created_at, updated_at, created_by, updated_by, tour_progress, version, preferences |
| `user_profile` | V176 | — | oui | id, org_id, user_id, phone, bio, photo_path, photo_content_type, created_at, updated_at, created_by, updated_by |
| `visit_booking` | V175 | V236 | oui | id, org_id, annonce_id, dossier_id, appointment_id, agent_id, token, start_time, end_time, status, lang, confirmation_issue, cancelled_at, slot_key, created_at, updated_at, created_by, updated_by |
| `visit_proposal` | V166 | — | oui | id, org_id, dossier_id, batch_id, start_time, end_time, status, appointment_id, created_at, updated_at, created_by, updated_by |
| `voice_call` | V187 | — | oui | id, org_id, dossier_id, agent_id, token, provider_call_sid, status, outcome, duration_seconds, activity_id, created_at, updated_at, created_by, updated_by |
| `voice_provider_config` | V187 | — | oui | id, org_id, account_sid, auth_token_encrypted, caller_number, friendly_name, enabled, verified_at, created_at, updated_at, created_by, updated_by |
| `webhook_delivery` | V118 | — | oui | id, org_id, subscription_id, event_type, payload, status, attempt_count, next_retry_at, last_attempt_at, response_status_code, response_body, error_message, created_at, updated_at, created_by, updated_by |
| `webhook_subscription` | V118 | V218, V219 | oui | id, org_id, name, url, event_type, status, secret, description, retry_policy, headers, last_triggered_at, last_success_at, last_failure_at, failure_count, success_count, created_at, updated_at, created_by, updated_by, created_via, consecutive_failures, oauth_grant_id |
| `whatsapp_cost_tracking` | V139 | — | oui | id, org_id, message_id, conversation_type, cost_per_conversation, phone_number, conversation_opened_at, conversation_closed_at, message_count, total_cost, created_at, updated_at, created_by, updated_by |
| `whatsapp_provider_config` | V7 | V178, V197 | oui | id, org_id, api_key_encrypted, api_secret_encrypted, webhook_secret_encrypted, phone_number_id, business_account_id, enabled, created_at, updated_at, created_by, updated_by, display_phone_number, verified_name, quality_rating, verified_at, billing_mode |
| `whatsapp_rate_limit` | V26 | — | oui | id, org_id, messages_sent_count, quota_limit, reset_at, rate_limit_window_seconds, last_request_at, throttle_until, created_at, updated_at, created_by, updated_by |
| `whatsapp_session_window` | V26 | — | oui | id, org_id, phone_number, window_opens_at, window_expires_at, last_inbound_message_at, last_outbound_message_at, created_at, updated_at, created_by, updated_by |
| `whatsapp_template` | V25 | V116 | oui | id, org_id, name, language, category, status, whatsapp_template_id, components, description, rejection_reason, created_at, updated_at, created_by, updated_by, current_version, meta_submission_id |
| `whatsapp_template_version` | V116 | — | oui | id, org_id, template_id, version_number, components, variables_snapshot, description, is_active, change_summary, created_at, updated_at, created_by, updated_by |
| `white_label_config` | V114 | — | oui | id, org_id, logo_url, logo_url_dark, favicon_url, primary_color, secondary_color, accent_color, custom_css, custom_domain, ssl_certificate_status, ssl_certificate_issued_at, ssl_certificate_expires_at, email_from_name, email_from_address, email_footer_html, features, created_at, updated_at, version |
| `workflow_approval` | V129 | — | oui | id, org_id, workflow_id, step_id, approver_id, approver_name, approver_email, decision, comments, reason, decided_at, notified_at, reminder_sent_at, reminder_count, created_at, updated_at, created_by, updated_by |
| `workflow_definition` | V120 | — | oui | id, org_id, name, description, case_type, version, is_active, is_published, is_template, template_category, parent_version_id, states_json, transitions_json, metadata_json, initial_state, final_states, created_at, updated_at, created_by, updated_by |
| `workflow_simulation` | V120 | — | oui | id, org_id, workflow_definition_id, simulation_name, current_state, test_data_json, execution_log, status, result_json, created_at, updated_at, created_by, updated_by |
| `workflow_step` | V128 | — | oui | id, org_id, workflow_id, step_name, step_description, step_type, step_order, status, assigned_approvers, approvals_required, approvals_received, step_config, condition_rules, started_at, completed_at, due_date, is_parallel, requires_all_approvers, created_at, updated_at, created_by, updated_by |
| `workflow_template` | V121 | — | oui | id, org_id, template_name, description, workflow_type, steps_definition, default_config, is_system_template, is_active, usage_count, category, tags, created_at, updated_at, created_by, updated_by |
| `workflow_transition` | V120 | — | oui | id, org_id, dossier_id, case_type, from_status, to_status, is_allowed, validation_errors_json, user_id, reason, transitioned_at, created_at, updated_at, created_by, updated_by |

## Tables supprimées

| Table | Créée | Supprimée |
|---|---|---|
| `app_user` | V110 | V240 |
| `calendar_connection` | V186 | V240 |
| `calendar_oauth_state` | V186 | V240 |
| `failover_event` | V110 | V240 |
| `region_health` | V110 | V240 |
| `replication_conflict` | V110 | V240 |
| `scheduled_workflow_action` | V148 | V240 |
| `stripe_subscription` | V114 | V240 |
| `user_preferences_v2` | V43 | V240 |
| `workflow_state` | V120 | V240 |
| `workflow_transition_rule` | V120 | V240 |
