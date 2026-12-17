# État d’avancement — MVP (AS-IS)

> **Statut**: Source de vérité (AS-IS)  
> **Dernière vérification**: 2026-12-14, sur `master` au commit `1ceacaea` (stack, sécurité, mandat et signature, vitrine, essai, prix fondateur, quota de messages, marque blanche) ; tableau par domaine relu en entier le 2026-11-24  
> **Source of truth**: Oui — décrit uniquement ce qui existe dans le code. Le « à faire » vit dans `02_backlog_mvp_execution.md`.  
> **Dépendances**:  
- `docs/atlas-immobilier/05_roadmap/02_backlog_mvp_execution.md`  
- `docs/atlas-immobilier/03_architecture/09_reference_api.md`  
- `docs/adr/`

Ce document a été réécrit le 2026-11-23 à partir du code, puis mis à jour le 2026-11-24 après les étapes 3 à 7 (leads multi-agences, publication gouvernée, signalements, rôles d'agence, pipeline B2B, modules, écrans Coop), et le 2026-12-14 pour la stack, la sécurité de production, le document de mandat la vitrine, l'import Excel, l'essai et les avis des agences (v0.53 à v0.64). Les livraisons v0.14 à v0.52 sont résumées dans la section « Livré depuis le 2026-11-24 » ; leur détail est dans `CHANGELOG.md`, et le tableau par domaine sera relu en entier face au code dans une prochaine vague de documentation.

## Stack réelle

| Couche | Version |
|---|---|
| Backend | Spring Boot 4.0.10, Java 25 |
| Frontend | Angular 21 (composants standalone, signals, zone.js) |
| Services IA | `brain/` (Python FastAPI) : `agent`, `match`, `nego`, `fraud`, `dupli`, `document`, `vision`, `proposal`, `scoring` ; `ml-service/` (Flask) : modèle d'issue gagné / perdu des dossiers, entraîné sur les données fournies par le backend |
| Base | PostgreSQL 16 (prod), H2 (local, tests). Flyway jusqu’à V198 |
| Messagerie | API WhatsApp Cloud de Meta (v25.0) ; Twilio pour les SMS et la téléphonie |
| Identité | Keycloak (OIDC), claim `org_id` ; mode simulé en local, refusé au démarrage sans réglage explicite |
| Prod | `afroware.app` (domaine provisoire) derrière Nginx + Cloudflare, un seul serveur en docker-compose ; seuls les ports 80 et 443 sont publiés |

## Sites et routes

Les trois « sites » de la spec sont des zones de routes d’une seule application Angular, pas trois domaines.

| Spec | Réalité |
|---|---|
| Portail `atlasia.<tld>` | `/` (accueil, recherche, fiche annonce, consentement, pages légales) |
| Vitrine `biz.atlasia.<tld>` | `/biz` (accueil, agences, promoteurs, tarifs, démo, contact, fonctions, pages par rôle, changer d'outil, sécurité, nouveautés, intégrations, centre d'aide, formation, cours CRM ; accueil, tarifs, démo et contact aussi en arabe) |
| Pro `pro.atlasia.<tld>` | `/pro` (dashboard, dossiers, annonces, calendrier, tâches, relances, recherche, reporting, workflow-admin, réglages) |
| — | `/proprietaire` (espace propriétaire, inscription par code) |
| — | `/customer-portal` (portail client authentifié) |
| — | Pages légales communes (mentions légales, confidentialité, conditions d'utilisation et d'abonnement, cookies), en brouillon et non indexées |

## AS-IS par domaine

| Domaine | État | Ce qui existe | Ce qui manque par rapport à la spec |
|---|---|---|---|
| Dossiers et workflow | Livré (ADR 0004, phases A et B) | `case_type` + `status_code` font foi : un changement de statut est validé par le workflow du type (`DossierWorkflowCatalog` ou `WorkflowDefinition` publiée), avec exigences (raison de perte, rendez-vous). `GET /dossiers/{id}/transitions`, carte « Statut » du dossier. L'enum `DossierStatus` est une projection. Historique avec codes (V161) | Phase C : écrans et kanban CRM lus depuis le code de statut, retrait de l'enum |
| Timeline, messages, RDV, audit | Livré | Activités, messages, rendez-vous, audit, historique de statut, onglets « Échanges » et « Activité » du dossier | — |
| Consentements | Livré, plus fin que la spec | Voir `02_fonctionnel/02_regles_metier.md` §2 : opt-in double pour MARKETING via lien public, preuve agent pour TRANSACTIONNEL, réponse dans la fenêtre de 24 h | — |
| WhatsApp | Livré | Webhook signé (HMAC App Secret), routage par `phone_number_id`, outbox avec relance, réponse depuis le dossier, lien de consentement, templates (`WhatsAppTemplate`, envoi `type: template`) | Validation en conditions réelles d’un template approuvé par Meta, hors fenêtre de 24 h |
| Multi-tenant | Livré | `X-Org-Id` + claim JWT `org_id` ; refus 403 expliqué (`ORG_CLAIM_MISSING` sans agence, sauf super-admin ; `ORG_MISMATCH` si différent), filtre Hibernate après OSIV, tenant posé dans les jobs | — |
| Portail public | Livré | Recherche `/api/v1/portal/annonces` (annonces publiées), détail public sans données internes, lead `POST /api/v1/portal/leads` routé vers l'agence de l'annonce avec consentement, signalement d'annonce, photos servies aux visiteurs non connectés (`/portal/annonces/{id}/media/{mediaId}`), badge « Particulier » | Slugs ; vérification anti-robot et code SMS avant réservation de lot (à décider). Limites par IP en place depuis la v0.53 |
| Vitrine Biz | Livré | La demande de démo crée un dossier `CRM_LEAD_B2B_DEMO` dans l'organisation plateforme, profil gardé en `lead_details` (V162) | — |
| Pipeline B2B démo | Livré | Statuts `B2B_*` (spec 08), raisons `B2B_LOST_*`, écran kanban `/pro/b2b-demo` | Replanification dédiée, annulation du RDV à la perte |
| Publication d’annonces | Livré | `DRAFT → PUBLISHED ⇄ SUSPENDED → ARCHIVED` (V158), score de qualité, 3 photos minimum, doublon certain ou fraude bloquants sauf dérogation manager | Dédoublonnage synchrone à la publication |
| Trust et modération | Livré (agence) | Signalements depuis le portail (V159), file côté Pro, écarter ou suspendre l'annonce | Seuil de suspension automatique, notification de nouveau signalement, écran de file dédié |
| Propriétaire autonome (cas d'usage n°1, lot A) | Livré | Inscription par code (WhatsApp, SMS en secours, V165), rôle `OWNER` et organisation personnelle (`organization`, V163), biens (`property`, V164), annonce du propriétaire avec modération a priori par l'équipe Atlas (`/pro/moderation`), contacts reçus dans l'espace `/proprietaire`, échanges avec le prospect par la plateforme et lien personnel `/contact/{jeton}`, créneaux de visite, alertes WhatsApp / e-mail / SMS (V166) (spec 13) | Rappel de visite ; lots B et C |
| Bourse aux mandats (cas d'usage n°1, lot B) | Livré | Demande d'accompagnement ouverte ou directe, annuaire et profil des agences vérifiées, zones, propositions (5 au plus, une par agence, quota mensuel), messages masqués avant acceptation, acceptation par code, mandat et dossier `CRM_MANDATE_*` dans l'agence, exclusivité (annonce du propriétaire suspendue, redirection), mandats simples regroupés sur une fiche portail (V167, spec 13) | — (document de mandat et signature électronique simple livrés en v0.54 ; signature en ligne bloquée en production jusqu'à la validation du modèle par un juriste) |
| Matching et suivi du mandat (cas d'usage n°1, lot C) | Livré | Score de pertinence des agences, 5 agences recommandées et invitations, bourse triée, acquéreurs compatibles comptés dans l'agence, quota mensuel par offre, suivi du mandat par le propriétaire (événements visibles, annonces et contacts), fin de mandat avec motif, avis vérifiés, badges « Propriétaire vérifié » et « Bien vérifié », alertes J-15 et 48 h, alertes aux administrateurs et managers des agences (ouverture, invitation, demande directe et rappel), offres transmises par l'agence et décision du propriétaire, note de l'agence dans son profil (V168, V169, spec 13) | Vues des annonces ; avis publics détaillés |
| RBAC | Livré | Rôles `ADMIN`, `MANAGER`, `AGENT` (`PRO` lu comme agent), `SUPER_ADMIN`, `OWNER` (routes `/api/v1/owner/**` seulement) ; `AccessPolicy` ; assignation des dossiers (V160) ; périmètre « mes dossiers » activable par agence ; écran « Équipe » (spec `10_rbac_permissions.md`) | `MODERATOR` (la modération est faite par le super-admin) |
| Feature flags et plans | Partiel | Modules par agence appliqués côté API (`@RequiresFeature`, 403) : Coop, Neuf, export des leads, signature, API publique ; actifs par défaut sauf Coop et API publique (coupés au lancement, décision du 2026-12-14), gérés par le super-admin (SF-08) ; prix fondateur (−50 % les 12 premiers mois, V196) ; quota mensuel de messages pour le compte Atlas, avec alerte à 80 % et pack de surplus (V197) | Plans → modules, quotas de dossiers ; paiement du pack de messages |
| Marque blanche | Livré, sauf finitions | Logo et présentation de l'agence, couleur principale et d'accent sur l'application et le portail (V198), domaine propre avec vérification DNS, réglés par l'administrateur de l'agence (SF-13) | Certificat du domaine délivré à la demande ; e-mails envoyés depuis l'adresse de l'agence |
| Coop Habitat | Partiel | Backend CRUD et écrans `/pro/coop` : membres, cotisations, projets et lots (spec 04) | Rang FIFO, allocation avec PV, échéancier, justificatifs, WhatsApp |
| Reporting | Livré | Dashboard, KPI, rapports planifiés | — |

## Livré hors spec

Ces modules existent sans règles métier ni critères d’acceptation écrits.

| Module | Code |
|---|---|
| Matching acheteurs ↔ annonces, pitch WhatsApp avec photos, relances | `brain/match`, `PropertyPitchService`, onglet matching du dossier |
| Négociation, documents, vision | `brain/nego`, `brain/document`, `brain/vision`, `BrainVisionClient` |
| Lien de consentement public | `consent_request` (V156), `/api/v1/public/consent/{token}` |
| Lots de programmes (neuf) | `ProgramLotController` |
| Signature électronique | `ESignatureController` |
| Portail client, portail développeur, API publique v1 | `CustomerPortalController`, `DeveloperPortalController`, `PublicApiV1Controller` |
| White label, provisioning, onboarding tenant | `WhiteLabelAdminController`, `TenantProvisioningController`, `TenantOnboardingController` |
| Scoring, import et export de leads | `LeadScoringConfigController`, `LeadImportController`, `LeadExportController` |
| Yield management | `YieldManagementService` |
| Workflows documentaires, actions planifiées | `DocumentWorkflowController`, `ScheduledWorkflowAction` (V148) |
| Apps mobiles (CI, lancement manuel seulement depuis le 2026-12-14) | `.github/workflows/mobile-android-ci.yml`, `mobile-ios-ci.yml` |

## Écarts bloquants pour une deuxième agence

Les cinq écarts relevés le 2026-11-23 sont traités :
- leads routés vers l'agence de l'annonce ;
- règles de publication ;
- signalements réels ;
- modèle de statut unique (phases A et B de l'ADR 0004) ;
- rôles d'agence.

Points de vigilance qui restent avant d'ouvrir le portail à plusieurs agences :
- notification et seuil de suspension sur les signalements ;
- audit des requêtes personnalisées (`CustomQueryService`), qui assemblent du SQL à partir de paramètres.

Traité depuis : la limite anti-spam sur les formulaires publics (v0.53, limites par IP).

Points ouverts côté production (revue d'architecture du 2026-12-13) : sauvegarde quotidienne hors serveur à planifier, sauvegarde avant déploiement et Flyway en production (ADR 0007, proposé), un seul pipeline de déploiement à choisir, intégration continue rouge sur `master`.

L'ordre de traitement est dans `02_backlog_mvp_execution.md`.

## Livré depuis le 2026-11-24

Résumé par thème ; le détail, les migrations et les tests sont dans `CHANGELOG.md`.

| Versions | Thème |
|---|---|
| v0.8 à v0.13 | Cas d'usage propriétaire : lot A, messagerie, bourse aux mandats, suivi du mandat, offres |
| v0.14 à v0.25 | Données de démo, parité des écrans, phase vendeur, données d'apprentissage, gagnés et perdus, actions, visites, score, parcours, appels en cascade |
| v0.26 à v0.32 | Paramètres de l'agence, profil, intégrations, configuration WhatsApp, marque de l'agence, abonnement, navigation |
| v0.33 à v0.46 | Lots de tests T1 à T4 et points ouverts |
| v0.36 | Espace client |
| v0.47 à v0.52 | Écrans manquants (accès API, programmes neufs), éditeur graphique des règles et validation par un manager, agenda Google et Outlook, téléphonie Twilio, clauses du compromis rédigées par l'IA, statistiques d'utilisation de l'API |
| v0.53 | Sécurité de production, recommandations 1 à 6 (PR #123) |
| v0.54 | Document de mandat et signature électronique simple (PR #124) |
| v0.55, v0.56, v0.58, v0.59 | Vitrine Atlas Immobilier, centre d'aide, formation, pages légales en brouillon, pages par rôle (PR #122, #125, #127, #128) |
| v0.57 | Refus d'accès expliqué, rôles alignés, page 403 (PR #126) |
| v0.60 | Import d'annonces et de propriétaires depuis Excel ou CSV (PR #130) |
| v0.61, v0.62 | Vitrine : pages Nouveautés et Intégrations, accueil, tarifs, démo et contact en arabe (PR #131, #132) |
| v0.63 | Liste de démarrage de l'essai et page de bienvenue (PR #133) |
| v0.64 | Avis des agences à 30 jours et usage par agence (PR #134) |
| v0.65 à v0.69 | Documentation, vagues 1 à 3 et décisions du pilotage : architecture arc42, ADR 0007 à 0013, exigences MoSCoW, specs SF-01 à SF-13 (PR #129, #135 à #138) |
| v0.70 | Prix fondateur, quota de messages, couleurs et domaine propre de l'agence, vitrine sans « Accès API » ; module Annonces enrichi (PR #139 à #143) |
| v0.71 | Documentation, vague 4 : qualité, traçabilité et suivi |
