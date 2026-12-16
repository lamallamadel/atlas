# Matrice de traçabilité : exigences, specs et tests

> **Type** : Référence (générée)  
> **Statut** : Validé  
> **Source de vérité** : Oui, pour le rattachement des tests aux domaines  
> **Responsable** : Adel  
> **Dernière vérification** : générée sur `master` au commit `3a6be362`  
> **Dépendances** :  
- `02_fonctionnel/01_exigences.md` (priorités), `02_fonctionnel/specs/` (exigences et états)  
- `02_criteres_acceptation.md` (critères reliés à un test précis)

<!-- Fichier généré par scripts/docs/generer_matrice_tracabilite.py : ne pas modifier à la main. -->

Cette matrice relie chaque domaine fonctionnel à ses exigences et aux tests qui le couvrent. Le rattachement se fait **par domaine**, à partir du nom et du chemin des tests : il montre où chercher et où il n'y a rien, il ne prouve pas qu'une exigence précise est testée. Les critères reliés à un test nommé sont dans `02_criteres_acceptation.md`.

Pour la mettre à jour : `python3 scripts/docs/generer_matrice_tracabilite.py`.

## 1. Vue d'ensemble

| Domaine | Spec | Exigences (livrées / total) | Tests backend (classes, cas) | Specs Vitest | Parcours Playwright |
|---|---|---|---|---|---|
| Dossiers et CRM de l'agence | — | non numérotées | 50 classes, 363 cas | 29 | 8 |
| Pipeline démo B2B | — | non numérotées | 1 classes, 4 cas | 1 | 0 |
| Portail public | SF-01 | 12 / 12 | 5 classes, 19 cas | 9 | 2 |
| Vitrine B2B | SF-02 | 6 / 6 | 0 classes, 0 cas | 8 | 0 |
| Publication des annonces | SF-05 | 13 / 13 | 21 classes, 193 cas | 20 | 1 |
| Propriétaire et bourse aux mandats | SF-06 | non numérotées | 7 classes, 49 cas | 5 | 1 |
| Document et signature du mandat | SF-07 | 10 / 11 | 12 classes, 59 cas | 12 | 3 |
| Modules, paliers et abonnement | SF-08 | non numérotées | 5 classes, 26 cas | 4 | 2 |
| Messagerie WhatsApp et SMS | SF-09 | 12 / 14 | 30 classes, 299 cas | 9 | 0 |
| Assistants IA | SF-10 | 12 / 12 | 11 classes, 50 cas | 2 | 1 |
| Coop Habitat | SF-11 | non numérotées | 2 classes, 7 cas | 1 | 0 |
| API publique et espace client | SF-12 | 13 / 14 | 8 classes, 37 cas | 2 | 1 |
| Marque blanche | SF-13 | 5 / 7 | 4 classes, 20 cas | 3 | 0 |
| Parrainage et affiliation | SF-14 | 0 / 21 | 1 classes, 8 cas | 1 | 0 |
| Socle des intégrations | SF-15 | 0 / 17 | 0 classes, 0 cas | 1 | 0 |
| Agenda Google et Outlook | SF-16 | 4 / 11 | 2 classes, 3 cas | 2 | 0 |
| E-mail Gmail et Outlook | SF-17 | 0 / 16 | 0 classes, 0 cas | 0 | 0 |
| Import des contacts | SF-18 | 0 / 9 | 0 classes, 0 cas | 0 | 0 |
| Fichiers Drive et OneDrive | SF-19 | 0 / 9 | 0 classes, 0 cas | 0 | 0 |
| API publique ouverte, Zapier et Make | SF-20 | 0 / 17 | 0 classes, 0 cas | 0 | 0 |
| HubSpot | SF-21 | 0 / 10 | 0 classes, 0 cas | 0 | 0 |
| Google Sheets | SF-22 | 0 / 7 | 0 classes, 0 cas | 0 | 0 |
| Slack et Teams | SF-23 | 0 / 7 | 0 classes, 0 cas | 0 | 0 |
| Notion | SF-24 | 0 / 6 | 0 classes, 0 cas | 0 | 0 |
| Comptabilité de l'agence | SF-25 | 0 / 22 | 0 classes, 0 cas | 0 | 0 |
| Isolation des agences et sécurité | — | non numérotées | 14 classes, 109 cas | 9 | 1 |

