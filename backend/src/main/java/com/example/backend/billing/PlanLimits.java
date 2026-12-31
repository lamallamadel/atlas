package com.example.backend.billing;

import java.util.Map;

/**
 * Quotas de chaque niveau (grille du 2026-12-29, SF-08). Un quota « par siège » est multiplié par
 * le nombre d'utilisateurs payés et partagé dans toute l'agence ; les autres valent pour l'agence.
 * {@code -1} = sans limite.
 *
 * <p>Appliqués dans le code : messages WhatsApp et SMS ({@code MessageQuotaService}), demandes à
 * Atlas IA et demandes avancées ({@code AssistantSettings}, {@code LlmBrainHeaders}), débit et
 * nombre de clés d'API ({@code ApiKeyLimits}), campagnes en cours ou à venir ({@code
 * CampaignService}). Les autres sont décidés et écrits ici, sans contrôle encore : stockage,
 * mandats signés, dossiers, annonces, propositions de la bourse, rapports programmés, comptes de
 * messagerie reliés.
 */
public record PlanLimits(
        /** Messages WhatsApp à modèle par mois et par siège (un SMS compte 10). */
        int messagesPerSeat,
        /** Demandes à Atlas IA par mois et par siège, avancées comprises. */
        int aiRequestsPerSeat,
        /** Dont demandes à l'IA avancée, par mois et par siège ; 0 = IA rapide seulement. */
        int advancedAiRequestsPerSeat,
        /** L'IA avancée réfléchit plus longtemps (Réseau). */
        boolean deeperAiThinking,
        /** L'IA lit les photos et les pièces jointes, si l'administrateur le permet. */
        boolean aiReadsFiles,
        int storageGbPerSeat,
        int signedMandatesPerSeat,
        int activeDossiersPerSeat,
        /** Annonces en ligne par siège ; -1 = sans limite. */
        int listingsPerSeat,
        int marketplaceProposalsPerSeat,
        /** Campagnes en cours ou à venir pour l'agence ; -1 = sans limite. */
        int activeCampaigns,
        int scheduledReports,
        /** Requêtes par minute et par clé d'API ; 0 = pas d'API publique. */
        int apiRequestsPerMinute,
        int apiKeys,
        int mailAccountsPerSeat) {

    /** Plafond de dossiers actifs d'une agence, quel que soit son nombre de sièges. */
    public static final int MAX_ACTIVE_DOSSIERS_PER_AGENCY = 300_000;

    private static final Map<Plan, PlanLimits> BY_PLAN =
            Map.of(
                    Plan.ESSENTIEL,
                    new PlanLimits(50, 100, 0, false, false, 2, 5, 1_000, 50, 3, 2, 2, 0, 0, 1),
                    Plan.AGENCE,
                    new PlanLimits(
                            100, 500, 0, false, true, 5, 15, 5_000, 200, 10, 20, 10, 60, 2, 2),
                    Plan.PREMIUM,
                    new PlanLimits(
                            150, 1_500, 100, false, true, 10, 40, 15_000, -1, 25, -1, 50, 600, 10,
                            3),
                    Plan.RESEAU,
                    new PlanLimits(
                            200, 3_000, 150, true, true, 20, 80, 20_000, -1, 50, -1, 100, 600, 25,
                            5));

    public static PlanLimits of(Plan plan) {
        return BY_PLAN.get(plan == null ? Plan.ESSENTIEL : plan);
    }

    /** Messages inclus pour l'agence ce mois. */
    public int messages(int seats) {
        return messagesPerSeat * Math.max(1, seats);
    }

    /** Demandes à Atlas IA incluses pour l'agence ce mois. */
    public int aiRequests(int seats) {
        return aiRequestsPerSeat * Math.max(1, seats);
    }

    /** Demandes avancées incluses pour l'agence ce mois. */
    public int advancedAiRequests(int seats) {
        return advancedAiRequestsPerSeat * Math.max(1, seats);
    }

    public boolean advancedAi() {
        return advancedAiRequestsPerSeat > 0;
    }
}
