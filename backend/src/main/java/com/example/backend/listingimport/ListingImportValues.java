package com.example.backend.listingimport;

import com.example.backend.entity.enums.AnnonceType;
import java.math.BigDecimal;
import java.util.Map;
import java.util.regex.Pattern;

/** Lecture des valeurs d'une ligne : prix, surface, transaction, type de bien, devise. */
final class ListingImportValues {

    private static final Pattern GROUPED_DOTS = Pattern.compile("\\d{1,3}(\\.\\d{3})+");
    private static final Pattern GROUPED_COMMAS = Pattern.compile("\\d{1,3}(,\\d{3})+");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private static final Map<String, String> CATEGORIES =
            Map.ofEntries(
                    Map.entry("appartement", "APARTMENT"),
                    Map.entry("appart", "APARTMENT"),
                    Map.entry("apt", "APARTMENT"),
                    Map.entry("apartment", "APARTMENT"),
                    Map.entry("maison", "HOUSE"),
                    Map.entry("villa", "HOUSE"),
                    Map.entry("riad", "HOUSE"),
                    Map.entry("duplex", "HOUSE"),
                    Map.entry("house", "HOUSE"),
                    Map.entry("studio", "STUDIO"),
                    Map.entry("local", "COMMERCIAL"),
                    Map.entry("local commercial", "COMMERCIAL"),
                    Map.entry("commerce", "COMMERCIAL"),
                    Map.entry("commercial", "COMMERCIAL"),
                    Map.entry("bureau", "COMMERCIAL"),
                    Map.entry("bureaux", "COMMERCIAL"),
                    Map.entry("magasin", "COMMERCIAL"),
                    Map.entry("plateau", "COMMERCIAL"),
                    Map.entry("plateau bureau", "COMMERCIAL"));

    private ListingImportValues() {}

    /**
     * Nombre écrit à la marocaine ou à l'anglaise : « 1 250 000 DH », « 1.250.000 », « 1,250,000 »,
     * « 1250000,50 ». Renvoie {@code null} si la valeur n'est pas un nombre.
     */
    static BigDecimal number(String raw) {
        if (raw == null) {
            return null;
        }
        String s =
                raw.replaceAll("[\\s\\u00a0\\u202f]", "")
                        .replaceAll("(?i)(mad|dhs|dh|dirhams?|eur|€|m²|m2|m)$", "")
                        .replace("'", "");
        if (s.isEmpty()) {
            return null;
        }
        int lastDot = s.lastIndexOf('.');
        int lastComma = s.lastIndexOf(',');
        if (lastDot >= 0 && lastComma >= 0) {
            // Le dernier des deux sépare les décimales.
            s = lastComma > lastDot ? s.replace(".", "").replace(',', '.') : s.replace(",", "");
        } else if (lastComma >= 0) {
            s = GROUPED_COMMAS.matcher(s).matches() ? s.replace(",", "") : s.replace(',', '.');
        } else if (lastDot >= 0 && GROUPED_DOTS.matcher(s).matches()) {
            s = s.replace(".", "");
        }
        if (!s.matches("\\d+(\\.\\d+)?")) {
            return null;
        }
        return new BigDecimal(s);
    }

    /** « Vente », « À vendre », « Location », « À louer »… ; {@code null} si non reconnu. */
    static AnnonceType type(String raw) {
        String v = ListingImportField.normalize(raw);
        if (v.isEmpty()) {
            return null;
        }
        if (v.matches("(a )?vend(re|u)?|vente|sale|sell|achat")) {
            return AnnonceType.SALE;
        }
        if (v.matches("(a )?louer|location|loc|rent|rental|loyer|locatif")) {
            return AnnonceType.RENT;
        }
        if (v.matches("bail|lease|gerance")) {
            return AnnonceType.LEASE;
        }
        if (v.matches("echange|exchange")) {
            return AnnonceType.EXCHANGE;
        }
        return null;
    }

    /** Type de bien de l'application, ou {@code null} si la valeur ne correspond à aucun. */
    static String category(String raw) {
        String v = ListingImportField.normalize(raw);
        if (v.isEmpty()) {
            return null;
        }
        String exact = CATEGORIES.get(v);
        if (exact != null) {
            return exact;
        }
        String firstWord = v.split(" ")[0];
        return CATEGORIES.get(firstWord);
    }

    /** Code de devise : MAD par défaut, DH/DHS/dirham → MAD, € → EUR ; {@code null} si inconnue. */
    static String currency(String raw) {
        if (raw == null) {
            return "MAD";
        }
        String v = ListingImportField.normalize(raw.replace("€", "eur"));
        return switch (v) {
            case "", "mad", "dh", "dhs", "dirham", "dirhams" -> "MAD";
            case "eur", "euro", "euros" -> "EUR";
            case "usd", "dollar", "dollars" -> "USD";
            default -> null;
        };
    }

    static boolean email(String raw) {
        return raw != null && EMAIL.matcher(raw).matches();
    }

    /** Libellé français d'un type de bien, pour un titre construit. */
    static String categoryLabel(String category) {
        if (category == null) {
            return "Bien";
        }
        return switch (category) {
            case "APARTMENT" -> "Appartement";
            case "HOUSE" -> "Maison";
            case "STUDIO" -> "Studio";
            case "COMMERCIAL" -> "Local commercial";
            default -> "Bien";
        };
    }

    /** En-tête « Nom » ou « Name » seul : nom complet, ou nom de famille à côté d'un prénom. */
    static boolean isBareName(String header) {
        String h = ListingImportField.normalize(header);
        return "nom".equals(h) || "name".equals(h);
    }

    /**
     * Nom complet d'une personne ; {@code null} s'il n'y a rien. Un prénom donné à part n'est jamais
     * perdu : il est remis devant le nom, sauf s'il y figure déjà.
     */
    static String fullName(String name, String first, String last) {
        if (name == null) {
            String joined =
                    java.util.stream.Stream.of(first, last)
                            .filter(java.util.Objects::nonNull)
                            .collect(java.util.stream.Collectors.joining(" "));
            return joined.isBlank() ? null : joined;
        }
        if (first == null || last != null) {
            return name;
        }
        String words = " " + ListingImportField.normalize(name) + " ";
        return words.contains(" " + ListingImportField.normalize(first) + " ")
                ? name
                : first + " " + name;
    }
}