## 2. Points d'attention

- **Vitrine B2B** : 6 exigence(s) livrée(s) sans test backend ni parcours Playwright rattaché ; seules 8 specs Vitest, qui ne tournent pas en CI.
- Les specs Vitest du frontend ne tournent pas en CI tant que le job « Frontend Tests » utilise Node 18 (voir `01_plan_qualite_tests.md`).

## 3. Détail par domaine

### Dossiers et CRM de l'agence

Exigences non numérotées (spec à écrire ou parcours UC dans la spec).

Tests backend : `AppointmentBackendE2ETest` (27), `AppointmentReminderIntegrationTest` (2), `CompleteWorkflowBackendE2ETest` (4), `DossierBackendE2ETest` (19), `DossierCaseTypeWorkflowBackendE2ETest` (7), `LeadActivityBackendE2ETest` (2), `TaskAndActivityActionsBackendE2ETest` (3), `CallLogBackendE2ETest` (7), `ClosingBackendE2ETest` (5), `CompromisClausesBackendE2ETest` (4), `MontantEnLettresTest` (3), `AppointmentControllerTest` (27), `DossierAssignmentBackendE2ETest` (5), `DossierControllerTest` (19), `DossierListFilterBackendE2ETest` (4), `DossierMatchingBackendE2ETest` (9), `DossierScopeBackendE2ETest` (6), `DossierWhatsAppReplyBackendE2ETest` (6), `PartiePrenanteControllerTest` (24), `DocumentWorkflowActionsBackendE2ETest` (4), `DossierAndAiActionsBackendE2ETest` (3), `DossierLossReasonBackendE2ETest` (2), `DossierStatusActorBackendE2ETest` (1), `DossierWorkspaceBackendE2ETest` (3), `DossierSourceTest` (5), `PartiePrenanteRoleTest` (5), `DataInvariantsBackendE2ETest` (13), `DossierOutcomeBackendE2ETest` (5), `DossierOutcomeClosedTest` (1), `AppointmentReminderReplyBackendE2ETest` (2), `DossierRepositoryCountOptimizationIntegrationTest` (8), `DossierRepositoryTest` (21), `DossierScopeGuardTest` (4), `DossierMatchingServiceTest` (13), `DossierServiceTest` (30), `ScheduledWorkflowActionServiceTest` (2), `VisitBookingBackendE2ETest` (14), `AgencyWorkflowEditorBackendE2ETest` (3), `DossierWorkflowCatalogTest` (5), `ReferentialAdminActionsBackendE2ETest` (7), `StatusChangeApprovalBackendE2ETest` (4), `SystemTransitionGuardTest` (3), `TransitionEffectsBackendE2ETest` (3), `TransitionMatrixBackendE2ETest` (2), `WorkflowActionDispatcherTest` (2), `WorkflowDefinitionActionsBackendE2ETest` (9), `WorkflowGraphEditorBackendE2ETest` (3), `CreateTaskActionHandlerTest` (1), `ScheduleActionHandlerTest` (1), `SendEmailActionHandlerTest` (1).

Specs Vitest : `activity-timeline.component.spec.ts`, `appointment-api.service.spec.ts`, `appointment-form-dialog.component.spec.ts`, `appointment-labels.spec.ts`, `dossier-api.service.spec.ts`, `dossier-assignee-card.component.spec.ts`, `dossier-bulk.service.spec.ts`, `dossier-calls-voice.spec.ts`, `dossier-calls.component.spec.ts`, `dossier-client-space.component.spec.ts`, `dossier-closing.component.spec.ts`, `dossier-conversion-score.component.spec.ts`, `dossier-create-dialog.component.spec.ts`, `dossier-create.component.spec.ts`, `dossier-criteria-form.component.spec.ts`, `dossier-detail.component.spec.ts`, `dossier-filter-api.service.spec.ts`, `dossier-next-actions.component.spec.ts`, `dossier-status-card.component.spec.ts`, `dossier-workspace.spec.ts`, `dossiers.component.spec.ts`, `kanban-board.component.spec.ts`, `line-break.pipe.spec.ts`, `messaging-tab.component.spec.ts`, `outbound-message-form.component.spec.ts`, `outbound-message-list.component.spec.ts`, `template-editor.component.spec.ts`, `workflow-rules.spec.ts`, `workflow-stepper.component.spec.ts`.

