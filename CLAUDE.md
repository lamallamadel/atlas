# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Atlas Immobilier CRM — a full-stack real estate CRM monorepo. Services:
- **`backend/`** — Spring Boot 4.0.10 (Java 25), the primary REST API
- **`frontend/`** — Angular 21, Pro Space UI + Design System (`src/app/design-system/`)
- **`ml-service/`** — Python Flask service for the won/lost conversion model (ADR 0006; `infra` profile `ml`)
- **`brain/`** — Python agent service (`agent/`, `match/`, `nego/`, `fraud/`, `dupli/`, `document/`); see `brain/AGENT_CONTEXT.md`
- **`infra/`** — docker-compose for PostgreSQL 16, Redis, Keycloak, ELK, Prometheus, Grafana
- **`terraform/`** — infra-as-code for cloud deploys

Domain: property listings (annonces), leads/deals (dossiers), messaging (WhatsApp/email/SMS), appointments, tasks, documents, workflows, cooperative housing projects.

Agent rules live in `.cursor/rules/*.mdc`; `context-compaction-threshold.mdc` is marked `alwaysApply: true` (compact context when it hits 75% down to ~25%).

## Build & Run Commands

**IMPORTANT:** This project requires Java 25. Set `JAVA_HOME` to a JDK 25 install, or use `scripts/use-temurin-25.ps1` (Windows) to set it before Maven commands.

**Windows (PowerShell):** Maven utilise `JAVA_HOME` pour compiler ; alignez-le sur votre JDK 25.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-25.0.2'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
cd backend
mvn clean install
```

**Linux/Mac:**
```bash
export JAVA_HOME=/path/to/jdk-25
cd backend
mvn clean install
```

### Backend (from `backend/`)
```bash
mvn clean install -DskipTests          # Install dependencies
mvn spotless:check                      # Check Java formatting
mvn spotless:apply                      # Auto-fix Java formatting
mvn test                                # Unit tests (H2, no Docker needed)
mvn test -Dtest=MyTestClass             # Run a single test class
mvn test -Dtest=MyTestClass#myMethod    # Run a single test method
mvn spring-boot:run -Dspring-boot.run.profiles=local   # Run locally (H2)
mvn spring-boot:run -Dspring-boot.run.profiles=dev     # Run with seed data (H2)
mvn verify -Pbackend-e2e-h2            # E2E tests with H2
mvn verify -Pbackend-e2e-postgres      # E2E tests with PostgreSQL (Docker required)
```

### Frontend (from `frontend/`)
```bash
npm install           # Install dependencies
npm start             # Dev server at http://localhost:4200 (proxies /api to :8080)
npm test              # Unit tests (Vitest via @angular/build:unit-test)
npx ng test --watch=false --include 'src/app/pages/coop/**/*.spec.ts'   # Subset of specs
npm run lint          # ESLint via ng lint (.eslintrc.json; CI runs it — keep it green)
npm run build         # Production build
npm run e2e           # Playwright journeys (e2e/parcours, Chromium) — backend dev,e2e-h2-mock + brain + ng serve
npm run e2e:ui        # Interactive Playwright UI mode
```

### Full Stack Orchestration
```bash
# Linux/Mac
./atlas up        # Start infra (Docker) + frontend
./atlas down      # Stop everything
./atlas test      # Run all backend + frontend tests
./atlas build     # Build backend JAR + frontend dist
./atlas status    # Health check all services
./atlas logs      # View logs (all | backend | frontend | db)
./atlas reset     # Reset database

