# Index des contrôleurs REST (généré)

- Type : référence générée, ne pas modifier à la main
- Source de vérité : le code (`backend/src/main/java`) ; contrat détaillé : OpenAPI sur `/v3/api-docs`
- Généré par : `python3 scripts/docs/generer_index_api.py`

137 contrôleurs, 766 points d'accès.

## API publique (clé d'API) (1)

| Chemin de base | Contrôleur | Points d'accès | Rôles (classe) | Module |
|---|---|---|---|---|
| `/api/public/v1` | [PublicApiV1Controller](../../../backend/src/main/java/com/example/backend/controller/PublicApiV1Controller.java) | GET 4 POST 1 | — | — |

## Administration (16)

| Chemin de base | Contrôleur | Points d'accès | Rôles (classe) | Module |
|---|---|---|---|---|
| `/api/v1/admin` | [AdminAgencyVerificationController](../../../backend/src/main/java/com/example/backend/controller/AdminAgencyVerificationController.java) | GET 3 PUT 3 | SUPER_ADMIN, MODERATOR | — |
| `/api/v1/admin (…)` | [PlatformHomeController](../../../backend/src/main/java/com/example/backend/platform/PlatformHomeController.java) | GET 2 | — | — |
| `/api/v1/admin/adoption` | [PlatformAdoptionController](../../../backend/src/main/java/com/example/backend/adoption/PlatformAdoptionController.java) | GET 2 | SUPER_ADMIN | — |
| `/api/v1/admin/agencies` | [PlatformAgencyController](../../../backend/src/main/java/com/example/backend/platform/PlatformAgencyController.java) | GET 1 POST 2 PUT 1 | SUPER_ADMIN | — |
| `/api/v1/admin/billing` | [PlatformBillingController](../../../backend/src/main/java/com/example/backend/billing/PlatformBillingController.java) | GET 2 POST 1 PUT 1 | SUPER_ADMIN | — |
| `/api/v1/admin/journal` | [PlatformJournalController](../../../backend/src/main/java/com/example/backend/platform/PlatformJournalController.java) | GET 1 | SUPER_ADMIN | — |
| `/api/v1/admin/moderation/owner-annonces` | [OwnerModerationController](../../../backend/src/main/java/com/example/backend/controller/OwnerModerationController.java) | GET 2 POST 2 | SUPER_ADMIN, MODERATOR | — |
| `/api/v1/admin/organization/settings` | [OrganizationSettingsAdminController](../../../backend/src/main/java/com/example/backend/controller/OrganizationSettingsAdminController.java) | GET 2 POST 1 PUT 1 | — | — |
| `/api/v1/admin/organizations` | [PlatformOrganizationController](../../../backend/src/main/java/com/example/backend/platform/PlatformOrganizationController.java) | GET 1 POST 2 | SUPER_ADMIN | — |
| `/api/v1/admin/provisioning` | [TenantProvisioningController](../../../backend/src/main/java/com/example/backend/controller/TenantProvisioningController.java) | GET 1 POST 2 | SUPER_ADMIN | — |
| `/api/v1/admin/rate-limits` | [RateLimitController](../../../backend/src/main/java/com/example/backend/controller/RateLimitController.java) | DELETE 1 GET 3 POST 3 PUT 1 | — | — |
| `/api/v1/admin/referral` | [ReferralAdminController](../../../backend/src/main/java/com/example/backend/referral/ReferralAdminController.java) | GET 7 PATCH 1 POST 8 | SUPER_ADMIN | — |
| `/api/v1/admin/reported-listings` | [ReportedListingController](../../../backend/src/main/java/com/example/backend/platform/ReportedListingController.java) | GET 1 POST 3 | SUPER_ADMIN, MODERATOR | — |
| `/api/v1/admin/support-access` | [SupportAccessController](../../../backend/src/main/java/com/example/backend/platform/SupportAccessController.java) | GET 1 POST 2 | SUPER_ADMIN | — |
| `/api/v1/admin/whatsapp` | [WhatsAppDiagnosticsController](../../../backend/src/main/java/com/example/backend/controller/WhatsAppDiagnosticsController.java) | GET 4 POST 2 | SUPER_ADMIN | — |
| `/api/v1/admin/white-label` | [WhiteLabelAdminController](../../../backend/src/main/java/com/example/backend/controller/WhiteLabelAdminController.java) | GET 4 PUT 3 | SUPER_ADMIN | — |