Parcours Playwright : `01-agent-lead-gagne.spec`, `02-agent-perdu-gagnes-perdus.spec`, `03-manager-reattribution-mes-dossiers.spec`, `07-agent-compromis.spec`, `13-admin-regles-dossiers.spec`, `15-validation-manager.spec`, `16-agenda-google.spec`, `17-appel-telephonie.spec`.

### Pipeline démo B2B

Exigences non numérotées (spec à écrire ou parcours UC dans la spec).

Tests backend : `B2bDemoPipelineBackendE2ETest` (4).

Specs Vitest : `b2b-demo.component.spec.ts`.

Parcours Playwright : aucun.

### Portail public (SF-01)

| Exigence | État |
|---|---|
| EX-POR-001 | Livré |
| EX-POR-002 | Livré |
| EX-POR-003 | Livré |
| EX-POR-004 | Livré |
| EX-POR-005 | Livré |
| EX-POR-006 | Livré |
| EX-POR-007 | Livré |
| EX-POR-008 | Livré |
| EX-POR-009 | Livré |
| EX-POR-010 | Livré |
| EX-POR-011 | Livré |
| EX-POR-012 | Livré |

Tests backend : `PortalLeadMultiAgencyBackendE2ETest` (8), `PortalSearchBackendE2ETest` (5), `DeveloperPortalBackendE2ETest` (2), `PortalAlertBackendE2ETest` (3), `PortalOverviewBackendE2ETest` (1).

Specs Vitest : `agency-domain.guard.spec.ts`, `agency-page.component.spec.ts`, `client-space.component.spec.ts`, `consentement.component.spec.ts`, `portail-home.component.spec.ts`, `price-map.spec.ts`, `programmes-portail.spec.ts`, `visit-booking-panel.component.spec.ts`, `visit-booking.component.spec.ts`.

Parcours Playwright : `00-portail-accessibilite.spec`, `05-visiteur-reserve-visite.spec`.

### Vitrine B2B (SF-02)

| Exigence | État |
|---|---|
| EX-VIT-001 | Livré |
| EX-VIT-002 | Livré |
| EX-VIT-003 | Livré |
| EX-VIT-004 | Livré |
| EX-VIT-005 | Livré |
| EX-VIT-006 | Livré |

Tests backend : aucun rattaché.

Specs Vitest : `agences.spec.ts`, `promoteurs.spec.ts`, `ressources.spec.ts`, `tarifs.spec.ts`, `vague-2.spec.ts`, `vague-3.spec.ts`, `vitrine-arabe.spec.ts`, `vitrine-home.spec.ts`.

Parcours Playwright : aucun.

### Publication des annonces (SF-05)

| Exigence | État |
|---|---|
| EX-ANN-001 | Livré |
| EX-ANN-002 | Livré |
| EX-ANN-003 | Livré |
| EX-ANN-004 | Livré |
| EX-ANN-005 | Livré |
| EX-ANN-006 | Livré |
| EX-ANN-007 | Livré |
| EX-ANN-008 | Livré |
| EX-ANN-009 | Livré |
| EX-ANN-010 | Livré |
| EX-ANN-011 | Livré |
| EX-ANN-012 | Livré |
| EX-ANN-013 | Livré |

Tests backend : `AnnonceConditionsTest` (4), `AnnonceFeaturesBackendE2ETest` (14), `PublicLocationTest` (4), `AnnonceBackendE2ETest` (45), `AnnonceBuyerMatchBackendE2ETest` (3), `AnnonceControllerTest` (17), `AnnonceMediaBackendE2ETest` (7), `AnnoncePitchBackendE2ETest` (5), `AnnoncePublicationBackendE2ETest` (6), `AnnonceReportBackendE2ETest` (5), `AnnonceTypeTest` (5), `ListingAnalysisBackendE2ETest` (1), `ListingAssistBackendE2ETest` (7), `ListingWorkBackendE2ETest` (6), `ListingImportBackendE2ETest` (7), `ListingImportValuesTest` (4), `ReportedListingsBackendE2ETest` (9), `AnnonceRepositoryTest` (9), `AnnonceMediaServiceTest` (5), `AnnonceQualityServiceTest` (8), `AnnonceServiceTest` (22).

