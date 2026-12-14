package com.example.backend.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Critères de recherche d'un acheteur ou locataire. Tous facultatifs ; seuls les critères
 * renseignés comptent dans le matching.
 *
 * @param transactionTypes SALE, RENT, LEASE, EXCHANGE
 * @param categories APARTMENT, HOUSE, STUDIO, COMMERCIAL
 * @param furnished null = indifférent
 * @param equipments équipements souhaités (piscine, parking, vue mer, ...)
 * @param acceptedConditions états acceptés : neuf, bon_etat, a_rafraichir, a_renover
 * @param roomsMin nombre de pièces minimum
 * @param bedroomsMin nombre de chambres minimum
 * @param petsRequired {@code true} si le client a un animal ; null = indifférent
 * @param districts quartiers souhaités
 * @param centerLat latitude du secteur recherché (avec {@code centerLng} et {@code maxDistanceKm})
 * @param centerLng longitude du secteur recherché
 * @param maxDistanceKm rayon autour du secteur, en km
 */
public record DossierSearchCriteria(
        @Size(max = 4) List<String> transactionTypes,
        @Size(max = 10) List<String> categories,
        @Size(max = 20) List<@Size(max = 100) String> cities,
        @PositiveOrZero BigDecimal budgetMin,
        @PositiveOrZero BigDecimal budgetMax,
        @PositiveOrZero Double surfaceMin,
        @PositiveOrZero Double surfaceMax,
        Boolean furnished,
        @Size(max = 20) List<@Size(max = 60) String> equipments,
        @Size(max = 4) List<String> acceptedConditions,
        @Min(1) @Max(50) Integer roomsMin,
        @Min(0) @Max(50) Integer bedroomsMin,
        Boolean petsRequired,
        @Size(max = 20) List<@Size(max = 100) String> districts,
        @DecimalMin("-90") @DecimalMax("90") Double centerLat,
        @DecimalMin("-180") @DecimalMax("180") Double centerLng,
        @DecimalMin("0.1") @DecimalMax("200") Double maxDistanceKm) {

    /** Critères d'avant les pièces, quartiers et distances : ces champs restent absents. */
    public DossierSearchCriteria(
            List<String> transactionTypes,
            List<String> categories,
            List<String> cities,
            BigDecimal budgetMin,
            BigDecimal budgetMax,
            Double surfaceMin,
            Double surfaceMax,
            Boolean furnished,
            List<String> equipments,
            List<String> acceptedConditions) {
        this(
                transactionTypes,
                categories,
                cities,
                budgetMin,
                budgetMax,
                surfaceMin,
                surfaceMax,
                furnished,
                equipments,
                acceptedConditions,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    public boolean isEmpty() {
        return isEmpty(transactionTypes)
                && isEmpty(categories)
                && isEmpty(cities)
                && budgetMin == null
                && budgetMax == null
                && surfaceMin == null
                && surfaceMax == null
                && furnished == null
                && isEmpty(equipments)
                && isEmpty(acceptedConditions)
                && roomsMin == null
                && bedroomsMin == null
                && petsRequired == null
                && isEmpty(districts)
                && !hasCenter();
    }

    /** Un secteur est un point et un rayon, ensemble. */
    public boolean hasCenter() {
        return centerLat != null && centerLng != null && maxDistanceKm != null;
    }

    private static boolean isEmpty(List<?> l) {
        return l == null || l.isEmpty();
    }
}