## Autres (1)

| Chemin de base | Contrôleur | Points d'accès | Rôles (classe) | Module |
|---|---|---|---|---|
| `(chemins par méthode)` | [CollaborationController](../../../backend/src/main/java/com/example/backend/controller/CollaborationController.java) | GET 3 POST 1 | — | — |

## Espace Pro (agences) (100)

| Chemin de base | Contrôleur | Points d'accès | Rôles (classe) | Module |
|---|---|---|---|---|
| `/api/v1/assistant` | [AssistantController](../../../backend/src/main/java/com/example/backend/assistant/AssistantController.java) | GET 2 POST 1 PATCH 1 DELETE 1 | ADMIN, PRO | `module.assistant` |
| `/api/comments` | [CommentController](../../../backend/src/main/java/com/example/backend/controller/CommentController.java) | DELETE 1 GET 8 POST 4 | — | — |
| `/api/document-workflows` | [DocumentWorkflowController](../../../backend/src/main/java/com/example/backend/controller/DocumentWorkflowController.java) | DELETE 1 GET 9 POST 8 PUT 1 | — | — |
| `/api/dossiers/{id}/activities` | [LeadActivityController](../../../backend/src/main/java/com/example/backend/controller/LeadActivityController.java) | GET 1 POST 1 | — | — |
| `/api/lead-scoring` | [LeadScoringConfigController](../../../backend/src/main/java/com/example/backend/controller/LeadScoringConfigController.java) | DELETE 1 GET 5 POST 3 PUT 1 | ADMIN, PRO | — |
| `/api/metrics` | [LatencyMetricsController](../../../backend/src/main/java/com/example/backend/controller/LatencyMetricsController.java) | GET 1 POST 1 | — | — |
| `/api/ml` | [ConversionPredictionController](../../../backend/src/main/java/com/example/backend/controller/ConversionPredictionController.java) | GET 7 POST 6 | — | — |
| `/api/referentials` | [ReferentialController](../../../backend/src/main/java/com/example/backend/controller/ReferentialController.java) | DELETE 1 GET 3 POST 1 PUT 1 | — | — |
| `/api/region` | [RegionHealthController](../../../backend/src/main/java/com/example/backend/controller/RegionHealthController.java) | GET 4 POST 1 | — | — |
| `/api/user-preferences/locale` | [UserLocalePreferenceController](../../../backend/src/main/java/com/example/backend/controller/UserLocalePreferenceController.java) | GET 1 POST 1 | — | — |
| `/api/v1` | [ClosingController](../../../backend/src/main/java/com/example/backend/controller/ClosingController.java) | DELETE 1 GET 3 PATCH 1 POST 4 PUT 1 | ADMIN, PRO, MANAGER, SUPER_ADMIN | MODULE_CLOSING |
| `/api/v1` | [PingController](../../../backend/src/main/java/com/example/backend/controller/PingController.java) | GET 1 | — | — |
| `/api/v1 (…)` | [CalendarController](../../../backend/src/main/java/com/example/backend/calendar/CalendarController.java) | DELETE 1 GET 2 POST 2 | — | — |
| `/api/v1 (…)` | [AnnonceReportController](../../../backend/src/main/java/com/example/backend/controller/AnnonceReportController.java) | GET 2 POST 1 | — | — |
| `/api/v1 (…)` | [ConsentRequestController](../../../backend/src/main/java/com/example/backend/controller/ConsentRequestController.java) | GET 1 POST 2 | — | — |
| `/api/v1 (…)` | [LearningDataController](../../../backend/src/main/java/com/example/backend/controller/LearningDataController.java) | GET 3 POST 1 | — | par méthode : MODULE_WIN_LOSS |
| `/api/v1 (…)` | [IntegrationsController](../../../backend/src/main/java/com/example/backend/integrations/IntegrationsController.java) | DELETE 1 GET 3 POST 1 | — | — |
| `/api/v1 (…)` | [ConversionScoreController](../../../backend/src/main/java/com/example/backend/learning/ConversionScoreController.java) | GET 2 PUT 1 | — | MODULE_CONVERSION_SCORE |
| `/api/v1 (…)` | [MessageQuotaController](../../../backend/src/main/java/com/example/backend/messagequota/MessageQuotaController.java) | GET 2 POST 1 PUT 1 | — | — |
| `/api/v1 (…)` | [AgencyRequestController](../../../backend/src/main/java/com/example/backend/platform/AgencyRequestController.java) | GET 2 POST 2 | — | — |
| `/api/v1 (…)` | [VoiceController](../../../backend/src/main/java/com/example/backend/voice/VoiceController.java) | DELETE 1 GET 3 POST 1 PUT 1 | — | — |
| `/api/v1/activities` | [ActivityController](../../../backend/src/main/java/com/example/backend/controller/ActivityController.java) | DELETE 1 GET 2 POST 1 PUT 1 | — | — |
| `/api/v1/agency` | [AgencyIdentityController](../../../backend/src/main/java/com/example/backend/account/AgencyIdentityController.java) | DELETE 1 GET 4 PUT 2 | ADMIN, PRO, MANAGER, SUPER_ADMIN | — |
| `/api/v1/agency-feedback` | [AgencyFeedbackController](../../../backend/src/main/java/com/example/backend/adoption/AgencyFeedbackController.java) | GET 1 POST 2 | ADMIN | — |
| `/api/v1/agency/marketplace-profile` | [AgencyMarketplaceProfileController](../../../backend/src/main/java/com/example/backend/controller/AgencyMarketplaceProfileController.java) | GET 3 POST 1 PUT 3 | ADMIN, PRO | MODULE_MANDATE_MARKETPLACE |
| `/api/v1/analytics` | [AnalyticsController](../../../backend/src/main/java/com/example/backend/controller/AnalyticsController.java) | GET 6 POST 2 | — | — |
| `/api/v1/annonces` | [AnnonceController](../../../backend/src/main/java/com/example/backend/controller/AnnonceController.java) | DELETE 1 GET 5 POST 9 PUT 1 | — | — |
| `/api/v1/annonces` | [ListingWorkController](../../../backend/src/main/java/com/example/backend/listing/ListingWorkController.java) | GET 2 | ADMIN, PRO | — |
| `/api/v1/annonces (…)` | [ListingSheetController](../../../backend/src/main/java/com/example/backend/branding/ListingSheetController.java) | GET 1 | — | — |
| `/api/v1/annonces/assist` | [ListingAssistController](../../../backend/src/main/java/com/example/backend/listing/ListingAssistController.java) | POST 2 | ADMIN, PRO | — |
| `/api/v1/annonces/import` | [ListingImportController](../../../backend/src/main/java/com/example/backend/listingimport/ListingImportController.java) | POST 2 | — | — |
| `/api/v1/annonces/{annonceId}` | [AnnonceMediaController](../../../backend/src/main/java/com/example/backend/controller/AnnonceMediaController.java) | DELETE 1 GET 3 POST 3 | — | — |
| `/api/v1/annonces/{annonceId}/buyer-matches` | [AnnonceBuyerMatchController](../../../backend/src/main/java/com/example/backend/controller/AnnonceBuyerMatchController.java) | DELETE 1 GET 1 POST 6 | — | — |
| `/api/v1/appointments` | [AppointmentController](../../../backend/src/main/java/com/example/backend/controller/AppointmentController.java) | DELETE 1 GET 2 POST 1 PUT 2 | — | — |
| `/api/v1/audit-events` | [AuditEventController](../../../backend/src/main/java/com/example/backend/controller/AuditEventController.java) | GET 1 | — | — |
| `/api/v1/billing` | [BillingController](../../../backend/src/main/java/com/example/backend/billing/BillingController.java) | GET 4 POST 3 | — | — |
| `/api/v1/buyer-inbox` | [BuyerInboxController](../../../backend/src/main/java/com/example/backend/controller/BuyerInboxController.java) | GET 1 | — | — |
| `/api/v1/consentements` | [ConsentementController](../../../backend/src/main/java/com/example/backend/controller/ConsentementController.java) | GET 2 POST 2 PUT 1 | — | — |
| `/api/v1/coop/contributions` | [CoopContributionController](../../../backend/src/main/java/com/example/backend/controller/CoopContributionController.java) | DELETE 1 GET 2 POST 1 PUT 1 | — | MODULE_COOP_HABITAT |
| `/api/v1/coop/groups` | [CoopGroupController](../../../backend/src/main/java/com/example/backend/controller/CoopGroupController.java) | DELETE 1 GET 2 POST 1 PUT 1 | — | MODULE_COOP_HABITAT |
| `/api/v1/coop/lots` | [CoopLotController](../../../backend/src/main/java/com/example/backend/controller/CoopLotController.java) | DELETE 1 GET 2 POST 1 PUT 1 | — | MODULE_COOP_HABITAT |
| `/api/v1/coop/members` | [CoopMemberController](../../../backend/src/main/java/com/example/backend/controller/CoopMemberController.java) | DELETE 1 GET 2 POST 1 PUT 1 | — | MODULE_COOP_HABITAT |
| `/api/v1/coop/projects` | [CoopProjectController](../../../backend/src/main/java/com/example/backend/controller/CoopProjectController.java) | DELETE 1 GET 2 POST 1 PUT 1 | — | MODULE_COOP_HABITAT |
| `/api/v1/custom-domains` | [CustomDomainController](../../../backend/src/main/java/com/example/backend/controller/CustomDomainController.java) | DELETE 1 GET 2 POST 2 | ADMIN | — |
| `/api/v1/custom-queries` | [CustomQueryController](../../../backend/src/main/java/com/example/backend/controller/CustomQueryController.java) | DELETE 1 GET 4 POST 3 PUT 1 | — | — |
| `/api/v1/dashboard` | [DashboardController](../../../backend/src/main/java/com/example/backend/controller/DashboardController.java) | GET 5 | — | — |
| `/api/v1/data-export` | [DataExportController](../../../backend/src/main/java/com/example/backend/controller/DataExportController.java) | GET 3 POST 1 | — | — |
| `/api/v1/developer` | [DeveloperPortalController](../../../backend/src/main/java/com/example/backend/controller/DeveloperPortalController.java) | DELETE 2 GET 7 PATCH 1 POST 2 | ADMIN, SUPER_ADMIN | par méthode : ADDON_PUBLIC_API |
| `/api/v1/documents` | [DocumentController](../../../backend/src/main/java/com/example/backend/controller/DocumentController.java) | DELETE 1 GET 3 PATCH 1 POST 1 | — | — |
| `/api/v1/dossiers` | [DossierController](../../../backend/src/main/java/com/example/backend/controller/DossierController.java) | DELETE 1 GET 7 PATCH 3 POST 7 | — | — |
| `/api/v1/dossiers (…)` | [CallLogController](../../../backend/src/main/java/com/example/backend/calls/CallLogController.java) | GET 1 POST 1 | — | — |
| `/api/v1/dossiers/{dossierId}` | [DossierMatchingController](../../../backend/src/main/java/com/example/backend/controller/DossierMatchingController.java) | GET 2 POST 2 PUT 1 | — | — |
| `/api/v1/dossiers/{dossierId}/client-space` | [ClientSpaceProController](../../../backend/src/main/java/com/example/backend/clientspace/ClientSpaceProController.java) | DELETE 1 GET 1 POST 6 | ADMIN, PRO | — |
| `/api/v1/dossiers/{dossierId}/whatsapp` | [DossierWhatsAppController](../../../backend/src/main/java/com/example/backend/controller/DossierWhatsAppController.java) | POST 1 | — | — |
| `/api/v1/esignature` | [ESignatureController](../../../backend/src/main/java/com/example/backend/controller/ESignatureController.java) | DELETE 1 GET 4 POST 3 PUT 1 | — | ADDON_ESIGN |
| `/api/v1/features` | [FeatureController](../../../backend/src/main/java/com/example/backend/controller/FeatureController.java) | GET 1 | — | — |
| `/api/v1/filter-presets` | [FilterPresetController](../../../backend/src/main/java/com/example/backend/controller/FilterPresetController.java) | DELETE 1 GET 4 POST 1 PUT 1 | — | — |
| `/api/v1/integrations/whatsapp/config` | [WhatsAppConfigController](../../../backend/src/main/java/com/example/backend/integrations/WhatsAppConfigController.java) | DELETE 1 GET 1 POST 1 PUT 2 | ADMIN, SUPER_ADMIN | — |
| `/api/v1/leads` | [LeadExportController](../../../backend/src/main/java/com/example/backend/controller/LeadExportController.java) | GET 1 | — | par méthode : ADDON_EXPORT |
| `/api/v1/leads` | [LeadImportController](../../../backend/src/main/java/com/example/backend/controller/LeadImportController.java) | GET 2 POST 1 | — | — |
| `/api/v1/learning/journey (…)` | [JourneyController](../../../backend/src/main/java/com/example/backend/learning/JourneyController.java) | GET 1 | — | MODULE_JOURNEY |
| `/api/v1/lots/{lotId}/reservations` | [LotReservationController](../../../backend/src/main/java/com/example/backend/controller/LotReservationController.java) | GET 1 POST 3 | — | MODULE_NEUF |
| `/api/v1/marketplace` | [MarketplaceController](../../../backend/src/main/java/com/example/backend/controller/MarketplaceController.java) | GET 11 POST 10 | ADMIN, PRO | MODULE_MANDATE_MARKETPLACE |
| `/api/v1/me` | [AccountController](../../../backend/src/main/java/com/example/backend/account/AccountController.java) | DELETE 1 GET 2 PUT 2 | ADMIN, PRO, MANAGER, SUPER_ADMIN | — |
| `/api/v1/messages` | [MessageController](../../../backend/src/main/java/com/example/backend/controller/MessageController.java) | GET 2 POST 1 | — | — |
| `/api/v1/metrics` | [MetricsController](../../../backend/src/main/java/com/example/backend/controller/MetricsController.java) | GET 1 | — | — |
| `/api/v1/next-actions` | [NextActionController](../../../backend/src/main/java/com/example/backend/controller/NextActionController.java) | GET 2 POST 1 PUT 1 | — | MODULE_NEXT_ACTIONS |
| `/api/v1/notifications` | [NotificationController](../../../backend/src/main/java/com/example/backend/controller/NotificationController.java) | GET 3 PATCH 2 POST 2 | — | — |
| `/api/v1/observability` | [ObservabilityController](../../../backend/src/main/java/com/example/backend/controller/ObservabilityController.java) | GET 1 POST 1 | — | — |
| `/api/v1/onboarding` | [TrialChecklistController](../../../backend/src/main/java/com/example/backend/adoption/TrialChecklistController.java) | GET 1 | — | — |
| `/api/v1/onboarding` | [TenantOnboardingController](../../../backend/src/main/java/com/example/backend/controller/TenantOnboardingController.java) | GET 1 POST 2 | — | — |
| `/api/v1/organization-settings` | [OrganizationSettingsController](../../../backend/src/main/java/com/example/backend/controller/OrganizationSettingsController.java) | DELETE 1 GET 6 POST 1 PUT 5 | — | — |
| `/api/v1/outbound/messages` | [OutboundMessageController](../../../backend/src/main/java/com/example/backend/controller/OutboundMessageController.java) | GET 3 POST 2 | — | — |
| `/api/v1/parties-prenantes` | [PartiePrenanteController](../../../backend/src/main/java/com/example/backend/controller/PartiePrenanteController.java) | DELETE 1 GET 2 POST 1 PUT 1 | — | — |
| `/api/v1/performance` | [PerformanceController](../../../backend/src/main/java/com/example/backend/controller/PerformanceController.java) | GET 2 POST 1 | — | — |
| `/api/v1/programs` | [RealEstateProgramController](../../../backend/src/main/java/com/example/backend/controller/RealEstateProgramController.java) | GET 3 PATCH 1 POST 3 | — | MODULE_NEUF |
| `/api/v1/programs/{programId}/lots` | [ProgramLotController](../../../backend/src/main/java/com/example/backend/controller/ProgramLotController.java) | GET 1 PATCH 1 POST 1 | — | MODULE_NEUF |
| `/api/v1/referral` | [ReferralController](../../../backend/src/main/java/com/example/backend/referral/ReferralController.java) | GET 2 POST 1 PUT 1 | — | — |
| `/api/v1/reports` | [ReportingController](../../../backend/src/main/java/com/example/backend/controller/ReportingController.java) | GET 14 POST 1 | — | — |
| `/api/v1/reports/appointment-reminders` | [AppointmentReminderReportController](../../../backend/src/main/java/com/example/backend/controller/AppointmentReminderReportController.java) | GET 5 | — | — |
| `/api/v1/reports/consent-audit` | [ConsentAuditReportController](../../../backend/src/main/java/com/example/backend/controller/ConsentAuditReportController.java) | GET 2 | — | — |
| `/api/v1/scheduled-reports` | [ScheduledReportController](../../../backend/src/main/java/com/example/backend/controller/ScheduledReportController.java) | DELETE 1 GET 2 POST 2 PUT 1 | — | — |
| `/api/v1/search` | [SearchController](../../../backend/src/main/java/com/example/backend/controller/SearchController.java) | GET 2 | — | — |
| `/api/v1/smart-suggestions` | [SmartSuggestionsController](../../../backend/src/main/java/com/example/backend/controller/SmartSuggestionsController.java) | GET 3 POST 3 | — | — |
| `/api/v1/status-change-requests` | [StatusChangeRequestController](../../../backend/src/main/java/com/example/backend/workflow/approval/StatusChangeRequestController.java) | GET 1 POST 3 | — | — |
| `/api/v1/system/config` | [SystemConfigController](../../../backend/src/main/java/com/example/backend/controller/SystemConfigController.java) | GET 6 POST 2 PUT 5 | SUPER_ADMIN | — |
| `/api/v1/tasks` | [TaskController](../../../backend/src/main/java/com/example/backend/controller/TaskController.java) | DELETE 1 GET 2 POST 3 PUT 1 | — | — |
| `/api/v1/team` | [TeamController](../../../backend/src/main/java/com/example/backend/controller/TeamController.java) | GET 2 PUT 3 | — | — |
| `/api/v1/user-preferences` | [UserPreferencesAdminController](../../../backend/src/main/java/com/example/backend/controller/UserPreferencesAdminController.java) | DELETE 2 GET 4 POST 3 PUT 5 | — | — |
| `/api/v1/user/preferences` | [UserPreferencesController](../../../backend/src/main/java/com/example/backend/controller/UserPreferencesController.java) | DELETE 1 GET 4 POST 4 PUT 4 | — | — |
| `/api/v1/users` | [UserController](../../../backend/src/main/java/com/example/backend/controller/UserController.java) | GET 1 | — | — |
| `/api/v1/users` | [UserInvitationController](../../../backend/src/main/java/com/example/backend/controller/UserInvitationController.java) | POST 1 | — | — |
| `/api/v1/visits/settings` | [VisitSettingsController](../../../backend/src/main/java/com/example/backend/visits/VisitSettingsController.java) | GET 1 PUT 1 | — | MODULE_VISIT_BOOKING |
| `/api/v1/workflow` | [WorkflowController](../../../backend/src/main/java/com/example/backend/controller/WorkflowController.java) | DELETE 1 GET 6 POST 6 PUT 1 | — | — |
| `/api/v1/workflow/simulations` | [WorkflowSimulationController](../../../backend/src/main/java/com/example/backend/controller/WorkflowSimulationController.java) | GET 2 POST 1 | — | — |
| `/api/v1/workflow/templates` | [WorkflowTemplateController](../../../backend/src/main/java/com/example/backend/controller/WorkflowTemplateController.java) | GET 1 POST 2 | — | — |
| `/api/v2/annonces` | [AnnonceControllerV2](../../../backend/src/main/java/com/example/backend/controller/v2/AnnonceControllerV2.java) | DELETE 1 GET 3 POST 1 PUT 1 | — | — |
| `/api/v2/dossiers` | [DossierControllerV2](../../../backend/src/main/java/com/example/backend/controller/v2/DossierControllerV2.java) | DELETE 1 GET 3 PATCH 1 POST 1 | — | — |
| `/api/whatsapp/templates` | [WhatsAppTemplateController](../../../backend/src/main/java/com/example/backend/controller/WhatsAppTemplateController.java) | DELETE 1 GET 9 POST 12 PUT 1 | — | — |
| `/api/workflow-admin/referentials` | [WorkflowAdminController](../../../backend/src/main/java/com/example/backend/controller/WorkflowAdminController.java) | DELETE 1 GET 6 POST 3 PUT 1 | — | — |