Specs Vitest : `annonce-ai-badges.component.spec.ts`, `annonce-api.service.spec.ts`, `annonce-bulk.service.spec.ts`, `annonce-buyer-matches.component.spec.ts`, `annonce-create.component.spec.ts`, `annonce-detail.component.spec.ts`, `annonce-format.spec.ts`, `annonce-pitch-composer.component.spec.ts`, `annonce-publication-panel.component.spec.ts`, `annonce-referentials.spec.ts`, `annonce-reports-panel.component.spec.ts`, `annonce-vision-panel.component.spec.ts`, `annonce-visit-planner.component.spec.ts`, `annonces-to-check.component.spec.ts`, `annonces.component.spec.ts`, `listing-activity.component.spec.ts`, `listing-import-dialog.component.spec.ts`, `listing-map.component.spec.ts`, `listing-todo.spec.ts`, `visit-booking-panel.component.spec.ts`.

Parcours Playwright : `04-agent-annonce-publiee.spec`.

### Propriétaire et bourse aux mandats (SF-06)

Exigences non numérotées (spec à écrire ou parcours UC dans la spec).

Tests backend : `ContactMaskerTest` (2), `MandateFollowUpBackendE2ETest` (12), `MandateMarketplaceBackendE2ETest` (15), `BusinessHoursTest` (4), `OwnerConversationBackendE2ETest` (5), `OwnerSpaceBackendE2ETest` (8), `PlatformAlertSenderTest` (3).

Specs Vitest : `agency-verification-panel.spec.ts`, `marketplace-api.service.spec.ts`, `marketplace.spec.ts`, `owner-api.service.spec.ts`, `owner-conversation.spec.ts`.

Parcours Playwright : `06-proprietaire-mandat.spec`.

### Document et signature du mandat (SF-07)

| Exigence | État |
|---|---|
| EX-MAN-001 | Livré |
| EX-MAN-002 | Livré |
| EX-MAN-003 | Livré |
| EX-MAN-004 | Livré |
| EX-MAN-005 | Livré |
| EX-MAN-006 | Livré |
| EX-MAN-007 | Livré |
| EX-MAN-008 | Livré |
| EX-MAN-009 | Livré |
| EX-MAN-010 | Livré |
| EX-MAN-011 | À faire |

Tests backend : `DocumentUploadBackendE2ETest` (1), `DocumentWorkflowActionsBackendE2ETest` (4), `DocuSignWebhookBackendE2ETest` (3), `ESignatureActionsBackendE2ETest` (2), `AgencyAlertSenderTest` (3), `AgencyVerificationBackendE2ETest` (3), `ContactMaskerTest` (2), `MandateDocumentServiceTest` (3), `MandateFollowUpBackendE2ETest` (12), `MandateMarketplaceBackendE2ETest` (15), `MandateMatchingServiceTest` (4), `MandateSignatureBackendE2ETest` (7).

Specs Vitest : `button-contrast.spec.ts`, `chart-ds-colors.spec.ts`, `ds-button.component.spec.ts`, `ds-input.component.spec.ts`, `ds-select.component.spec.ts`, `ds-table.component.spec.ts`, `ds-tabs.component.spec.ts`, `ds-textarea.component.spec.ts`, `ds-toast.service.spec.ts`, `mandate-api.service.spec.ts`, `mandate-signature-panel.spec.ts`, `tokens.spec.ts`.

Parcours Playwright : `06-proprietaire-mandat.spec`, `07-agent-compromis.spec`, `18-clauses-ia.spec`.

### Modules, paliers et abonnement (SF-08)

Exigences non numérotées (spec à écrire ou parcours UC dans la spec).