# Preferred "run everything" entry point (per README)
./scripts/run-full-test-suite.sh                 # Linux/Mac
./scripts/run-full-test-suite.sh --backend-only
./scripts/run-full-test-suite.sh --frontend-only
.\scripts\run-full-test-suite.ps1                # Windows
```

**Windows:** Use `AtlasDevConsole.ps1` — a WPF graphical dashboard that auto-discovers all commands, profiles, and services from the repo.

### Infrastructure (from `infra/`)
```bash
docker-compose up -d     # PostgreSQL, Redis, Keycloak, ELK, Prometheus, Grafana
docker-compose down
```

## Architecture

### Backend Package Structure (`backend/src/main/java/com/example/backend/`)
- **controller/** — REST controllers at `/api/v1/...` and `/api/v2/...` (versioned via `v2/` subdirectory)
- **service/** — Business logic layer (~130 services)
- **entity/** — JPA entities, all extend `BaseEntity` which provides `orgId`, `createdAt`, `updatedAt`, `createdBy`, `updatedBy`
- **dto/** — Request/Response DTOs with separate Mapper classes; `v2/` subdirectory for v2 API
- **repository/** — Spring Data JPA repositories; `search/` for Elasticsearch repositories
- **filter/** — Servlet filters (RequestContextFilter for MDC/slow-request logging, CorrelationIdFilter)
- **config/** — SecurityConfig, CacheConfig, RedisConfig, ElasticsearchConfig, KeycloakAdminConfig, etc.
- **aspect/** — AOP (audit)
- **workflow/** — Workflow automation engine: `WorkflowActionDispatcher`, action handlers (`ScheduleActionHandler`, …), and scheduled action execution
- **exception/** — Global exception handling

### Key Architectural Patterns

**Multi-tenancy:** Row-level isolation via `org_id` column on all tables. `BaseEntity` only *declares* `@FilterDef(name="orgIdFilter")`: an entity is filtered only if it carries `@Filter(name = "orgIdFilter", …)` itself (extending `BaseEntity` is not enough). Every entity without it is listed in `security/UnfilteredEntities` (test) with its kind and protection — `UnfilteredEntitiesInventoryBackendE2ETest` fails on a new unlisted one — and the isolation sweep seeds a marked row of agency A in each of their tables. Frontend sends `X-Org-Id` header.

**Authentication:** Keycloak (OAuth2/OIDC). Backend is a stateless OAuth2 Resource Server validating JWTs. Frontend uses `angular-oauth2-oidc`. When `issuer-uri` is blank/"mock" **and** `atlas.security.mock-auth-enabled=true` (set by the `dev`, `local`, `test`, `e2e*` and `*-mock` profiles, or `ATLAS_SECURITY_MOCK_AUTH_ENABLED` on the server for a demo only), backend accepts mock tokens; with neither a real issuer nor that flag it refuses to start. A JWT without `org_id` is refused (403) on agency routes, except `SUPER_ADMIN`; `mock-demo-<b64 header>.<b64 payload>.<sig>` tokens take `sub`, `roles` and `org_id` from the payload (demo accounts on `/login`, see below). Keycloak files: only realm exports go in `infra/keycloak/` (every `.json` there is imported at startup, anything else stops Keycloak); theme and user profile live in `infra/keycloak-atlas/`. Production Keycloak keeps its accounts in H2 inside the container: never change its service in `infra/docker-compose.yml` nor recreate it before `infra/scripts/keycloak-data-to-volume.sh`. Realm settings: `infra/scripts/keycloak-realm-hardening.sh`; plan: `docs/PLAN_AUTH_ONBOARDING.md`.

**Agency roles (`security/`):** realm roles `ADMIN`, `MANAGER`, `AGENT` (legacy `PRO` = agent), `ACCOUNTANT` (agency accountant, SF-25: `ROLE_ACCOUNTANT` only, never `ROLE_PRO`; when it is the user's only role, `security/AccountantScope` lets it open only its account, `/api/v1/features`, `/api/v1/billing/status` and the accounting routes — every other `/api/**` route answers 403, swept by `AccountantRightsBackendE2ETest`; a new route it needs goes in that list; only the admin invites one), `SUPER_ADMIN` (platform), `OWNER` (private owner, personal org `org_type = OWNER`, only `/api/v1/owner/**` — every other `/api/**` route rejects it). `SecurityConfig.toAuthorities` also grants `ROLE_PRO` to agents and managers, so `hasAnyRole('ADMIN','PRO')` means "agency member". Fine-grained rules go through `AccessPolicy` (assign, trust override, invite, team management) — don't add role checks elsewhere. Spec: `docs/atlas-immobilier/03_technique/10_rbac_permissions.md`.

**"My dossiers" scope (`security/DossierScope`):** when an agency enables `restrictAgentsToOwnDossiers`, `HibernateFilterInterceptor` enables `dossierScopeFilter` for agents and `DossierScopeGuard` (POST_LOAD / PRE_INSERT) returns 404 on out-of-scope loads by id. A new entity with a `dossier_id` must get the `@Filter` **and** be added to `DossierScopeGuard.GUARDED` (a test checks both lists match). Native SQL, Elasticsearch and shared caches must handle `DossierScope.isRestricted()` themselves.

**Dossier status (ADR 0004):** `case_type` + `status_code` are the source of truth; transitions are validated by the case type's workflow (`workflow/DossierWorkflowCatalog` or a published `WorkflowDefinition`). The `DossierStatus` enum is a projection — write status changes with a `statusCode`, and read allowed moves from `GET /api/v1/dossiers/{id}/transitions`.

**Dossier page (`pages/dossiers/dossier-detail`):** header = name, calls, step line (`steps` of `GET /dossiers/{id}/transitions`, without the lost one; allowed moves are buttons) and five tabs: `suivi`, `rendezvous`, `compromis`, `client`, `activite`; `selectTab` still maps the old names (`messages`, `documents`, `consentements`…). *Suivi* = client column (`components/dossier-workspace/`: project, notes saved by `PATCH /dossiers/{id}/notes` after 2 s idle) | exchanges | matching properties. « Envoyer » / « Visite » first call `POST /dossiers/{dossierId}/matches/{annonceId}` (gets or creates the same `annonce_dossier_match` row as the listing page, sends nothing), then reuse the pitch composer and the visit planner. Project and properties are hidden for mandates and B2B demos (`seeksProperty`). Columns follow the `ds-detail` container width. The activity timeline shows only French text: a new server activity text in English needs its rule in `utils/activity-view.ts`.

**Mandate marketplace (`mandate/`, ADR 0005):** `mandate_request`, `mandate_proposal`, `marketplace_message` and `mandate` link an owner org and an agency org, so they carry both ids and have no `orgIdFilter`: access goes only through `MandateMarketplaceService` / `MandateLifecycleService`. Use `OrgScope.as(orgId, …)` to work in another org (e.g. create the agency dossier from an owner request) and `OrgScope.unfiltered(…)` for cross-org reads. Only verified agencies (`organization.verified`) reach the marketplace. Agency ranking lives in `MandateMatchingService` (score § 5.1, compatible buyers computed inside the agency org only); `mandate_invitation`, `agency_review` and `mandate_offer` are cross-org too. Alerts to an agency with no designated user go through `AgencyAlert` (admins and managers from `TeamDirectoryService`, sent after commit). Agency screen (`pages/marketplace/`): one page `/pro/mandats`, the address is the source of truth (`?onglet=bourse|directes|propositions|mandats` plus `demande|proposition|mandat=<id>`); `/pro/mandats/demandes/:id` and `/propositions/:id` (links of alerts) redirect to it. Opening a proposal marks its messages as read, so below 1024 px nothing is opened by itself. Labels live in `utils/marketplace-view.ts` (the agency's wording of a status differs from the owner's `PROPOSAL_STATUS`); a tab badge counts what waits for the agency (`awaitsAnswer`), not the total.

**Learning data (`learning/`, ADR 0006):** `dossier_outcome` holds one row per closed dossier (WON/LOST from the `DossierStatus` projection), written after commit and reconciled nightly. Conversion features come only from `ConversionFeatures` (state 72 h after arrival, versioned `v2-h72`), shared by training and prediction; `ml-service` never reads the DB, it receives `{features, label}` samples and aligns columns by name. One platform-wide model (`org_id = platform`), trained only past the sample threshold. `WinLossService` (`GET /api/v1/learning/win-loss`, page `/pro/gagnes-perdus`, module `module.win_loss`) reads outcomes and status history read-only; no rate or median below 5 closed dossiers. `NextActionService` (phase 2) raises `next_action_signal` rows every 15 min from three rules backed by the agency's own closed dossiers; mode per agency in `organization_settings.learning.nextActions` (`SHADOW` default: measured, not shown; `ON`; `OFF`).

**Conversion score (`learning/ConversionScoreService`, phase 5):** the platform model is only activated by `ml-service` when it beats the base rate on held-out dossiers (AUC ≥ 0.65 and Brier skill ≥ 5 %, `quality_gate`); a rejected version is stored inactive and the active one stays. Calibrated random forest; per-dossier explanation = probability change when a feature takes its training median (`reference` in model metadata). Open dossiers older than 72 h are scored hourly; mode per agency in `organization_settings.learning.conversionScore` (`SHADOW` default: scored and measured against outcomes, not shown; `ON`: card on the dossier page; `OFF`). Calls to `ml-service` go through `ConversionModelClient` (mock it in tests). Module `module.conversion_score`.

**Journey (`learning/JourneyService`, phase 6):** page `/pro/parcours` (`GET /api/v1/learning/journey`, module `module.journey`, admin/manager): arrival cohort followed through `dossier_status_history` (codes mapped to `FunnelStep` by the case type's workflow), first contact and first appointment; steps ARRIVED → CONTACTED → QUALIFIED → VISIT → OFFER → COMPROMISE → WON, a reached step implies the earlier ones; OFFER/COMPROMISE only over workflows that have them (mandates), hidden below 5; previous period of the same length for comparison; no rate below 5. Distinct from the *Rapports* funnel (current status only). In SQL test fixtures, write timestamps in UTC (`hibernate.jdbc.time_zone: UTC`).

**Calls (`calls/`, `voice/`):** the agent dials from their own phone (`tel:` / WhatsApp link) and logs the call (`POST /api/v1/dossiers/{id}/calls`) as an `ActivityType.CALL_LOGGED` activity dated at the call time (outcome, direction, channel, duration, note in `metadata`; callback → `TaskService` task). When the agent leaves the proposed time untouched the screen sends `minutesAgo` and the server dates the call (a device with old time-zone data, e.g. before Morocco's return to UTC+0 on 2026-09-20, would otherwise send a future time). `CALL_LOGGED` is in `ConversionFeatures.CONTACT_TYPES`, so a logged call counts as first contact everywhere (win/loss, journey, next actions, model). With the agency's Twilio account (*Paramètres → Intégrations → Téléphonie*, ADMIN, `voice_provider_config`: SID, Jasypt-encrypted auth token, caller number — saved only if Twilio lists that number on the account), an agent can « Appeler avec le numéro de l’agence » (`POST /api/v1/dossiers/{id}/calls/dial`): Twilio rings the agent's profile phone first (`user_profile.phone`, else 409 `AGENT_PHONE_REQUIRED`), then dials the client from the agency number (TwiML from `/api/v1/webhooks/twilio/voice/{token}/twiml`); `/dial-status` logs the call once through `CallLogService.logFor` in the agent's name (outcome, minutes rounded up, no recording), `/status` marks `AGENT_UNREACHED`. Every Twilio callback checks `X-Twilio-Signature` with the agency's token against `atlas.consent.public-base-url` + path. `TwilioVoiceClient` has no SDK (`twilio.api.base-url`; tests and journey 17 use a local fake Twilio).

**Settings (`/pro/parametres`, `account/`):** one route per section under `pages/settings/` (shell with left menu; section title/description come from the child route `data`). *Compte* (profil, préférences, notifications, sécurité) for everyone, *Agence* (informations, équipe) for admin/manager; *Plateforme → Accès API* (`acces-api-settings.component.ts`, ADMIN only: API keys shown once, usage statistics, webhooks, recent deliveries) for the public API `/api/public/v1/**`, which takes its agency from the `X-API-Key` (no `X-Org-Id` needed; a different one answers 403). Every public call is counted in `api_usage` by `ApiKeyAuthenticationFilter` (route grouped by Spring pattern, e.g. `GET /api/public/v1/dossiers/{id}`; 429 also counted in `rate_limited_count`); `GET /api/v1/developer/usage?days=7|30|90` (`ApiUsageStatsService`) gives totals, one point per day, top routes and per-key figures with the tier limit (`PublicApiRateLimitFilter.requestsPerMinute`), shown by `utilisation-api.component.ts`. Don't name a lazily loaded frontend file `api-*`: the dev proxy sends every path starting with `/api` to the backend. `GET /api/v1/me` returns the signed-in user (JWT claims) and agency name; name/e-mail stay in Keycloak, Atlas keeps the professional profile (`user_profile`: phone, bio, photo) and the agency contact details and logo (columns on `organization`), all through `AccountService` (images via `FileStorageStrategy`, validated like listing photos); account security links to the Keycloak account console (`AuthService.accountConsoleUrl()`, `null` for demo/manual tokens). `SettingsPageComponent` and `TeamComponent` are reused with route data (`sections`, `embedded`). Never show an integration as « Connecté » unless it is.

**Integrations (`integrations/`, *Paramètres → Intégrations*):** `IntegrationsService` derives every state from evidence: WhatsApp from `WhatsAppProviderConfig` + 7-day `OutboundMessageEntity` sends/failures + template statuses (admin/manager only); Mubawab/Avito XML feeds and per-member iCal agenda are `integration_feed` rows with a secret token served without auth at `/api/v1/portal/feeds/{token}.xml|.ics` (`FeedPublicationService`, explicit `orgId`, each read timestamped; « actif » = read in the last 48 h). Renewing a token kills the old URL. Besides the iCal subscription, each member can connect Google Agenda or Outlook (*Paramètres → Agenda*, `calendar/`): OAuth through the platform's client (`atlas.calendar.google|microsoft.client-id/secret`; a provider without them is not offered, `PROVIDER_NOT_CONFIGURED`). Since SF-15 lot 1.4 the calendar runs on the integrations core: connections are `integration_connection` rows (product `CALENDAR`, migrated from `calendar_connection` by V208), linked through `CalendarConnector` and the core's callback `/api/v1/portal/integrations/oauth/callback`, which sends calendar results back to `/pro/parametres/agenda?agenda=connecte|refus|erreur` (that URL must be registered at Google and Microsoft); `/api/v1/calendar/**` stays the agenda screen's API and delegates to the core; the old tables `calendar_connection`/`calendar_oauth_state` are unused until lot 1.6 drops them. `CalendarSyncService` (every 10 min, after linking and on demand; tokens, refusals and outages handled by `IntegrationTokenService`) pushes the member's appointments of the next 90 days as events (`calendar_event_link` + content hash: create, update, delete on cancel/reassign; recreated if deleted by hand), and stores the provider's busy times of the next 30 days (`calendar_busy_block`), which `VisitBookingService` removes from online visit slots; a revoked access becomes `A_RECONNECTER` (shown `RECONNECT` on the agenda screen); before a connection closes, `IntegrationCloseHook` lets the calendar remove its pushed events. Providers are `GoogleCalendarProvider` / `MicrosoftCalendarProvider` (no SDK; tests point them at a local fake server; journey 16 uses `e2e/parcours/faux-google-agenda.ts` on :8099). The agency admin enters its own Meta WhatsApp config (`WhatsAppConfigService`, `/api/v1/integrations/whatsapp/config`, ADMIN only): nothing is saved unless `WhatsAppMetaClient` reads the number with the token; secrets (`*_encrypted` columns: access token, per-agency webhook verify token, app secret) are encrypted by `EncryptedStringConverter` (Jasypt, `JASYPT_ENCRYPTOR_PASSWORD` must be set in prod and never changed) and never returned; `WhatsAppSecretsEncryption` encrypts legacy plaintext rows at startup; a phone number id serves one org only. Requests whose errors a screen shows itself pass `SILENT_HTTP_ERRORS` so the global interceptor does not toast them twice. **Integrations core (`integrations/connections/`, SF-15, lots 1.1-1.3):** one `integration_connection` row per linked account (`USER` or `ORG` scope, from `IntegrationApps.scopeOf(product)`), Jasypt tokens never returned, status changed only through `moveTo` (journal `integration_event`). An app plugs in by implementing `IntegrationConnector` (a test `@Component`, `support/FakeIntegrationConnector`, plays the editor). `IntegrationConnectionService` links (hashed one-time state, callback `/api/v1/portal/integrations/oauth/callback`), disconnects and closes forbidden or departed members' connections; `IntegrationTokenService.call` gives a valid token and turns editor refusals and outages into states (`A_RECONNECTER`, backoff, `EN_ERREUR` after 24 h). `IntegrationAccess` checks agency setting, Atlas suspension, early access/testers and `addon.integrations`. Routes: `/api/v1/integrations/catalog|connect|connections|members|settings` and platform `/api/v1/admin/integrations/**`; the calendar is on the core since lot 1.4. Screen (lot 1.5): *Paramètres → Intégrations* has tabs in the address (`?onglet=moi|agence`); « Mes connexions » shows the core's apps grouped by usage (`integration-apps.component.ts`, labels in `utils/integration-view.ts`, API `services/integration-connections-api.service.ts`) above WhatsApp, telephony and the feeds; « Agence » (`integration-agency.component.ts`, ADMIN, MANAGER read-only) allows or forbids apps and lists members' connection states; the editor's return `?connexion=` is announced on top.

**Agency brand (`branding/`, lot 4):** what clients see of an agency is its name, logo and contact details from *Paramètres → Informations* (`AgencyBrandService`, unfiltered reads, explicit `orgId`; colours stay Atlas's). Public page `/agences/<slug>-<key>` (`PortalAgencyController`, `/api/v1/portal/agences/{slugAndKey}` and `/{key}/logo`): only the random `organization.public_key` counts (`AgencyBrand.keyOf`), never the org id; new orgs get it in `@PrePersist`, older/SQL-inserted ones from `AgencyPublicKeys` at startup and after the demo seed. Listings carry `agency` (`PublicAgency`, null for private owners); `?agency=` filters the portal search to one agency. Client e-mails go through `AgencyEmailLayout.payload(orgId, text)` (`body` stays the plain text, plus `textBody`/`htmlBody`); printable documents use `AgencyDocuments.letterhead(orgId)` (logo embedded as data URI): compromis draft and `ListingSheetService` (`GET /api/v1/annonces/{id}/fiche`). Agency name and marketplace profile name are kept in sync both ways.

**Agency fee invoicing (`accounting/`, SF-25, lot 2.1):** not `billing/` (Atlas's own invoices to agencies). From a WON dossier and its mandate (`MandateRepository.findByDossierId`, agency's own), `FeeRequestService` prepares one `fee_invoice_request` per payer (shared fees: 50/50 by default, last share takes the remainder) with `fee_invoice_line`s; amounts in centimes, TVA 0/7/10/14/20 computed per line HALF_UP (`FeeAmounts`); the mandate's fee is read HT (open point). Atlas never numbers: `title()` is « Demande n° … » and the view carries « Demande de facture, ne vaut pas facture » until the accounting software returns `legal_number`; the Atlas reference `AT-<org>-<id>` is derived. Validation (`ADMIN`/`ACCOUNTANT` through `AccessPolicy`) needs an invoiceable `billing_party` (company: ICE of 15 digits) and a connected `ACCOUNTING` integration (else 409 `ACCOUNTING_NOT_CONNECTED`); sending comes in lots 2.2-2.3. An issued document (`ISSUED`, `PARTIALLY_PAID`, `PAID`, `CREDITED`) is frozen by the entity (`@PreUpdate`/`@PreRemove`, lines too) and, on PostgreSQL, by triggers (V211): only status and `paid_cents` move; corrections go through a credit note (`CreditNoteService`, a `CREDIT_NOTE` request linked by `credited_request_id`, never more than what is left to credit). `FeePaymentService` records payments on issued invoices; above the remainder a payment stays `REVIEW`, not counted. Services set `orgId` themselves. Routes under `@RequiresFeature(ADDON_INTEGRATIONS)`; no screen before lot 2.4. **Accounting software (lot 2.2):** `AccountingConnectionService` (`/api/v1/integrations/accounting/connection|mappings`, ADMIN; MANAGER reads) links one software per agency: the API key is the Jasypt token of an `integration_connection` (ORG, `ACCOUNTING`, account id `host/database`), the rest lives in `accounting_connection` (URL, database, JSON-RPC login, transport, company, lock dates, setup read as JSON). Nothing is saved unless the connector checks it first (refusal → 400 with code, outage → 503). Connectors implement `accounting/connector/AccountingConnector` (`AccountingRejection` = permanent, `AccountingUnavailable` = transient); `OdooConnector` (no SDK) uses JSON-2 for Odoo 19+ and JSON-RPC `execute_kw` for 17-18, version from `GET /web/version` else JSON-RPC. URLs go through `AccountingUrlPolicy` (https only, `WebhookTargets` internal-network refusal, re-checked before every call); `atlas.accounting.allow-local-urls` (or `setAllowLocal` in tests) lets the local fake Odoo through — never set it in production. Tests use `accounting/FakeOdooServer`. Mappings (`accounting_tax_mapping` dated, `accounting_journal_mapping` per `JournalUsage`, `accounting_fee_mapping` per `FeeKind`) only accept ids from the setup read; validating a fee request needs them (409 `ACCOUNTING_MAPPING_MISSING`).

**Subscription (`billing/`, lot 5):** tiers in `Plan` (Essentiel 690 / Agence 1 290 / Réseau 2 490 MAD HT per month, 3/10/30 users, extra user 99, −20 % annual, TVA 20 %), amounts in centimes. Access is derived from dates only (`SubscriptionAccess`: trial or paid period → 7-day grace → read-only), never switched by a job; `SubscriptionGuard` (after the tenant interceptor) answers 402 `SUBSCRIPTION_READ_ONLY` to agency writes, except billing, portal, webhooks, owner, `/api/v1/me`, user preferences and notifications. Agencies without a row are on trial from their organization's creation; `DEMO-` orgs (`atlas.billing.complimentary-org-prefixes`) and `PLATFORM` orgs are not billed. Transfer = invoice (`InvoiceService`, numbered per year under a row lock, lines frozen in `lines_json`) marked paid by the platform; card = Stripe Checkout through `StripeClient` (no SDK, form-encoded; tests point it at a local fake server) and signed webhooks (`StripeSignature`). Seller identity, RIB and Stripe keys come from `BillingSettings`; a payment method without its settings is not offered. On screen, a write button carries `appWriteAction` (`directives/write-action.directive.ts`): in read-only it is `aria-disabled` (still focusable), its click is stopped before any dialog and its tooltip gives the role-based reason; the state comes from `AgencyAccessService`, fed once by the subscription banner and switched by the interceptor on a 402. Put it on every new create/edit/delete button of the Pro space.

**Closing (`closing/`, phase 3):** `closing_condition` rows (party, due date, status, linked `TaskEntity`) are seeded when a dossier reaches `CRM_COMPROMISE_SIGNED` (after commit) or on demand; `ClosingReminderService` messages the client 7 and 2 days before a due date through `OutboundMessageService` (WhatsApp template `closing_condition_reminder`, else email; always `TRANSACTIONNEL` consent). `CompromisDraftService` builds a Moroccan sale-agreement draft in MAD from dossier data only (amounts in words via `MontantEnLettres`); missing data stays `[à compléter]`. After-commit listeners use a `TransactionTemplate` (REQUIRES_NEW) with the catch outside, never `@Transactional(REQUIRES_NEW)` + inner catch. *Conditions particulières* (`CompromisClauseService`, `compromis_clause`, `/api/v1/dossiers/{id}/closing/clauses`): the agent writes the agreed points, the brain LLM (`brain/document/clauses.py`, `POST /api/document/draft-clauses`, OpenAI, Claude (`brain/claude_client.py`), Cerebras (`brain/cerebras_client.py`, dev only) or Ollama, all off by default, 503 `LLM_UNAVAILABLE` without one) turns them into clauses without adding facts (`[à préciser]` where vague → `[à compléter]` on save); `/suggestions` writes nothing and flags every number absent from the points (`unsupportedNumbers`); only the clauses the agent saves (PUT replaces the list) enter the draft as « Conditions particulières ». Backend URL `brain.clauses` (`BRAIN_CLAUSES_URL`, defaults to the document URL; journey 18 uses `e2e/parcours/faux-brain-clauses.ts` on :8096).

**Client space (`clientspace/`, portail client):** the agent sends the client a personal link from the dossier tab *Espace client* (`/api/v1/dossiers/{id}/client-space`: invite WHATSAPP/EMAIL/LINK, revoke, reply, accept/decline appointment requests, request a survey); the client opens `/espace-client/<token>` without an account and calls `/api/v1/portal/espace-client/**` with the token in `X-Client-Token`. `client_auth_token.token` holds only the SHA-256 of the token (`ClientSpaceLinks`), plus a Jasypt copy to resend the link; one active link per dossier, 90 days (`customer-portal.link-validity-days`). Client side reads stay bound to the link's dossier and org (no `orgIdFilter` on portal paths, explicit checks, `OrgScope.as` for writes). Documents are visible only with `document.shared_with_client` (`PATCH /api/v1/documents/{id}/client-sharing`); messages are encrypted at rest; recommendations come from `annonce_dossier_match` (published listings), interest sets `replyIntent`; consents go through `ConsentementService` with client proof. `ClientSpaceNotifier` messages the client only with a granted TRANSACTIONNEL consent, checked before calling `OutboundMessageService` (a refused send would mark the request transaction rollback-only).

**Online visit booking (`visits/`, phase 4):** portal visitors book a visit on an agency listing (`/api/v1/portal/annonces/{id}/visit-slots` and `/visits`) within the agency's visit hours (`organization_settings.visits`, off by default, set in *Équipe*). Free slots = visit hours minus non-cancelled appointments of the agents (listing agent first). Booking creates the portal lead through `PublicLeadService.createLead(..., announce=false)` (no routing/auto-ack event), assigns it, creates the appointment and a `visit_booking` row whose unique `slot_key` (`agent|start`, nulled on cancel) blocks double booking. `VisitConfirmationService` sends WhatsApp `visit_booking_confirmation` or email after commit, with the `/visite/<token>` link. Owner listings are excluded.

**New-build programmes (module `module.neuf`):** page *Programmes neufs* (`/pro/programmes`, `/pro/programmes/:id`): `real_estate_program` → `program_lot` → `lot_reservation` for an agency dossier. Program counters (`totalLots`, `availableLots`, `minPrice`) are kept by the services; a pending reservation expires after 7 days (released at the next reservation of the lot) and can be cancelled (`/cancel`, lot back to AVAILABLE) or confirmed (lot SOLD). Published programmes (`status` ACTIVE via `/publish`, back to DRAFT via `/unpublish`) appear on the portal (`/programmes`, `/programmes/:id`; `/api/v1/portal/programmes`, `neuf/ProgramPublicService`, explicit org, view counted on the detail): 3D tours of programme and lots only as https links of the hosts in `neuf/VirtualTours` (400 `VIRTUAL_TOUR_REFUSED`), credit simulator computed on screen from the rate the buyer types (no rate invented), online reservation of an available lot (`PublicLeadService.createProgramLead`: consent + contact, `CRM_LEAD_BUY` dossier source PORTAIL, then `LotReservationService.reserveLot(…, "ONLINE")` in `OrgScope.as`, `AgencyAlert`; taken → 409). `GET /api/v1/programs/{id}/stats` gives counts only (views, online/agency reservations, sales). No automatic availability mailing exists: the showcase must not promise it.

**Listings (`Annonce`, lots 1-3):** declared characteristics are columns (`rooms`, `bedrooms`, `bathrooms`, `floor`, `year_built`, `furnished`, `property_condition`, `land_surface`, `features_json`: codes of `AnnonceFeature`; unknown code or condition → 400) — empty means « not stated », never a default; on update a field is cleared only when named in `clearFields`. The agency list category filter matches the code and its French label (`PropertyCategory.spellings`). The portal reads them through the public meta (columns before the legacy `meta.rooms`). `rules_json` holds the rental conditions read by Atlas (`AnnonceConditions`: pets, smoking, guarantor, charges, min lease, deposit, available from; wrong type → 400 `CONDITIONS_INVALID`, other legacy keys kept but never read or shown; shown only for RENT/RENTAL/LEASE/SEASONAL). Map: `latitude`/`longitude`/`location_precision`/`district`; the portal gets `meta.location` through `geo/PublicLocation` — `APPROXIMATE` (default) never sends the precise point (centre of its 0.003° grid cell, `PublicLocation.CELL`, zone of 300 m covering the cell; no per-listing offset that could be subtracted), `EXACT` only if the agent chose it. `POST /api/v1/annonces/geocode` (`geo/NominatimClient`, no SDK, `atlas.geocoding.*`, 1 req/s, cached; 503 `GEOCODING_UNAVAILABLE`) only proposes points, nothing is saved. Leaflet is loaded lazily by `components/listing-map`; labels and referentials live in `utils/annonce-referentials.ts`. Demo coordinates come from `gen_demo_seed.py` (approximate city/district points). Video and 3D tour are links only (no upload): `video_url` (YouTube/Vimeo, `VirtualTours.checkVideo`) and `virtual_tour_url` (hosts of `neuf/VirtualTours`), both 400 `VIRTUAL_TOUR_REFUSED` otherwise; on update absent = unchanged, empty = cleared; a video link must be a form the player embeds (watch?v=, youtu.be, /embed|/shorts, vimeo.com/<id>); the portal reads them from `meta.videoUrl|virtualTourUrl` and the frontend embeds them only through `components/media-embed` (`utils/embeds.ts`, same host lists, YouTube always `youtube-nocookie`). **Matching (lot 6):** `DossierSearchCriteria` also carries `roomsMin`, `bedroomsMin`, `petsRequired` (true only; null = indifferent), `districts` and a sector (`centerLat/centerLng/maxDistanceKm`, only valid all three together); `DossierMatchingService.toBien` sends what the agency declared (`rooms`, `declared_meuble|etat|equipements`, `district`, `latitude/longitude`, `pets_allowed` from `rules_json`) — absent means unknown, never a default. In `brain/match/engine.py` an equipment seen on photos counts 1.0, declared 0.9, only mentioned in the text 0.8; photos win over the declaration and a disagreement becomes an alert; a listing that refuses pets is excluded when the client has one (silence only warns); beyond twice the sector radius a listing is excluded (`distance`). The precise point of a listing stays inside the agency: reasons only give a distance. **Portal search (lot 7):** `?features=a,b` requires every known equipment code (`annonce.features_index` = `,code,` text kept by `Annonce.setFeatures` and caught up at startup by `AnnonceFeaturesIndex`, so LIKE works the same on H2 and PostgreSQL; unknown codes are ignored); `?minLat&minLng&maxLat&maxLng` (all four, ≤5° wide, else 400 `BOUNDS_INCOMPLETE|BOUNDS_INVALID`) is rounded outward to the same 0.003° grid by `AnnonceService.MapBounds`, so a search reveals no more than the published cell; no screen sends the zone yet. The agency list takes `priceMin|priceMax`; `AnnonceResponseV2` carries the declared characteristics, location and video/3D links.

**Listings, agency screens (`listing/`, `pages/annonces/`):** the list has two views chosen by the user and kept on the device (`localStorage` `atlas.annonces.affichage`): list with preview (default) or cards. `GET /api/v1/annonces/work?ids=` gives what is left to do on a page of listings (`utils/listing-todo.ts` writes the sentence), `GET /api/v1/annonces/{id}/activity` the coming visits, portal requests and marketplace mandate. `POST /api/v1/annonces/assist/checks` and `/assist/description` run fraud, duplicate and text suggestion while typing and save nothing (absent result = data missing or brain down). `annonce.to_check` (filter `toCheck=true`, screen `/pro/annonces/a-verifier`) is kept by the entity (`TrustSignals`): duplicate or fraud signal not yet approved by a manager (`/trust/override`, any signal); never write it by hand. Fraud thresholds are sale prices per m²: `FraudRequest.transaction` tells the brain a rental, whose rent is never compared to them. Analyses start after commit (`AnnonceService.triggerAnalyses`). An archived listing is nobody's duplicate.

**Pro dashboard (`DashboardKpiService`):** three figures, each named after what it counts: *Annonces publiées* (stock), *Dossiers à traiter* (status NEW, stock), *Nouveaux dossiers* (created in the period vs the previous period of the same length; no percentage when the previous one is empty). No invented figure or curve on any screen (portal and showcase figures come from `GET /api/v1/portal/overview`, shown only above a threshold). Lead sources are displayed through `utils/lead-source.ts`, never as raw codes.

**Reports page (`ReportingService`, `/pro/reports`):** every figure comes from the agency's dossiers of the period; an indicator with nothing to measure is `null` (shown « — »), never 0, and no rate below 5 dossiers. Dossiers count for their assignee (`assignedTo`; a `null` agent row holds the unassigned ones); time to win comes from `dossier_outcome`. Screen, CSV and PDF share `utils/report-view.ts`.

**Flyway in production:** see ADR 0007 (proposed) before touching `spring.flyway` for `prod`/`staging`/`elk` or the deploy job; `scripts/db/flyway_prod_check.py` compares a database's history with the repo (read-only).

**Pro menu (`layout/navigation.ts`):** one definition (`NAV_GROUPS`: label, route, icon, hint, visibility by role/module, badge) renders the sidebar, the mobile drawer (bottom-bar « Plus » opens it) and the command-palette « Navigation » entries. Same label in menu, tooltip, aria-label, palette and page header; add a page there, not in the template. Admin-only screens (`observability`, `workflow-admin`) and manager screens (`reports`, journey, win/loss) also carry a `RoleGuard`; report endpoints never accept another org's `orgId`.

**Agency modules (`entitlement/`):** `@RequiresFeature(Feature.X)` on a controller returns 403 `FEATURE_DISABLED` when the module is off for the org (`feature_flag`; no row = enabled; `core.*` always on). Webhooks from providers use `@SkipFeatureCheck`.

**Platform console (`platform/`, SF-26, lots 1-4):** screens of the Atlas team live under `/plateforme` (`pages/plateforme/plateforme.routes.ts`), not `/pro`. Every write route under `/api/v1/admin/**` (except `organization/settings`) and `/api/v1/system/config` must carry `@PlatformAction("CODE", org/target/reason = SpEL)`: `PlatformActionAspect` runs the action and writes its `platform_journal` row in one transaction (nothing on an exception or a non-2xx `ResponseEntity`); `PlatformActionBackendE2ETest` fails on a route without it. Never put a secret or personal data in those expressions, and add the French label in `journal-actions.ts`. `MODERATOR` (realm role, no agency role) only opens the to-do list, verifications, owner moderation and reported listings; on screen `isPlatformOnly(auth)` switches off every agency call of the layout. Suspending an organization fills `organization.suspended_at` and changes no other status: `SuspensionGuard` answers 403 `ORG_SUSPENDED`; any new public read of agency data must exclude `SuspendedOrganizations.orgIds()` / `isSuspended(orgId)` (no cache, an empty set is the normal case). In `MarkedRows`, `suspended_at` and `platform_held_at` stay null. Agencies are created only by `AgencyCreationService` (`POST /api/v1/admin/agencies`, also accepts an `agency_request` from the public `/signup`): database first, then the account through `AgencyAdminDirectory` (Keycloak; mock when `mock-auth-enabled`), which is removed if the transaction rolls back; the old `/api/v1/admin/provisioning` is superseded. A `SUPER_ADMIN` reaches another org's data only with an open support access (`SupportAccessService`, 60 min, reason, read-only): `SupportAccessGuard` answers 403 `SUPPORT_ACCESS_REQUIRED` / `SUPPORT_READ_ONLY`, and `SupportAccessBackendE2ETest` sweeps every GET route. Front: `services/support-access.ts` decides the `X-Org-Id` (`organizationFor`, same exempt prefixes as the guard) and bypasses the service-worker cache; entering and leaving reload the page (`PAGE_LOADER`). Reported listings (`ReportedListingService`, `/api/v1/admin/reported-listings`, one entry per listing): Atlas dismisses private owners' reports only, and can suspend any reported listing by filling `annonce.platform_held_at` (a `PLATFORM_HOLD` publication blocker no override lifts; agency: released by Atlas then republished by the agency; private owner: back through moderation, whose approval releases it). What an advertiser reads is signed « Équipe Atlas » (`AnnoncePublicationService.ATLAS_TEAM`, also the JPA auditor for `/api/v1/admin/**` writes by the Atlas team); the person stays in the journal. The console home `/plateforme/a-traiter` (`PlatformTodoService`, `GET /api/v1/admin/todo`) stores nothing: a new queue for the Atlas team adds a kind there, with its label and route in `accueil.component.ts`. `PlatformSettingsStatus` (`/plateforme/reglages`) says which server settings are filled, never their value: list any new server key there. Per-agency settings (modules, messages, request limit) live on the agency sheet. `/api/v1/system/config` has no screen on purpose: nothing reads those values.

**Outbound messaging:** Outbox pattern with retry/DLQ for WhatsApp, email, SMS. `POST /api/v1/outbound/messages` (an agent) needs a `dossierId` of the agency and a recipient who is a contact of that dossier (`OutboundMessageService.requireDossierRecipient`), so the consent checked is that client's; internal senders call the service directly. Inbound provider callbacks live only under `/api/v1/webhooks/**` with a mandatory signature (the old `/api/webhooks/**` email/SMS/Twilio routes were removed in lot T4). A client's WhatsApp reply to an appointment reminder (OUI / ANNULER / REPORTER) goes from `WhatsAppMessageProcessingService` to `ConversationStateManager.handleClientReply`. DocuSign Connect posts to `/api/v1/webhooks/docusign` (`esign/DocuSignWebhookController`): HMAC `X-DocuSign-Signature-1` mandatory (`DOCUSIGN_CONNECT_HMAC_KEY`, nothing accepted without it), agency taken from the envelope, never from the body.

**Activities and tasks:** a dossier activity (`/api/v1/activities`) is edited or deleted by its author, a manager or the admin only (the timeline hides the menu otherwise); a task's `dossierId` must belong to the agency. `lead_activity` has no `org_id`: reads go through the (filtered) dossier first.

**Platform operations and exports:** replication setup, whole-cache invalidation and region replication status are `SUPER_ADMIN`; the full agency data export (`/api/v1/data-export`, table without agency filter) is the agency ADMIN's and every read checks the org. Outgoing webhooks are delivered to one agency only (`WebhookService.triggerWebhookForOrg`, `triggerWebhook` uses `TenantContext`; nothing is sent without an agency). Scheduled reports live only in `/api/v1/scheduled-reports`.

**Agency referentials and custom workflows:** `/api/workflow-admin/referentials` writes are ADMIN only (reads stay open to members). A `WorkflowDefinition` is always created or edited as a draft: publish (`validateWorkflowStructure` + `WorkflowService.validateAgainstSystem`: only status codes of the case type's standard workflow, moves between existing states) and activate (one active per case type; refused with 409 `WORKFLOW_STRANDS_DOSSIERS` if open dossiers sit in a removed status) only through their routes; out-of-order steps answer 409. The screen *Règles et modèles → Règles des dossiers* (`workflow-rules.component.ts`) starts from `POST /definitions/from-system/{caseType}` (copy of the standard workflow, labels from `CASE_STATUS`) and goes back with `POST /definitions/{id}/deactivate`; the platform workflow templates use other status codes and must not be instantiated for agency dossiers. The same screen has a graph view (`workflow-graph/`, positions stored as `positionX`/`positionY` in `statesJson`), a move panel (`transition-rule-form/`) whose `actionsJson` (`CREATE_TASK`, `SEND_EMAIL`, validated by `workflow/TransitionActions` on save and publish) are run after commit by `workflow/TransitionActionRunner` from the agency's active definition (one `REQUIRES_NEW` transaction per action, e-mail only with a granted TRANSACTIONNEL e-mail consent), and « Tester les règles » (`workflow-preview/`, `POST /api/v1/workflow/simulations` with `role`, result `moves` with French reasons). A move with `requiresApproval: true` makes an agent's `PATCH /dossiers/{id}/status` answer 202 with a `status_change_request` (`workflow/approval/`, checked first by `WorkflowValidationService.checkTransition` without recording; one pending per dossier); managers/admin move directly and decide through `/api/v1/status-change-requests/{id}/approve|reject` (approve re-applies the move in the manager's name, stale if the dossier moved), the author can `/cancel`; screen *Passages à valider* (`/pro/validations`) and the dossier status card; `GET /transitions` gives `needsApproval` per option. Platform templates live in org `SYSTEM` (visible through `orgIdFilter`, never editable by an agency). `TenantContext.getUserId()` falls back to the JWT subject when nothing was set (nothing sets it in HTTP requests). Platform administration (`/api/v1/system/config`, `/api/v1/admin/rate-limits`, `/api/v1/admin/provisioning`) is `SUPER_ADMIN` only; network/security/performance settings are written only through their own routes (validation, encryption); a completed provisioning is not re-run (409). `RedisConnectionFailureException` answers 503 `CACHE_UNAVAILABLE`. Outgoing webhook URLs never target the internal network (`WebhookTargets`: checked at creation and before each delivery). Custom domains (`custom_domain_mapping`, unfiltered) are always looked up with the agency (`CustomDomainService.ownDomain`); DNS verification reads the real TXT record and never marks SSL active (the platform does, through the white-label SSL route). CSV lead import creates each dossier through `DossierService.create`. `message_template`/`suggestion_template` rows are the agency's or shared (`default`): read by id only through `SmartSuggestionsService.visibleTemplate`. Metabase embed links last at most one hour and are refused (503) without a real `metabase.secret-key`. Integration connection tests never report a connection they did not make. The legacy `/api/ml/**` routes require `SCOPE_*` authorities the app never grants: closed to every role (`ConversionModelRoutesBackendE2ETest`).

**Caching:** Two-tier — Caffeine (in-process L1) + Redis (distributed L2).

**Observability:** Structured logging (Logstash encoder), Prometheus metrics, Grafana dashboards, `X-Correlation-Id` header for request tracing.

### Database
- **PostgreSQL 16** in Docker/staging/prod; **H2** for local dev and unit tests
- Multi-tenant `org_id` on all tables
- **Flyway migrations are split into three folders** under `backend/src/main/resources/db/`:
  - **`migration/`** — cross-database base migrations (V1–V212 at time of writing). Must be portable between H2 and PostgreSQL: standard SQL only, no partial indexes, no GIN/GiST, no PL/pgSQL, no `ON CONFLICT`; use the `${json_type}` placeholder for JSON/JSONB columns.
  - **`migration-postgres/`** — PostgreSQL-only optimizations (V100–V107+): partial indexes, GIN/full-text, PL/pgSQL, upserts.
  - **`migration-h2/`** — H2-only variants (V200+) for cases where the base migration cannot be made portable. Do NOT put H2-specific DDL in the base `migration/` folder.
- **Next available version numbers:** V213+ (highest is `V212__Accounting_connection.sql`; `V211__Fee_invoice_issued_lock.sql` is in `migration-postgres/`; V200 and V201 are taken in `migration-h2/`). V140, V143, V144 are also unused slots but out-of-order migrations are risky — prefer V181+. The old V139 duplicate has been resolved: `V139__Add_whatsapp_quota_tier_and_cost_tracking.sql` stayed, the other was renumbered to `V142__Add_reminder_strategy_to_appointment.sql`.
- In production the DB may have additional migrations applied outside this repo; always check before picking a version number: `SELECT version FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5`.

### Spring Profiles
- `local` — H2, no external deps
- `dev` — H2 with seed data (`SeedDataLoader`: ORG-001/ORG-002) plus the business demo seed `db/demo/demo-seed.sql` (`DemoSeedLoader`, disable with `atlas.demo.seed-enabled=false`): 10 agencies `DEMO-*`, 10 owners `OWN-DEMO*`, 20 properties, one-click demo accounts on `/login`. Never edit the seed or `frontend/src/app/pages/login/demo-accounts.ts` by hand: regenerate both with `scripts/demo/gen_demo_seed.py`. Doc: `docs/atlas-immobilier/03_technique/18_donnees_demo.md`
- `test` — H2 (auto-applied by JUnit)
- `staging` / `prod` — PostgreSQL (requires `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` env vars)
- `e2e-h2-mock`, `e2e-postgres-mock`, `e2e-h2-keycloak`, `e2e-postgres-keycloak` — E2E test profiles

### Frontend Structure (`frontend/src/app/`)
- **pages/** — Route-level lazy-loaded modules (dashboard, annonces, dossiers, login, search, workflow-admin)
- **components/** — 80+ reusable components (kanban, calendar, activity timeline, command palette, WhatsApp UI, notifications, filters)
- **design-system/** — DS primitives (`ds-button`, `ds-card`, `page-header`, `filter-bar`, …), exported via barrel `design-system/index.ts`
- **services/** — API services, auth, offline mode, theme, notifications, keyboard shortcuts
- **guards/** — AuthGuard for route protection
- **interceptors/** — HTTP interceptors (auth token, org-id, correlation-id)

### Frontend — Design System rules (enforced)

- **`@angular/material` imports are forbidden in app code** (lint-enforced; see commit `c2fb0c4`). Use DS primitives from the barrel `src/app/design-system/index.ts` instead of `mat-*`.
- **SCSS:** use `var(--ds-*)` tokens; no hex colors, no new `var(--at-*)` / `var(--color-*)` outside the DS semantic bridge, no new `src/styles/_atlasia-*.scss` files.
- **Every page** has `class="pro-page ds-form-stack"` as its root and starts with `ds-page-header` (eyebrow, `titleBefore` + one copper italic word in `titleAccent`, `description` and/or `count`, actions in the `actions` slot; `eyebrowLink` turns the eyebrow into the way back to the parent page). Margin, width and the list tools (`pro-bar`, `pro-tool`, `pro-view`, `pro-filters`, `pro-active`/`pro-chip`, `pro-split`, `pro-rows`/`pro-row`, `pro-pages`) live in `src/styles/_pro-page.scss`: don't set a page padding or max-width in a component, and give buttons their icon with `prefixIcon`.
- **Pro Space (`/pro/...`):** prefer `ds-card` over `mat-card` for new content wrappers.
- **Verify locally:**
  ```bash
  cd frontend
  npm run lint:ds-colors         # chains ds-scss + ds-css + ds-legacy-vars
  npm run lint:ds-scss -- --fail # CI-strict mode
  ```
- **Plan of record:** `frontend/docs/design-system-migration-plan.md`; detailed rules: `.cursor/rules/design-system-migration.mdc`.

### Default Ports
Frontend: 4200 | Backend: 8080 | Keycloak: 8081 | Adminer: 8082 | PostgreSQL: 5432 | Redis: 6379 | Elasticsearch: 9200 | Kibana: 5601 | Prometheus: 9090 | Grafana: 3000 | Nginx: 80/443

### Production URLs (via Nginx reverse proxy + Cloudflare)
- `afroware.app` — Frontend (Angular) + Backend API (`/api/`, `/actuator/`)
- `api.afroware.app` — Backend API (direct access)
- `identity.afroware.app` — Keycloak (IAM/OIDC)
- `db.afroware.app` — Adminer (database admin)
- `grafana.afroware.app` — Grafana (monitoring dashboards)
- `logs.afroware.app` — Kibana (log explorer)

SSL is terminated by Cloudflare (Full Strict mode) with Origin certificates mounted at `/etc/ssl/cloudflare/` on the server.

## Code Style

- **EditorConfig** enforced: UTF-8, LF endings, 4-space indent for Java/XML, 2-space for TS/JS/YAML/JSON
- **Java:** Spring Boot conventions; entities extend `BaseEntity`; DTOs use Request/Response + Mapper pattern
- **TypeScript:** Strict mode; Angular ESLint; component prefix `app-`; HTTP services named `*-api.service.ts`
- **Tests:** Co-located with source (`.spec.ts` for Angular, `*Test.java` for Java)
- **XSS:** never pass data to `bypassSecurityTrustHtml` without `utils/escape-html` first (search highlighting, line breaks, `ds-table` cells)

## E2E Testing

### Backend E2E Tests

Located in `backend/src/test/java/com/example/backend/` with filenames `*BackendE2ETest.java`.

**Test Data Builder:** Use `BackendE2ETestDataBuilder` (injected via `@Autowired`) for creating test data with proper tenant/relationship setup:
```java
@Autowired private BackendE2ETestDataBuilder testDataBuilder;

// Fluent builders: annonceBuilder(), dossierBuilder(), partiePrenanteBuilder(),
// messageBuilder(), appointmentBuilder(), consentementBuilder(), notificationBuilder()
Annonce annonce = testDataBuilder.annonceBuilder()
    .withTitle("Test Property").withType(AnnonceType.SALE)
    .withPrice(new BigDecimal("350000")).withCity("Paris")
    .withPhotos().withRulesJson().persist();

Dossier dossier = testDataBuilder.dossierBuilder()
    .withAnnonceId(annonce.getId()).withLeadName("John Doe")
    .withStatus(DossierStatus.NEW).withInitialParty(PartiePrenanteRole.BUYER)
    .persist();
```
Cleanup is automatic via `@AfterEach` in base test classes, or call `testDataBuilder.deleteAllTestData()`.

**Data invariants and transition matrix (test strategy lot T1):** after every backend E2E test, `BaseBackendE2ETest` flushes and runs `invariants/DataInvariants` (SQL rules that must return no row); a bug fix on data adds its rule plus a case in `DataInvariantsBackendE2ETest`. A test that breaks data on purpose carries `@SkipDataInvariants("reason")`. Test fixtures must stay coherent: a status set by hand goes with its `status_code`, its projection and, if history exists, a matching history row. `workflow/TransitionMatrixBackendE2ETest` is generated from `DossierWorkflowCatalog`: a new state requirement must be declared in the catalog (`State.requires`) and the matrix told how to satisfy it. After-commit effects are tested in `TransitionEffectsBackendE2ETest` (`@Transactional(NOT_SUPPORTED)`, test org deleted after). Prefer `asUser(org, sub, roles)` (real authorities) over `jwtAs` to test rights. `scripts/tests/untested_routes.py --check` fails CI on a new write route without a test (`--update` after adding tests); it expands test path constants (`BASE + "/x"`) and the literal tail of paths built with a variable in the middle (`"/dossiers/" + id + "/closing"` then `base + "/init"`). Every write route has a test since lot T4. `scripts/tests/routes_sans_ecran.py` lists the backend controllers no reachable screen calls (« aucun appel », « non branché ») and screen calls to routes the backend lacks; the reviewed inventory is `docs/atlas-immobilier/03_technique/19_inventaire_ecrans.md` — a new API meant for agencies ships with its screen, or is listed there.

**Tenant isolation (lot T2):** `orgIdFilter` has `applyToLoadByKey = true`, so `findById`/`em.find` honour the agency filter too; entities without `BaseEntity` (e.g. `OrganizationSettings`) and routes taking `{orgId}` must check it against `TenantContext` themselves (only `SUPER_ADMIN` acts for another org, through `/api/v1/admin/**` or a support access). `/api/v1/admin/**` is platform-only (`SUPER_ADMIN`) except `/api/v1/admin/organization/settings`. `security/TenantIsolationSweepBackendE2ETest` enforces all of this on every route read from Spring; in tests, flush and clear the session after seeding before calling as another agency (the session cache ignores filters). `support/AgencyStates` puts an agency in read-only or turns a module off for action tests. Identity always comes from the JWT: `AuthenticatedUserHeaderFilter` overwrites any client `X-User-Id`; never take an org or user from a request attribute, body or header other than the validated `X-Org-Id`. Native/free SQL (`custom-queries`) bypasses the agency filter, so it is platform-only.

**Mock JWT for E2E tests:** Use `createMockJwt(orgId, subject, roles...)` from `BaseBackendE2ETest`.

### Frontend E2E Tests (lot T3 : parcours)

Playwright tests live in `frontend/e2e/parcours/` (config `playwright.parcours.config.ts`; `playwright.config.ts` re-exports it): `00` public portal accessibility (`@a11y`) and twenty-three user journeys (agent lead won, lost with reason, manager bulk assign + "my dossiers", listing published, visitor books a visit, owner mandate, compromis, subscription by transfer, read-only agency, mobile 390 px, admin API access, new-build programme, admin dossier rules, programme online: 3D tour, credit simulator, online lot reservation, move approved by a manager, Google calendar connected, call through the agency's Twilio number, compromis special clauses drafted by the AI, agency suspended then reactivated by the platform, agency requested, created and consulted through a support access, reported listing suspended by Atlas, platform to-do list and settings, project, property, visit and notes from the dossier page). The old suite was removed (see `frontend/e2e/README.md`).
- Needs the backend with `--spring.profiles.active=dev,e2e-h2-mock` (order matters: `dev` brings the demo seed, `e2e-h2-mock` runs Flyway through `E2eFlywayConfig`, accepts demo tokens, no rate limit, fake RIB), the `brain` service on :8000 (`API_KEY=change-me-in-production`, light deps) and `ng serve` proxied to the backend; `PARCOURS_BACKEND_LOG` = backend log path (journey 6 reads the OTP there). Use `localhost`, not `127.0.0.1` (CORS).
- `support.ts`: `connecter(page, sub | account)` (demo token in localStorage, guided tours marked seen), `apiPour(...)` → `Api` (`get`, `send`, `raw`, `nouveauLead`, `annoncePubliee`), `agenceNeuve(prefix)` (fresh non-`DEMO-` agency, on trial), `choisir(zone, group, option)` (radiogroup or fieldset), `sansViolationAxe(page, zone)` (WCAG 2.1 AA, light **and** dark), `codeOtp`. Seed `db/e2e/V903` = agency `PARC-LECTURE` in read-only.
- Rules: role/label selectors only, no `if (await …isVisible())`; act on screen, then re-read the state through the API; axe on every final screen; journeys replay without cleanup (timestamped names, fresh agency).
- CI: `.github/workflows/frontend-e2e-tests.yml` (Chromium on every PR, Firefox/WebKit nightly). `npm run e2e` (Chromium), `npm run e2e:ui`, `npm run e2e:a11y`.

## CI checks

- Maven in CI goes through `.github/maven/settings.xml` (Google mirror of Central, which blocks GitHub runners for 30 minutes); `MAVEN_ARGS` uses a path relative to `backend/`.
- `security-scan.yml`: Trivy (Java, Python, secrets) and `npm audit --omit=dev` fail on a known HIGH/CRITICAL flaw. An accepted one goes in `.trivyignore` with its reason. CodeQL results are refused by GitHub while the repository's default CodeQL setup is on.
- Backend coverage thresholds are in `backend/pom.xml` (`mvn jacoco:check`); Lighthouse thresholds in `frontend/lighthouserc.json`.
- The production build puts each language in `dist/frontend/browser/<lang>`; after a change to `infra/nginx.conf` or the output path, run `scripts/tests/nginx_site.sh`.
- Keep `@angular/build` / `@angular/cli` at 21.2.9 until a newer one lets `ng test --watch=false` exit (21.2.33 hangs).
- Keep `shepherd.js` at 13.x (MIT): 15.x is AGPL-3.0, refused by `dependency-review`.
- Routes are lazy (`loadComponent`): never import a page statically in `app.routes.ts`.

## Serialization Conventions

- **Timestamps:** `LocalDateTime` serializes without milliseconds (`2024-01-15T10:30:00`). In tests, use `startsWith()` or `exists()` matchers instead of exact timestamp comparison.
- **Enums:** Always serialize as uppercase (`"SCHEDULED"`, `"EMAIL"`). Do not override `toString()` on enums — Jackson uses `name()`.
- **JPA Auditing:** Enabled via `@EnableJpaAuditing`. Entities with `@CreatedBy`/`@LastModifiedBy` get auditor from JWT subject. Entities using this: Dossier, Annonce, AppointmentEntity, ActivityEntity.

## H2 vs PostgreSQL Gotchas

- H2 uses `JSON` type, PostgreSQL uses `JSONB` — use `@JdbcTypeCode(SqlTypes.JSON)` with `columnDefinition = "jsonb"` for portable mapping
- PostgreSQL is case-sensitive; H2 is configured with `MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`
- Avoid `JOIN FETCH` with `Pageable` — causes in-memory pagination. Use `@EntityGraph`, two-query approach (paginated IDs then fetch), or DTO projections instead
- PostgreSQL partial indexes (outbound message processing) are not available in H2
- Run both profiles before committing: `mvn verify -Pbackend-e2e-h2 && mvn verify -Pbackend-e2e-postgres`

## Frontend Bundle Notes

CommonJS dependencies explicitly allowed in `angular.json`: `lodash`, `jspdf`, `html2canvas`, `dompurify`, `canvg`. Heavy deps (`jspdf`, `html2canvas`) are lazy-loaded via dynamic `import()` to minimize initial bundle size.

Bundle analysis: `cd frontend && npm run build -- --stats-json && npx webpack-bundle-analyzer dist/frontend/stats.json`

## Prerequisites

- **Java 25** (see top of file for `JAVA_HOME` setup)
- **Maven 3.6+** (wrapper `mvnw` at project root)
- **Node.js 18+** and npm
- **Docker & Docker Compose** (for infrastructure and PostgreSQL E2E tests)
- **Python 3** (only if touching `ml-service/` or `brain/`)
