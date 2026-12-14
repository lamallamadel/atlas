package com.example.backend.branding;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Couleurs de marque d'une agence (SF-13, EX-MB-004). Chacune sert de fond sous un texte blanc
 * (bandeaux, boutons) : elle doit donc offrir un contraste d'au moins 4,5:1 avec le blanc (WCAG
 * 1.4.3), sinon l'agence la change.
 */
public final class BrandColors {

    public static final double MIN_CONTRAST_WITH_WHITE = 4.5;

    private static final Pattern HEX = Pattern.compile("^#[0-9a-f]{6}$");

    private BrandColors() {}

    /**
     * Couleur écrite comme on la stocke : {@code #rrggbb} en minuscules ; null si vide.
     *
     * @throws IllegalArgumentException couleur mal écrite ou trop claire sous un texte blanc
     */
    public static String normalize(String value, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String c = value.trim().toLowerCase(Locale.ROOT);
        if (!c.startsWith("#")) {
            c = "#" + c;
        }
        if (!HEX.matcher(c).matches()) {
            throw new IllegalArgumentException(
                    label + " doit s'écrire en six chiffres hexadécimaux, par exemple #0d2c4a.");
        }
        if (contrastWithWhite(c) < MIN_CONTRAST_WITH_WHITE) {
            throw new IllegalArgumentException(
                    label
                            + " est trop claire : un texte blanc posé dessus ne se lirait pas."
                            + " Choisissez une teinte plus foncée.");
        }
        return c;
    }

    /** Rapport de contraste WCAG entre la couleur et le blanc (1 à 21). */
    public static double contrastWithWhite(String hex) {
        double l = luminance(hex);
        return 1.05 / (l + 0.05);
    }

    static double luminance(String hex) {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        return 0.2126 * channel((rgb >> 16) & 0xff)
                + 0.7152 * channel((rgb >> 8) & 0xff)
                + 0.0722 * channel(rgb & 0xff);
    }

    private static double channel(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
