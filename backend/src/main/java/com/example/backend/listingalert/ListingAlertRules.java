package com.example.backend.listingalert;

import com.example.backend.entity.Annonce;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Contrôles de diffusion faits sans IA sur une annonce publiée (SF-33, EX-AGT-100) : champs que le
 * flux d'un portail écrit, photos, doublon dans l'agence, prix hors de la fourchette du quartier.
 * Des faits en entrée, des constats en sortie : rien n'est lu ni écrit ici.
 */
public final class ListingAlertRules {

    /**
     * Natures relevées à la publication et à la modification ; les autres viennent du contrôle de
     * nuit.
     */
    public static final Set<ListingAlertKind> ON_CHANGE =
            Set.of(
                    ListingAlertKind.MISSING_FIELD,
                    ListingAlertKind.PHOTOS,
                    ListingAlertKind.DUPLICATE,
                    ListingAlertKind.PRICE_OUTLIER);

    /**
     * Portails servis par un flux, avec les champs que ce flux écrit pour chaque annonce ({@code
     * SyndicationService}). Un champ vide part vide dans le flux ; Atlas ne sait pas ce que le
     * portail en fait ensuite.
     */
    public enum Portal {
        MUBAWAB(List.of("TITLE", "DESCRIPTION", "PRICE", "CITY", "CATEGORY", "TYPE", "SURFACE")),
        AVITO(List.of("TITLE", "DESCRIPTION", "PRICE", "CITY"));

        private final List<String> fields;

        Portal(List<String> fields) {
            this.fields = fields;
        }

        public List<String> fields() {
            return fields;
        }
    }

    /** Fourchette des prix affichés du quartier, ramenée à la surface de l'annonce. */
    public record PriceRange(BigDecimal low, BigDecimal high, String area, int comparables) {}

    /** Annonce plus ancienne de la même agence, à la même adresse et de même surface. */
    public record Twin(Long id, String title) {}

    public record Facts(
            Set<String> emptyFields,
            Set<Portal> portals,
            int photos,
            int minPhotos,
            Twin olderTwin,
            BigDecimal price,
            PriceRange range,
            int outlierPercent) {}

    /**
     * {@code signature} résume le constat ; {@code detail} porte les valeurs que l'écran affiche.
     */
    public record Finding(ListingAlertKind kind, String signature, Map<String, Object> detail) {}

    private ListingAlertRules() {}

    public static List<Finding> check(Facts f) {
        List<Finding> out = new ArrayList<>();
        missingFields(f, out);
        photos(f, out);
        duplicate(f, out);
        priceOutlier(f, out);
        return out;
    }

    /** Champs vides de l'annonce, parmi ceux qu'un flux écrit. */
    public static Set<String> emptyFields(Annonce a) {
        Set<String> empty = new LinkedHashSet<>();
        if (blank(a.getTitle())) {
            empty.add("TITLE");
        }
        if (blank(a.getDescription())) {
            empty.add("DESCRIPTION");
        }
        if (a.getPrice() == null || a.getPrice().signum() <= 0) {
            empty.add("PRICE");
        }
        if (blank(a.getCity())) {
            empty.add("CITY");
        }
        if (blank(a.getCategory())) {
            empty.add("CATEGORY");
        }
        if (a.getType() == null) {
            empty.add("TYPE");
        }
        if (a.getSurface() == null || a.getSurface() <= 0) {
            empty.add("SURFACE");
        }
        return empty;
    }

    private static void missingFields(Facts f, List<Finding> out) {
        List<Map<String, Object>> portals = new ArrayList<>();
        List<String> parts = new ArrayList<>();
        for (Portal p : Portal.values()) {
            if (!f.portals().contains(p)) {
                continue;
            }
            List<String> missing = p.fields().stream().filter(f.emptyFields()::contains).toList();
            if (missing.isEmpty()) {
                continue;
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("portal", p.name());
            entry.put("fields", missing);
            portals.add(entry);
            parts.add(p.name() + ":" + String.join(",", missing));
        }
        if (!portals.isEmpty()) {
            out.add(
                    new Finding(
                            ListingAlertKind.MISSING_FIELD,
                            String.join("|", parts),
                            Map.of("portals", portals)));
        }
    }

    private static void photos(Facts f, List<Finding> out) {
        if (f.minPhotos() > 0 && f.photos() < f.minPhotos()) {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("count", f.photos());
            detail.put("min", f.minPhotos());
            out.add(new Finding(ListingAlertKind.PHOTOS, f.photos() + "/" + f.minPhotos(), detail));
        }
    }

    private static void duplicate(Facts f, List<Finding> out) {
        if (f.olderTwin() == null) {
            return;
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("annonceId", f.olderTwin().id());
        detail.put("title", f.olderTwin().title());
        out.add(
                new Finding(
                        ListingAlertKind.DUPLICATE,
                        duplicateSignature(f.olderTwin().id()),
                        detail));
    }

    static String duplicateSignature(Long otherAnnonceId) {
        return "annonce:" + otherAnnonceId;
    }

    /**
     * Prix à plus de {@code outlierPercent} % au-dessus du haut de la fourchette, ou en dessous du
     * bas. La signature ne retient que le sens et le prix : une alerte ignorée ne revient pas parce
     * que la fourchette du quartier a bougé, seulement si le prix de l'annonce change.
     */
    private static void priceOutlier(Facts f, List<Finding> out) {
        PriceRange r = f.range();
        if (r == null || f.price() == null || f.price().signum() <= 0) {
            return;
        }
        BigDecimal hundred = BigDecimal.valueOf(100);
        BigDecimal above =
                r.high().multiply(BigDecimal.valueOf(100L + f.outlierPercent())).divide(hundred);
        BigDecimal below =
                r.low()
                        .multiply(BigDecimal.valueOf(Math.max(0, 100L - f.outlierPercent())))
                        .divide(hundred);
        String direction;
        if (f.price().compareTo(above) > 0) {
            direction = "ABOVE";
        } else if (f.price().compareTo(below) < 0) {
            direction = "BELOW";
        } else {
            return;
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("direction", direction);
        detail.put("price", f.price());
        detail.put("low", r.low());
        detail.put("high", r.high());
        detail.put("area", r.area());
        detail.put("comparables", r.comparables());
        detail.put("percent", f.outlierPercent());
        out.add(
                new Finding(
                        ListingAlertKind.PRICE_OUTLIER,
                        direction + ":" + f.price().stripTrailingZeros().toPlainString(),
                        detail));
    }

    /** Adresse ramenée à ce qui se compare : casse, espaces de bord et espaces répétés ôtés. */
    static String normalize(String s) {
        return s == null ? "" : s.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /**
     * Forme comparable d'un détail : relu de la base, un nombre n'a plus le type qu'il avait à
     * l'écriture (un prix revient en {@code Integer} ou en {@code Double}).
     */
    static String canonical(Object value) {
        if (value instanceof Map<?, ?> map) {
            return map.entrySet().stream()
                    .map(e -> e.getKey() + "=" + canonical(e.getValue()))
                    .sorted()
                    .collect(Collectors.joining(",", "{", "}"));
        }
        if (value instanceof Iterable<?> list) {
            List<String> parts = new ArrayList<>();
            list.forEach(v -> parts.add(canonical(v)));
            return "[" + String.join(",", parts) + "]";
        }
        if (value instanceof Number n) {
            return new BigDecimal(n.toString()).stripTrailingZeros().toPlainString();
        }
        return String.valueOf(value);
    }
}
