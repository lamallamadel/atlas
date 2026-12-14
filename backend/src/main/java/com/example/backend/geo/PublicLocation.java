package com.example.backend.geo;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Position publiée sur le portail. En mode {@code APPROXIMATE} (défaut) le point précis ne sort
 * jamais : il est décalé de 0 à 150 m de façon stable pour l'annonce, et le portail dessine une
 * zone de {@link #APPROX_RADIUS_M} m qui le contient toujours. En mode {@code EXACT} le point est
 * publié tel quel (choix de l'agent).
 */
public final class PublicLocation {

    public static final String EXACT = "EXACT";
    public static final String APPROXIMATE = "APPROXIMATE";
    public static final int APPROX_RADIUS_M = 300;

    private static final double METERS_PER_DEGREE = 111_320.0;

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
        Random rnd = new Random(31L * (annonceId == null ? 0 : annonceId) + 7919L);
        double angle = rnd.nextDouble() * 2 * Math.PI;
        double distance = rnd.nextDouble() * 150.0;
        double dLat = distance * Math.cos(angle) / METERS_PER_DEGREE;
        double dLng =
                distance
                        * Math.sin(angle)
                        / (METERS_PER_DEGREE * Math.max(0.1, Math.cos(Math.toRadians(latitude))));
        out.put("latitude", round(latitude + dLat, 4));
        out.put("longitude", round(longitude + dLng, 4));
        out.put("precision", APPROXIMATE);
        out.put("radiusMeters", APPROX_RADIUS_M);
        return out;
    }

    private static double round(double v, int digits) {
        double f = Math.pow(10, digits);
        return Math.round(v * f) / f;
    }
}