Tests backend : `BillingBackendE2ETest` (9), `BillingRulesTest` (9), `EntitlementDefaultsTest` (4), `MessageQuotaBackendE2ETest` (2), `MessageQuotaRulesTest` (2).

Specs Vitest : `billing-api.service.spec.ts`, `platform-billing.spec.ts`, `subscription-settings.spec.ts`, `tarifs.spec.ts`.

Parcours Playwright : `08-admin-abonnement-virement.spec`, `09-agence-lecture-seule.spec`.

### Messagerie WhatsApp et SMS (SF-09)

| Exigence | État |
|---|---|
| EX-MSG-001 | Livré |
| EX-MSG-002 | Livré |
| EX-MSG-003 | Livré |
| EX-MSG-004 | Livré |
| EX-MSG-005 | Livré |
| EX-MSG-006 | Livré |
| EX-MSG-007 | Livré |
| EX-MSG-008 | Livré |
| EX-MSG-009 | Livré |
| EX-MSG-010 | Livré |
| EX-MSG-011 | Livré |
| EX-MSG-012 | Partiel |
| EX-MSG-014 | Livré |
| EX-MSG-013 | À faire |

Tests backend : `MessageBackendE2ETest` (25), `WhatsAppErrorCodeIntegrationTest` (14), `WhatsAppOutboundComprehensiveE2ETest` (9), `WhatsAppOutboundFlowBackendE2ETest` (14), `WhatsAppProviderIntegrationTest` (13), `WhatsAppRetryAndRateLimitIntegrationTest` (16), `WhatsAppWebhookIntegrationTest` (23), `DossierWhatsAppReplyBackendE2ETest` (6), `MessageControllerTest` (19), `WhatsAppIntegrationBackendE2ETest` (11), `WhatsAppTemplateBackendE2ETest` (10), `WhatsAppWebhookControllerTest` (16), `WhatsAppAdminActionsBackendE2ETest` (4), `MessageChannelTest` (5), `MessageDirectionTest` (5), `WhatsAppConfigBackendE2ETest` (8), `MessageQuotaBackendE2ETest` (2), `MessageQuotaRulesTest` (2), `AppointmentReminderReplyBackendE2ETest` (2), `LegacyInboundRoutesBackendE2ETest` (2), `OutboundMessageActionsBackendE2ETest` (3), `OutboundWorkerTenantTest` (1), `WhatsAppAccessTokenTest` (2), `WhatsAppCloudApiProviderTest` (14), `WhatsAppErrorMapperTest` (15), `WhatsAppImageMessageTest` (3), `WhatsAppMessageProcessingServiceTest` (5), `WhatsAppRateLimitServiceTest` (10), `WhatsAppSessionWindowServiceTest` (28), `WhatsAppWebhookSignatureValidatorTest` (12).

Specs Vitest : `message-api.service.spec.ts`, `message-form-dialog.component.spec.ts`, `messaging-tab.component.spec.ts`, `offline-message-queue.service.spec.ts`, `outbound-message-api.service.spec.ts`, `outbound-message-form.component.spec.ts`, `outbound-message-list.component.spec.ts`, `whatsapp-config.spec.ts`, `whatsapp-messaging-ui.component.spec.ts`.

Parcours Playwright : aucun.

### Assistants IA (SF-10)

| Exigence | État |
|---|---|
| EX-IA-001 | Livré |
| EX-IA-002 | Livré |
| EX-IA-003 | Livré |
| EX-IA-004 | Livré |
| EX-IA-005 | Livré |
| EX-IA-006 | Livré |
| EX-IA-007 | Livré |
| EX-IA-008 | Livré |
| EX-IA-009 | Livré |
| EX-IA-010 | Livré |
| EX-IA-011 | Livré |
| EX-IA-012 | Livré |

Tests backend : `BrainScoringServiceTest` (6), `VisionAnalysisWorkerTest` (5), `CompromisClausesBackendE2ETest` (4), `LeadScoringConfigBackendE2ETest` (6), `ConversionModelRoutesBackendE2ETest` (4), `ConversionScoreBackendE2ETest` (8), `DossierOutcomeBackendE2ETest` (5), `DossierOutcomeClosedTest` (1), `JourneyBackendE2ETest` (5), `NextActionBackendE2ETest` (4), `WinLossBackendE2ETest` (2).

