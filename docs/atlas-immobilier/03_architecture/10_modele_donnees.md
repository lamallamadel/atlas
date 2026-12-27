# Modèle de données

- Type : architecture (modèle et dictionnaire)
- Statut : en vigueur ; remplace `03_technique/02_modele_donnees_advanced.md`, `11_data_dictionary_core.md` et `16_db_mvp_schema.md` (archivés)
- Source de vérité : migrations Flyway (`backend/src/main/resources/db/migration`, V1 à V191, et `db/migration-postgres`) et entités JPA (`backend/src/main/java/.../entity`)
- Dernière vérification : 2026-12-14

## Principes

- **Une base PostgreSQL 16 pour toutes les agences.** Chaque table métier porte `org_id`, qui
  désigne l'agence (ou l'organisation personnelle d'un propriétaire, ADR 0005). 114 tables sur 134 en
  ont une.
- **Les comptes vivent dans Keycloak**, pas dans la base. Les réglages d'un membre tiennent dans une
  seule ligne par agence, `user_preferences` (V240).
  Les références à un utilisateur (`created_by`, `assigned_to`, `agent_user_id`) sont des
  identifiants Keycloak.
- **Dates** : toutes en `TIMESTAMP WITH TIME ZONE` (V242). Une nouvelle date suit la même règle, vérifiée par
  `DateTimeZoneBackendE2ETest`.
- **États** : ceux des factures, mandats, offres et signatures sont contrôlés par la base (V243).
- **Champs communs** : `created_at`, `updated_at`, `created_by`, `updated_by` ; `version` pour le
  verrouillage optimiste là où deux personnes peuvent modifier en même temps.
- **Champs souples** en JSON (`*_json`, `meta_json`) : type `JSONB` en PostgreSQL, `JSON` en H2 pour
  les tests (placeholder Flyway `json_type`).
- **Le schéma n'évolue que par migration Flyway**, jamais à la main ; en production, les migrations
  se lancent à la main (ADR 0007, [déploiement](07_deploiement.md)).

## Domaines et tables principales

| Domaine | Tables principales | Remarque |
|---|---|---|
| Agences et comptes | `organization`, `organization_settings`, `agency_profile`, `agency_zone`, `white_label_config`, `custom_domain_mapping`, `tenant_provisioning`, `tenant_onboarding`, `feature_flag` | `organization.org_type` distingue agence et propriétaire |
| Annonces et biens | `annonce`, `annonce_analysis` (score, fraude, doublon, photos ; V241), `annonce_media`, `annonce_report`, `property`, `integration_feed` | `property` : bien d'un propriétaire, avant mandat |
| Dossiers (CRM) | `dossier`, `partie_prenante`, `dossier_status_history`, `status_change_request`, `dossier_outcome`, `annonce_dossier_match`, `task`, `activity`, `lead_activity`, `lead_score` | Statut unique `case_type` + `status_code` (ADR 0004) |
| Rendez-vous et visites | `appointment`, `visit_booking`, `visit_proposal`, `calendar_event_link`, `calendar_busy_block` | Réservation en ligne : module `module.visit_booking` |
| Messages | `message`, `inbound_message`, `outbound_message`, `outbound_attempt`, `message_template`, `whatsapp_template`, `whatsapp_session_window`, `conversation_state`, `lead_conversation`, `marketplace_message` | Envois par la boîte d'envoi (ADR 0001) |
| Mandats et bourse aux mandats | `mandate_request`, `mandate_proposal`, `mandate`, `mandate_offer`, `mandate_invitation`, `mandate_document`, `mandate_signature` | Signature simple, loi 43-20 (ADR 0012) |
| Transaction | `closing_condition`, `compromis_clause`, `signature_request`, `contract_template`, `document`, `document_version` | Module `module.closing` |
| Neuf | `real_estate_program`, `program_lot`, `lot_reservation` | Module `module.neuf` |
| Coop habitat | `coop_group`, `coop_member`, `coop_contribution`, `coop_project`, `coop_lot` | Module coupé par défaut au lancement |
| Consentements et audit | `consentement`, `consentement_event`, `consent_request`, `audit_event`, `data_export_request` | Loi 09-08 |
| Facturation | `agency_subscription`, `agency_invoice`, `agency_invoice_counter`, `tenant_usage` | Prix fondateur : `agency_subscription.founder_until` (SF-08) |
| API publique | `api_key`, `api_usage`, `webhook_subscription`, `webhook_delivery`, `rate_limit_tier` | Dossiers et webhooks : module coupé par défaut |
| Apprentissage et IA | `dossier_outcome`, `ml_model_version`, `ml_prediction`, `next_action_signal`, `suggestion_feedback` | ADR 0006 |
| Workflows paramétrables | `workflow_definition`, `workflow_transition`, `workflow_step`, `workflow_approval`, `referential`, `referential_version` | — |

Toutes les tables, avec leurs colonnes et les migrations qui les ont créées et modifiées, sont dans le
**[dictionnaire généré](10b_dictionnaire_tables.md)**. Pour le mettre à jour :

```bash
python3 scripts/docs/generer_dictionnaire_donnees.py > docs/atlas-immobilier/03_architecture/10b_dictionnaire_tables.md
```

## Relations du cœur

```mermaid
erDiagram
  organization ||--o{ annonce : "publie (org_id)"
  organization ||--o{ dossier : "suit (org_id)"
  annonce |o--o{ dossier : "annonce_id"
  dossier ||--o{ partie_prenante : "dossier_id"
  dossier ||--o{ appointment : "dossier_id"
  dossier ||--o{ message : "dossier_id"
  dossier ||--o{ dossier_status_history : "dossier_id"
  dossier ||--o| dossier_outcome : "dossier_id"
  property ||--o{ mandate_request : "property_id"
  mandate_request ||--o{ mandate_proposal : "request_id"
  mandate ||--o{ mandate_document : "mandate_id"
  mandate_document ||--o{ mandate_signature : "document_id"
  mandate ||--o{ mandate_offer : "mandate_id"
  real_estate_program ||--o{ program_lot : "program_id"
  program_lot ||--o{ lot_reservation : "lot_id"
```

Un mandat relie deux organisations : `owner_org_id` (le propriétaire) et `agency_org_id` (l'agence),
au lieu d'un seul `org_id` (ADR 0005).

## Points d'attention

- Les migrations `db/migration-postgres` (V100 à V106, V122, V143, V144) portent des numéros plus bas
  que les migrations communes et ne sont jouées qu'avec le profil `prod` : voir l'ADR 0007 avant de
  les appliquer.
- **Conservation des journaux : 24 mois** (décision du 2026-12-27, à confirmer par le juriste).
  `retention/LogRetention` efface chaque nuit les lignes plus anciennes de `audit_event`,
  `notification`, `outbound_attempt`, `webhook_delivery` et `api_usage`. Déjà en place ailleurs :
  `accounting_sync_log` (contenu, 24 mois) et `integration_event` (12 mois). Sans durée fixée, donc
  gardés : `message`, `outbound_message` et `platform_journal`. Jamais effacés par cette purge : les
  preuves (`consentement_event`, `document_audit`).
- Les exports de données personnelles (`data_export_request`) et la durée de conservation des autres
  données ne sont pas encore documentés : à écrire avec le juriste (pilotage).
