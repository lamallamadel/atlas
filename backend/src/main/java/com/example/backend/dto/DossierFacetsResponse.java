package com.example.backend.dto;

import java.util.List;

/**
 * Compteurs de la liste des dossiers (SF-03 EX-CRM-049 et 050), sur les dossiers que l'utilisateur
 * a le droit de voir et pour les filtres en cours (agent, recherche, source, annonce).
 *
 * <p>{@code types} ignore le type et l'étape choisis : leur somme est {@code total}. {@code
 * statuses} et {@code stages} comptent dans le type choisi, tous types confondus sans type.
 */
public record DossierFacetsResponse(
        long total, List<TypeCount> types, List<StatusCount> statuses, List<StageCount> stages) {

    /** Nombre de dossiers d'un type ; un type sans dossier n'est pas renvoyé. */
    public record TypeCount(String caseType, long count) {}

    /**
     * Les six états communs, toujours tous présents, dans l'ordre de l'entonnoir. L'écran n'en
     * garde aucune liste (R-CRM-11) : {@code label} est le mot à afficher, {@code statusCode} le
     * code de nomenclature de l'état, {@code stage} vaut {@code OPEN}, {@code WON} ou {@code LOST}.
     */
    public record StatusCount(
            String status, String statusCode, String label, String stage, long count) {}

    /**
     * Étapes du type choisi, dans l'ordre de son workflow (celui que l'agence a publié, sinon le
     * modèle système) ; vide sans type choisi. {@code stage} vaut {@code OPEN}, {@code WON} ou
     * {@code LOST}, {@code null} pour une étape que le workflow ne connaît plus mais où des
     * dossiers se trouvent encore.
     */
    public record StageCount(String statusCode, String label, String stage, long count) {}
}