## Espace propriétaire (rôle OWNER) (2)

| Chemin de base | Contrôleur | Points d'accès | Rôles (classe) | Module |
|---|---|---|---|---|
| `/api/v1/owner` | [OwnerMandateController](../../../backend/src/main/java/com/example/backend/controller/OwnerMandateController.java) | GET 10 POST 15 | OWNER | — |
| `/api/v1/owner` | [OwnerSpaceController](../../../backend/src/main/java/com/example/backend/controller/OwnerSpaceController.java) | DELETE 2 GET 7 POST 7 PUT 3 | OWNER | — |

## Portail et accès publics (sans compte) (12)

| Chemin de base | Contrôleur | Points d'accès | Rôles (classe) | Module |
|---|---|---|---|---|
| `/api/v1/portal` | [PortalPublicController](../../../backend/src/main/java/com/example/backend/controller/PortalPublicController.java) | GET 5 POST 2 | — | — |
| `/api/v1/portal` | [VisitBookingController](../../../backend/src/main/java/com/example/backend/visits/VisitBookingController.java) | DELETE 1 GET 2 POST 1 | — | — |
| `/api/v1/portal/agences` | [PortalAgencyController](../../../backend/src/main/java/com/example/backend/branding/PortalAgencyController.java) | GET 2 | — | — |
| `/api/v1/portal/alerts` | [PortalAlertController](../../../backend/src/main/java/com/example/backend/portal/PortalAlertController.java) | DELETE 1 GET 2 POST 1 | — | — |
| `/api/v1/portal/conversation` | [PortalConversationController](../../../backend/src/main/java/com/example/backend/controller/PortalConversationController.java) | GET 1 POST 2 | — | — |
| `/api/v1/portal/domaines` | [PortalDomainController](../../../backend/src/main/java/com/example/backend/branding/PortalDomainController.java) | GET 2 | — | — |
| `/api/v1/portal/espace-client` | [ClientSpaceController](../../../backend/src/main/java/com/example/backend/clientspace/ClientSpaceController.java) | GET 2 POST 6 | — | — |
| `/api/v1/portal/owner/signup` | [OwnerSignupController](../../../backend/src/main/java/com/example/backend/controller/OwnerSignupController.java) | POST 2 | — | — |
| `/api/v1/portal/prices` | [PortalPricesController](../../../backend/src/main/java/com/example/backend/portal/PortalPricesController.java) | GET 1 | — | — |
| `/api/v1/portal/programmes` | [PortalProgramController](../../../backend/src/main/java/com/example/backend/neuf/PortalProgramController.java) | GET 2 POST 1 | — | — |
| `/api/v1/portal/referral` | [ReferralPublicController](../../../backend/src/main/java/com/example/backend/referral/ReferralPublicController.java) | GET 1 POST 1 | — | — |
| `/api/v1/portal/verification` | [PortalVerificationController](../../../backend/src/main/java/com/example/backend/portal/PortalVerificationController.java) | GET 1 | — | — |

## Rappels de prestataires (webhooks entrants) (5)

| Chemin de base | Contrôleur | Points d'accès | Rôles (classe) | Module |
|---|---|---|---|---|
| `/api/v1/webhooks/docusign` | [DocuSignWebhookController](../../../backend/src/main/java/com/example/backend/esign/DocuSignWebhookController.java) | POST 1 | — | — |
| `/api/v1/webhooks/stripe (…)` | [StripeWebhookController](../../../backend/src/main/java/com/example/backend/billing/StripeWebhookController.java) | POST 1 | — | — |
| `/api/v1/webhooks/twilio/voice/{token}` | [TwilioVoiceWebhookController](../../../backend/src/main/java/com/example/backend/voice/TwilioVoiceWebhookController.java) | POST 3 | — | — |
| `/api/v1/webhooks/whatsapp` | [WhatsAppWebhookController](../../../backend/src/main/java/com/example/backend/controller/WhatsAppWebhookController.java) | GET 1 POST 1 | — | — |
| `/api/v1/whatsapp/webhooks` | [WhatsAppTemplateWebhookController](../../../backend/src/main/java/com/example/backend/controller/WhatsAppTemplateWebhookController.java) | GET 1 POST 1 | — | — |