Specs Vitest : `ai-agent-panel.component.spec.ts`, `annonce-ai-badges.component.spec.ts`.

Parcours Playwright : `18-clauses-ia.spec`.

### Coop Habitat (SF-11)

Exigences non numérotées (spec à écrire ou parcours UC dans la spec).

Tests backend : `CoopBackendE2ETest` (1), `CoopActionsBackendE2ETest` (6).

Specs Vitest : `coop.spec.ts`.

Parcours Playwright : aucun.

### API publique et espace client (SF-12)

| Exigence | État |
|---|---|
| EX-API-001 | Livré |
| EX-API-002 | Livré |
| EX-API-003 | Livré |
| EX-API-004 | Livré |
| EX-API-005 | Livré |
| EX-API-006 | À faire |
| EX-ECL-001 | Livré |
| EX-ECL-002 | Livré |
| EX-ECL-003 | Livré |
| EX-ECL-004 | Livré |
| EX-ECL-005 | Livré |
| EX-ECL-006 | Livré |
| EX-ECL-007 | Livré |
| EX-ECL-008 | Livré |

Tests backend : `ClientSpaceBackendE2ETest` (12), `ClientSpaceCommitBackendE2ETest` (1), `CustomDomainActionsBackendE2ETest` (5), `DeveloperWebhookActionsBackendE2ETest` (6), `LeadImportActionsBackendE2ETest` (6), `WhatsAppAdminActionsBackendE2ETest` (4), `ApiKeyUsageAccessBackendE2ETest` (2), `PublicApiWebhookTestBackendE2ETest` (1).

Specs Vitest : `client-space.component.spec.ts`, `dossier-client-space.component.spec.ts`.

Parcours Playwright : `11-admin-acces-api.spec`.

### Marque blanche (SF-13)

| Exigence | État |
|---|---|
| EX-MB-001 | Livré |
| EX-MB-002 | Livré |
| EX-MB-003 | Livré |
| EX-MB-004 | Livré |
| EX-MB-005 | Partiel |
| EX-MB-006 | Voir spec |
| EX-MB-007 | Livré |

Tests backend : `AgencyBrandTest` (5), `AgencyBrandingBackendE2ETest` (7), `BrandColorsTest` (3), `CustomDomainActionsBackendE2ETest` (5).

Specs Vitest : `agency-domain-settings.spec.ts`, `agency-domain.guard.spec.ts`, `agency-theme.spec.ts`.

Parcours Playwright : aucun.

### Parrainage et affiliation (SF-14)

| Exigence | État |
|---|---|
| EX-PAR-001 | À faire |
| EX-PAR-002 | À faire |
| EX-PAR-003 | À faire |
| EX-PAR-004 | À faire |
| EX-PAR-005 | À faire |
| EX-PAR-006 | À faire |
| EX-PAR-007 | À faire |
| EX-PAR-008 | À faire |
| EX-PAR-009 | À faire |
| EX-PAR-010 | À faire |
| EX-PAR-011 | À faire |
| EX-PAR-012 | À faire |
| EX-PAR-013 | À faire |
| EX-PAR-014 | À faire |
| EX-PAR-015 | À faire |
| EX-PAR-016 | À faire |
| EX-PAR-017 | À faire |
| EX-PAR-018 | À faire |
| EX-PAR-019 | À faire |
| EX-PAR-020 | À faire |
| EX-PAR-021 | À faire |

Tests backend : `ReferralBackendE2ETest` (8).

Specs Vitest : `referral.spec.ts`.

Parcours Playwright : aucun.

### Socle des intégrations (SF-15)

| Exigence | État |
|---|---|
| EX-INT-001 | À faire |
| EX-INT-002 | À faire |
| EX-INT-003 | À faire |
| EX-INT-004 | Partiel |
| EX-INT-005 | Partiel |
| EX-INT-006 | Partiel |
| EX-INT-007 | À faire |
| EX-INT-008 | À faire |
| EX-INT-009 | Partiel |
| EX-INT-010 | À faire |
| EX-INT-011 | À faire |
| EX-INT-012 | À faire |
| EX-INT-013 | À faire |
| EX-INT-014 | À faire |
| EX-INT-015 | À faire |
| EX-INT-016 | À faire |
| EX-INT-017 | À faire |

