package com.example.backend.security;

import java.util.Map;
import java.util.TreeMap;

/**
 * Entités qui échappent au filtre d'agence ({@code orgIdFilter}) : chacune est déclarée ici avec la
 * raison pour laquelle elle n'en a pas besoin, et la façon dont son accès est protégé.
 *
 * <p>{@code BaseEntity} ne fait que <em>déclarer</em> le filtre ; il ne s'applique qu'aux entités
 * qui portent {@code @Filter(name = "orgIdFilter")}. Une nouvelle entité sans filtre fait échouer
 * {@link UnfilteredEntitiesInventoryBackendE2ETest} tant qu'elle n'est pas classée ici. Les entités
 * {@link Kind#AGENCY_DATA} sont couvertes par des lignes marquées dans {@link
 * TenantIsolationSweepBackendE2ETest}.
 */
final class UnfilteredEntities {

    enum Kind {
        /** Données d'une agence, lues par un service qui compare l'agence lui-même. */
        AGENCY_DATA,
        /** Rattachée à un dossier sans colonne d'agence : on passe par le dossier (filtré). */
        THROUGH_DOSSIER,
        /**
         * Lie deux organisations (bourse aux mandats) : accès par les services dédiés seulement.
         */
        CROSS_ORG,
        /** Espace client : borné au lien (jeton) du client, contrôles explicites. */
        CLIENT_PORTAL,
        /** Tenue par la plateforme (abonnements, quotas, modules…) : routes SUPER_ADMIN. */
        PLATFORM,
        /** Réglage ou trace d'un utilisateur ou d'une agence, lus par clé (agence, utilisateur). */
        KEYED_BY_ORG_OR_USER,
        /** Sans donnée d'agence (référentiel commun, vérification de téléphone, portail public). */
        GLOBAL
    }

    record Entry(Kind kind, String reason) {}

    static final Map<String, Entry> REGISTRY = new TreeMap<>();

    private static void add(String entity, Kind kind, String reason) {
        REGISTRY.put(entity, new Entry(kind, reason));
    }

