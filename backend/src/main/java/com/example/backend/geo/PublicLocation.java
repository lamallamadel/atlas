package com.example.backend.geo;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Position publiée sur le portail. En mode {@code APPROXIMATE} (défaut) le point précis ne sort
 * jamais : le portail reçoit le centre de la case de {@link #CELL} degrés qui le contient (même
 * centre pour toute la case, donc rien à soustraire pour retrouver le point) et dessine une zone de
 * {@link #APPROX_RADIUS_M} m qui couvre toute la case. En mode {@code EXACT} le point est publié
 * tel quel (choix de l'agent).
 */
public final class PublicLocation {

    public static final String EXACT = "EXACT";
    public static final String APPROXIMATE = "APPROXIMATE";
    public static final int APPROX_RADIUS_M = 300;

    /**
     * Côté de la case, en degrés (≈ 330 m nord-sud) : sa demi-diagonale reste sous {@link
     * #APPROX_RADIUS_M} au Maroc. La recherche par zone de carte s'aligne sur cette grille.
     */
    public static final double CELL = 0.003;

    private PublicLocation() {}

    /** {@code null} si l'annonce n'a pas de point. */
    public static Map<String, Object> of(
            Long annonceId, Double latitude, Double longitude, String precision) {
        if (latitude == null || longitude == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        if (EXACT.equals(precision)) {
            out.put("latitude", round(latitude, 5));
            out.put("longitude", round(longitude, 5));
            out.put("precision", EXACT);
            return out;
        }
        out.put("latitude", round(cellCentre(latitude), 5));
        out.put("longitude", round(cellCentre(longitude), 5));
        out.put("precision", APPROXIMATE);
        out.put("radiusMeters", APPROX_RADIUS_M);
        return out;
    }

    /** Centre de la case de la grille qui contient {@code v}. */
    static double cellCentre(double v) {
        return (Math.floor(v / CELL) + 0.5) * CELL;
    }

    private static double round(double v, int digits) {
        double f = Math.pow(10, digits);
        return Math.round(v * f) / f;
    }
}