Tests backend : aucun rattaché.

Specs Vitest : `integrations-settings.spec.ts`.

Parcours Playwright : aucun.

### Agenda Google et Outlook (SF-16)

| Exigence | État |
|---|---|
| EX-AGD-001 | Livré |
| EX-AGD-002 | Livré |
| EX-AGD-003 | Livré |
| EX-AGD-004 | Livré |
| EX-AGD-005 | À faire |
| EX-AGD-006 | À faire |
| EX-AGD-007 | À faire |
| EX-AGD-008 | À faire |
| EX-AGD-009 | À faire |
| EX-AGD-010 | À faire |
| EX-AGD-011 | À faire |

Tests backend : `CalendarNotConfiguredBackendE2ETest` (1), `CalendarSyncBackendE2ETest` (2).

Specs Vitest : `agenda-settings.component.spec.ts`, `calendar-sync.service.spec.ts`.

Parcours Playwright : aucun.

### E-mail Gmail et Outlook (SF-17)

| Exigence | État |
|---|---|
| EX-MEL-001 | À faire |
| EX-MEL-002 | À faire |
| EX-MEL-003 | À faire |
| EX-MEL-004 | À faire |
| EX-MEL-005 | À faire |
| EX-MEL-006 | À faire |
| EX-MEL-007 | À faire |
| EX-MEL-008 | À faire |
| EX-MEL-009 | À faire |
| EX-MEL-010 | À faire |
| EX-MEL-011 | À faire |
| EX-MEL-012 | À faire |
| EX-MEL-013 | À faire |
| EX-MEL-014 | À faire |
| EX-MEL-015 | À faire |
| EX-MEL-016 | À faire |

Tests backend : aucun rattaché.

Specs Vitest : aucune rattachée.

Parcours Playwright : aucun.

### Import des contacts (SF-18)

| Exigence | État |
|---|---|
| EX-CTC-001 | À faire |
| EX-CTC-002 | À faire |
| EX-CTC-003 | À faire |
| EX-CTC-004 | À faire |
| EX-CTC-005 | À faire |
| EX-CTC-006 | À faire |
| EX-CTC-007 | À faire |
| EX-CTC-008 | À faire |
| EX-CTC-009 | À faire |

Tests backend : aucun rattaché.

Specs Vitest : aucune rattachée.

Parcours Playwright : aucun.

### Fichiers Drive et OneDrive (SF-19)

| Exigence | État |
|---|---|
| EX-FIC-001 | À faire |
| EX-FIC-002 | À faire |
| EX-FIC-003 | À faire |
| EX-FIC-004 | À faire |
| EX-FIC-005 | À faire |
| EX-FIC-006 | À faire |
| EX-FIC-007 | À faire |
| EX-FIC-008 | À faire |
| EX-FIC-009 | À faire |

Tests backend : aucun rattaché.

Specs Vitest : aucune rattachée.

Parcours Playwright : aucun.

### API publique ouverte, Zapier et Make (SF-20)

| Exigence | État |
|---|---|
| EX-API-007 | À faire |
| EX-API-008 | À faire |
| EX-API-009 | À faire |
| EX-API-010 | À faire |
| EX-API-011 | À faire |
| EX-API-012 | À faire |
| EX-API-013 | À faire |
| EX-API-014 | À faire |
| EX-API-015 | À faire |
| EX-API-016 | À faire |
| EX-API-017 | À faire |
| EX-ZAP-001 | À faire |
| EX-ZAP-002 | À faire |
| EX-ZAP-003 | À faire |
| EX-ZAP-004 | À faire |
| EX-ZAP-005 | À faire |
| EX-ZAP-006 | À faire |

Tests backend : aucun rattaché.

Specs Vitest : aucune rattachée.

Parcours Playwright : aucun.

### HubSpot (SF-21)

