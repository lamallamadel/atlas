package com.example.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Ce qui compte pour un dossier selon son type, pour une ligne de la liste et son aperçu (SF-03
 * EX-CRM-051) : la recherche ou le bien confié, le chiffre clé et la prochaine échéance. Lu par lot
 * pour la page affichée ; la réponse de la liste ne change pas.
 *
 * @param caseType type du dossier, {@code CRM_LEAD} quand il n'est pas renseigné
 * @param subject absent tant que ni projet ni bien ne sont connus
 * @param amount absent quand le type n'a pas de chiffre clé ou qu'il n'est pas renseigné
 * @param next absent quand rien n'est prévu
 * @param pieces avancement des pièces attendues (EX-CRM-062) ; absent quand le type n'en a pas
 */
public record DossierSummaryResponse(
        Long id,
        String caseType,
        Subject subject,
        Amount amount,
        NextStep next,
        PieceProgress pieces) {

    public static final String SUBJECT_SEARCH = "SEARCH";
    public static final String SUBJECT_PROPERTY = "PROPERTY";

    public static final String AMOUNT_BUDGET_MAX = "BUDGET_MAX";
    public static final String AMOUNT_RENT_MAX = "RENT_MAX";
    public static final String AMOUNT_LISTED_PRICE = "LISTED_PRICE";
    public static final String AMOUNT_ASKED_RENT = "ASKED_RENT";

    public static final String NEXT_APPOINTMENT = "APPOINTMENT";
    public static final String NEXT_TASK = "TASK";

    /**
     * Recherche d'un acquéreur ou d'un locataire ({@code SEARCH} : catégories, villes et quartiers
     * souhaités, minimums de surface, de pièces et de chambres), ou bien confié par un vendeur ou
     * un bailleur ({@code PROPERTY} : son titre, sa catégorie, sa ville et son quartier). L'adresse
     * et le titre foncier n'y figurent jamais.
     */
    public record Subject(
            String kind,
            String title,
            List<String> categories,
            Double surface,
            Integer rooms,
            Integer bedrooms,
            List<String> cities,
            List<String> districts) {}

    /**
     * @param kind {@code BUDGET_MAX}, {@code RENT_MAX}, {@code LISTED_PRICE} ou {@code ASKED_RENT}
     * @param currency absente quand la source n'en porte pas (critères de recherche)
     */
    public record Amount(BigDecimal value, String currency, String kind) {}

    /**
     * @param kind {@code APPOINTMENT} ou {@code TASK}
     * @param title intitulé de la tâche ; absent pour un rendez-vous
     * @param place lieu du rendez-vous ; absent pour une tâche
     * @param at date du rendez-vous ou échéance de la tâche ; absente pour une tâche sans échéance
     * @param late échéance dépassée
     */
    public record NextStep(
            String kind, Long id, String title, String place, LocalDateTime at, boolean late) {}

    /** Pièces reçues sur pièces attendues. */
    public record PieceProgress(int received, int total) {}
}
