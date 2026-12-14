package com.example.backend.branding;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Locale;

/**
 * Ce que les clients voient d'une agence : nom, logo et coordonnées saisis dans Paramètres →
 * Informations, avec ses couleurs de marque (SF-13) ; null : celles d'Atlas.
 *
 * @param key clé publique stable, fin de l'adresse de la page agence
 */
public record AgencyBrand(
        String orgId,
        String key,
        String name,
        boolean verified,
        String addressLine,
        String city,
        String phone,
        String email,
        String website,
        boolean hasLogo,
        LocalDateTime updatedAt,
        String brandColor,
        String accentColor) {

    /** Agence sans couleurs propres. */
    public AgencyBrand(
            String orgId,
            String key,
            String name,
            boolean verified,
            String addressLine,
            String city,
            String phone,
            String email,
            String website,
            boolean hasLogo,
            LocalDateTime updatedAt) {
        this(
                orgId,
                key,
                name,
                verified,
                addressLine,
                city,
                phone,
                email,
                website,
                hasLogo,
                updatedAt,
                null,
                null);
    }

    /** Adresse de la page publique sur le portail : {@code /agences/agence-iberia-k3m9p2qa}. */
    public String path() {
        if (key == null) {
            return null;
        }
        String slug = slug(name);
        return "/agences/" + (slug.isEmpty() ? "" : slug + "-") + key;
    }

    /**
     * Logo servi sans authentification, versionné pour invalider les caches à chaque changement.
     */
    public String logoPath() {
        if (!hasLogo || key == null) {
            return null;
        }
        long version = updatedAt == null ? 0 : updatedAt.toEpochSecond(ZoneOffset.UTC);
        return "/api/v1/portal/agences/" + key + "/logo?v=" + version;
    }

    /** Ville puis adresse, sur une ligne ; null si aucune. */
    public String location() {
        boolean hasAddress = addressLine != null && !addressLine.isBlank();
        boolean hasCity = city != null && !city.isBlank();
        if (hasAddress && hasCity) {
            return addressLine + ", " + city;
        }
        return hasAddress ? addressLine : hasCity ? city : null;
    }

    /**
     * Minuscules ASCII et tirets, accents retirés : « Agence Iberia & Fils » → agence-iberia-fils.
     */
    public static String slug(String value) {
        if (value == null) {
            return "";
        }
        String ascii =
                Normalizer.normalize(value, Normalizer.Form.NFD)
                        .replaceAll("\\p{M}+", "")
                        .toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-z0-9]+", "-")
                        .replaceAll("(^-+|-+$)", "");
        return ascii.length() > 60 ? ascii.substring(0, 60).replaceAll("-+$", "") : ascii;
    }

    /** Clé à la fin d'une adresse {@code nom-clé} (ou la clé seule). */
    public static String keyOf(String slugAndKey) {
        if (slugAndKey == null) {
            return "";
        }
        int dash = slugAndKey.lastIndexOf('-');
        return (dash < 0 ? slugAndKey : slugAndKey.substring(dash + 1)).toLowerCase(Locale.ROOT);
    }
}