    static {
        add(
                "LeadActivity",
                Kind.THROUGH_DOSSIER,
                "lead_activity : lecture après le dossier filtré (lot T4)");

        add(
                "AnnonceAnalysis",
                Kind.AGENCY_DATA,
                "écrite par AnnonceAnalysisService, lue à travers l'annonce filtrée");
        add("DataExportRequestEntity", Kind.AGENCY_DATA, "DataExportController.ownExport (lot T4)");
        add(
                "WebhookSubscriptionEntity",
                Kind.AGENCY_DATA,
                "WebhookService.getSubscription(id, orgId)");
        add("WebhookDeliveryEntity", Kind.AGENCY_DATA, "lu par l'abonnement de l'agence");
        add(
                "ApiKeyEntity",
                Kind.AGENCY_DATA,
                "ApiKeyService.getApiKey(id, orgId) ; recherche par empreinte à"
                        + " l'authentification");
        add(
                "OAuthApp",
                Kind.AGENCY_DATA,
                "OAuthAppService (agence comparée) ; recherche par client_id au jeton");
        add(
                "CustomDomainMappingEntity",
                Kind.AGENCY_DATA,
                "domaine personnalisé de l'agence, ADMIN");
        add("WhiteLabelConfigEntity", Kind.AGENCY_DATA, "WhiteLabelService.findByOrgId");
        add(
                "AgencyFeedbackEntity",
                Kind.AGENCY_DATA,
                "AgencyFeedbackService : une ligne par agence, lue et écrite par findByOrgId(agence"
                        + " courante) ; la liste de toutes les agences est SUPER_ADMIN"
                        + " (PlatformAdoptionController)");
        add(
                "SuggestionFeedback",
                Kind.AGENCY_DATA,
                "retours sur suggestions, écrits pour l'agence courante");
        add(
                "UserBehaviorPattern",
                Kind.AGENCY_DATA,
                "habitudes d'un utilisateur, par agence et utilisateur");
        add("AnalyticsMetricEntity", Kind.AGENCY_DATA, "mesures par agence, lues par agence");
        add("AppointmentReminderMetricsEntity", Kind.AGENCY_DATA, "mesures des rappels par agence");
        add("ConsentRequest", Kind.AGENCY_DATA, "demande d'accord liée à un dossier de l'agence");

        add(
                "MessageTemplate",
                Kind.AGENCY_DATA,
                "modèles de l'agence ou partagés (default), lus avec l'agence (lot T4)");
        add(
                "SuggestionTemplate",
                Kind.AGENCY_DATA,
                "modèles de l'agence ou partagés (default), listés avec l'agence");

        add(
                "PropertyEntity",
                Kind.CROSS_ORG,
                "ADR 0015 : espace propriétaire, mandat ou EntrustedPropertyService");
        add("PropertyOwnerEntity", Kind.CROSS_ORG, "ADR 0015 : EntrustedPropertyService");
        add("MandateEntity", Kind.CROSS_ORG, "ADR 0005 : MandateLifecycleService");
        add("MandateRequestEntity", Kind.CROSS_ORG, "ADR 0005 : MandateMarketplaceService");
        add("MandateProposalEntity", Kind.CROSS_ORG, "ADR 0005 : MandateMarketplaceService");
        add("MandateInvitationEntity", Kind.CROSS_ORG, "ADR 0005");
        add("MandateOfferEntity", Kind.CROSS_ORG, "ADR 0005 : MandateOfferService");
        add("MandateDocumentEntity", Kind.CROSS_ORG, "ADR 0005 : MandateDocumentService");
        add("MandateSignatureEntity", Kind.CROSS_ORG, "ADR 0005 : MandateSignatureService");
        add("MarketplaceMessageEntity", Kind.CROSS_ORG, "ADR 0005 : fil propriétaire / agence");
        add("AgencyReviewEntity", Kind.CROSS_ORG, "avis d'un propriétaire sur une agence");
        add("LeadConversationLinkEntity", Kind.CROSS_ORG, "lien lead / conversation propriétaire");

        add("ClientAppointmentRequest", Kind.CLIENT_PORTAL, "espace client : lien du client");
        add("ClientAuthToken", Kind.CLIENT_PORTAL, "espace client : empreinte du jeton");
        add("ClientSatisfactionSurvey", Kind.CLIENT_PORTAL, "espace client : lien du client");
        add("ClientSecureMessage", Kind.CLIENT_PORTAL, "espace client : lien du client");

        add(
                "AgencyRequestEntity",
                Kind.PLATFORM,
                "demandes d'agence : dépôt public sans lecture, décision SUPER_ADMIN");
        add("SupportAccessEntity", Kind.PLATFORM, "accès support de l'équipe Atlas, SUPER_ADMIN");
        add("PlatformJournalEntry", Kind.PLATFORM, "journal de la plateforme, SUPER_ADMIN");
        add(
                "IntegrationAppStatus",
                Kind.PLATFORM,
                "application suspendue ou en accès anticipé pour toutes les agences (SF-15)");
        add(
                "IntegrationTester",
                Kind.PLATFORM,
                "testeurs d'une application en accès anticipé, inscrits par l'équipe Atlas"
                        + " (SF-15)");
        add("AgencySubscriptionEntity", Kind.PLATFORM, "abonnement (lot 5), routes de facturation");
        add("AgencyInvoiceEntity", Kind.PLATFORM, "factures (lot 5)");
        add("AgencyInvoiceCounterEntity", Kind.PLATFORM, "numérotation des factures");
        add("FeatureFlagEntity", Kind.PLATFORM, "modules par agence");
        add(
                "MessageQuotaUsageEntity",
                Kind.PLATFORM,
                "messages inclus (compte Atlas) : MessageQuotaService par agence, routes"
                        + " SUPER_ADMIN");
        add(
                "PortalAssistantDayEntity",
                Kind.KEYED_BY_ORG_OR_USER,
                "compteur du jour de l'assistant du portail (SF-33) : PortalAssistantDays, lu et"
                        + " écrit par organisation, sans donnée personnelle");
        add(
                "PortalAssistantCommonSettingsEntity",
                Kind.PLATFORM,
                "réglages de l'assistant du portail commun (SF-33, EX-AGT-110) : une seule ligne,"
                        + " écrite par SUPER_ADMIN sur /api/v1/admin/portal-assistant, sans donnée"
                        + " d'agence");
        add(
                "PortalAssistantAdvertiserDayEntity",
                Kind.PLATFORM,
                "compteur du jour de l'assistant du portail commun par annonceur (SF-33,"
                        + " EX-AGT-111) : écrit par les routes publiques de l'assistant, lu par"
                        + " SUPER_ADMIN sur /api/v1/admin/portal-assistant, sans donnée"
                        + " personnelle ; aucune agence ne le lit");
        add("RateLimitTier", Kind.PLATFORM, "quotas, /api/v1/admin/**");
        add("TenantProvisioningEntity", Kind.PLATFORM, "provisionnement, SUPER_ADMIN");
        add("TenantUsageEntity", Kind.PLATFORM, "consommation par agence");
        add("ApiUsageEntity", Kind.PLATFORM, "consommation de l'API publique");
        add("SystemConfig", Kind.PLATFORM, "configuration de la plateforme, SUPER_ADMIN");
        add(
                "ReferralPartnerEntity",
                Kind.PLATFORM,
                "parrainage (SF-14) : fiche lue par org_id de l'agence, back-office SUPER_ADMIN");
        add("ReferralCodeEntity", Kind.PLATFORM, "parrainage : codes du recommandant");
        add(
                "ReferralAttributionEntity",
                Kind.PLATFORM,
                "parrainage : lues par le recommandant de l'agence, back-office SUPER_ADMIN");
        add("ReferralRewardEntity", Kind.PLATFORM, "parrainage : récompenses du recommandant");
        add("ReferralPayoutEntity", Kind.PLATFORM, "parrainage : versements, SUPER_ADMIN");

        add(
                "OrganizationEntity",
                Kind.KEYED_BY_ORG_OR_USER,
                "registre des organisations (ADR 0005), lu par org_id");
        add(
                "OrganizationSettings",
                Kind.KEYED_BY_ORG_OR_USER,
                "lot T2 : agence du chemin = agence de la requête");
        add(
                "UserPreferencesEntity",
                Kind.KEYED_BY_ORG_OR_USER,
                "lot T2 : ses préférences seulement");
        add("TenantOnboardingEntity", Kind.KEYED_BY_ORG_OR_USER, "agence et utilisateur du jeton");
        add("PhoneVerificationEntity", Kind.GLOBAL, "inscription d'un propriétaire, par numéro");
        add("PortalAlertEntity", Kind.GLOBAL, "alertes des visiteurs du portail, par numéro");
        add(
                "LlmProviderConfig",
                Kind.KEYED_BY_ORG_OR_USER,
                "SF-29 : fournisseur d'IA de l'agence ou ligne PLATFORM, lu par orgId explicite");
    }

    private UnfilteredEntities() {}
}