| Exigence | État |
|---|---|
| EX-HUB-001 | À faire |
| EX-HUB-002 | À faire |
| EX-HUB-003 | À faire |
| EX-HUB-004 | À faire |
| EX-HUB-005 | À faire |
| EX-HUB-006 | À faire |
| EX-HUB-007 | À faire |
| EX-HUB-008 | À faire |
| EX-HUB-009 | À faire |
| EX-HUB-010 | À faire |

Tests backend : aucun rattaché.

Specs Vitest : aucune rattachée.

Parcours Playwright : aucun.

### Google Sheets (SF-22)

| Exigence | État |
|---|---|
| EX-SHT-001 | À faire |
| EX-SHT-002 | À faire |
| EX-SHT-003 | À faire |
| EX-SHT-004 | À faire |
| EX-SHT-005 | À faire |
| EX-SHT-006 | À faire |
| EX-SHT-007 | À faire |

Tests backend : aucun rattaché.

Specs Vitest : aucune rattachée.

Parcours Playwright : aucun.

### Slack et Teams (SF-23)

| Exigence | État |
|---|---|
| EX-COL-001 | À faire |
| EX-COL-002 | À faire |
| EX-COL-003 | À faire |
| EX-COL-004 | À faire |
| EX-COL-005 | À faire |
| EX-COL-006 | À faire |
| EX-COL-007 | À faire |

Tests backend : aucun rattaché.

Specs Vitest : aucune rattachée.

Parcours Playwright : aucun.

### Notion (SF-24)

| Exigence | État |
|---|---|
| EX-NTN-001 | À faire |
| EX-NTN-002 | À faire |
| EX-NTN-003 | À faire |
| EX-NTN-004 | À faire |
| EX-NTN-005 | À faire |
| EX-NTN-006 | À faire |

Tests backend : aucun rattaché.

Specs Vitest : aucune rattachée.

Parcours Playwright : aucun.

### Comptabilité de l'agence (SF-25)

| Exigence | État |
|---|---|
| EX-CPT-001 | À faire |
| EX-CPT-002 | À faire |
| EX-CPT-003 | À faire |
| EX-CPT-004 | À faire |
| EX-CPT-005 | À faire |
| EX-CPT-006 | À faire |
| EX-CPT-007 | À faire |
| EX-CPT-008 | À faire |
| EX-CPT-009 | À faire |
| EX-CPT-010 | À faire |
| EX-CPT-011 | À faire |
| EX-CPT-012 | À faire |
| EX-CPT-013 | À faire |
| EX-CPT-014 | À faire |
| EX-CPT-015 | À faire |
| EX-CPT-016 | À faire |
| EX-CPT-017 | À faire |
| EX-CPT-018 | À faire |
| EX-CPT-019 | À faire |
| EX-CPT-020 | À faire |
| EX-CPT-021 | À faire |
| EX-CPT-022 | À faire |

Tests backend : aucun rattaché.

Specs Vitest : aucune rattachée.

Parcours Playwright : aucun.

### Isolation des agences et sécurité

Exigences non numérotées (spec à écrire ou parcours UC dans la spec).

Tests backend : `RateLimitIntegrationTest` (8), `SecurityBackendE2ETest` (14), `WhatsAppRetryAndRateLimitIntegrationTest` (16), `SecurityConfigRolesTest` (5), `SecurityConfigTest` (7), `RateLimitFilterTest` (14), `RateLimitLoadTest` (0), `AccessPolicyTest` (5), `DossierScopeGuardTest` (4), `TenantIsolationSweepBackendE2ETest` (7), `UnfilteredEntitiesInventoryBackendE2ETest` (2), `UserIdentityHeaderBackendE2ETest` (1), `RateLimitServiceTest` (16), `WhatsAppRateLimitServiceTest` (10).

Specs Vitest : `agency-domain.guard.spec.ts`, `auth.guard.spec.ts`, `auth.service.spec.ts`, `biometric-auth.service.spec.ts`, `correlation-id.interceptor.spec.ts`, `form-unsaved-changes.guard.spec.ts`, `http-auth.interceptor.spec.ts`, `offline.interceptor.spec.ts`, `role.guard.spec.ts`.

Parcours Playwright : `09-agence-lecture-seule.spec`.
