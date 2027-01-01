package com.example.backend.valuation;

import com.example.backend.owner.PriceReferenceService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Règles de l'estimation d'un bien (SF-33, EX-AGT-081 à 084, R-AGT-18 et 19). Tout est calculé ici,
 * sans base ni modèle : mêmes entrées, mêmes chiffres (R-AGT-02).
 *
 * <p>Les règles sont fixes et portent un numéro, {@link #VERSION}, gardé avec chaque estimation
 * (EX-AGT-082 et 089). Changer un seuil ou un pourcentage, c'est passer à la version suivante.
 *
 * <p>Version 1. La fourchette est faite des quartiles du prix au m² des annonces comparables,
 * multipliés par la surface du bien. Trois corrections s'appliquent ensuite à toute la fourchette :
 *
 * <ul>
 *   <li>surface : un quart de l'écart, en pourcentage, entre la surface du bien et la médiane des
 *       comparables, dans l'autre sens (un bien plus grand vaut moins au m²), bornée à 5 % ;
 *   <li>étage : rez-de-chaussée −3 %, 1er à 3e sans effet, 4e et plus +1,5 % avec ascenseur et −3 %
 *       sans ;
 *   <li>état : neuf +5 %, bon état sans effet, à rafraîchir −3 %, à rénover −10 %.
 * </ul>
 */
public final class ValuationRules {

    public static final int VERSION = 1;
    public static final int MIN_COMPARABLES = 3;

    /** À partir de ce nombre de comparables dans le quartier, la fiabilité est Bonne. */
    public static final int GOOD_FROM = 8;

    /** Ancienneté la plus grande d'une annonce comparable, en mois. */
    public static final int MAX_AGE_MONTHS = 12;

    static final double SURFACE_ELASTICITY = 0.25;
    static final double SURFACE_CAP = 5.0;

    public static final Set<String> CONDITIONS =
            Set.of("neuf", "bon_etat", "a_rafraichir", "a_renover");

    private ValuationRules() {}

    public enum Scope {
        DISTRICT,
        CITY
    }

    public enum Reliability {
        GOOD,
        MEDIUM,
        LOW
    }

    public enum FloorBand {
        GROUND(-3.0),
        LOW(0.0),
        HIGH_LIFT(1.5),
        HIGH_NO_LIFT(-3.0);

        private final double percent;

        FloorBand(double percent) {
            this.percent = percent;
        }

        public double percent() {
            return percent;
        }
    }

    /**
     * Le bien tel que l'agent l'a confirmé. {@code floorBand} et {@code condition} peuvent manquer
     * : aucune correction alors.
     */
    public record Subject(boolean rent, double surface, FloorBand floorBand, String condition) {}

    /** Une annonce comparable, déjà filtrée (type, transaction, zone, ancienneté, une par bien). */
    public record Comparable(String district, double surface, double price) {
        double perM2() {
            return price / surface;
        }
    }

    /**
     * Une correction appliquée. {@code code} : {@code SURFACE}, {@code FLOOR} ou {@code CONDITION}
     * ; {@code value} : ce qui l'a décidée (bande d'étage, état) ; {@code reference} : la surface
     * médiane des comparables, pour {@code SURFACE} seulement.
     */
    public record Correction(String code, double percent, String value, Double reference) {}

    /**
     * @param comparables nombre d'annonces retenues dans la zone
     * @param low null, comme les trois autres chiffres et la fiabilité, sous trois comparables
     */
    public record Result(
            Scope scope,
            int comparables,
            Long low,
            Long median,
            Long high,
            Long pricePerM2,
            Reliability reliability,
            List<Correction> corrections) {

        public boolean hasFigure() {
            return median != null;
        }
    }

    /** Fiabilité (R-AGT-19) : elle ne dépend que de la zone et du nombre de comparables. */
    static Reliability reliability(Scope scope, int comparables) {
        if (comparables < MIN_COMPARABLES) {
            return null;
        }
        if (scope == Scope.CITY) {
            return Reliability.LOW;
        }
        return comparables >= GOOD_FROM ? Reliability.GOOD : Reliability.MEDIUM;
    }

    public static Result estimate(Subject subject, Scope scope, List<Comparable> comparables) {
        int n = comparables.size();
        if (n < MIN_COMPARABLES) {
            return new Result(scope, n, null, null, null, null, null, List.of());
        }
        List<Double> perM2 = comparables.stream().map(Comparable::perM2).sorted().toList();
        List<Double> surfaces = comparables.stream().map(Comparable::surface).sorted().toList();
        double medianSurface = PriceReferenceService.quantile(surfaces, 0.5);

        List<Correction> corrections = corrections(subject, medianSurface);
        double factor = 1 + corrections.stream().mapToDouble(Correction::percent).sum() / 100;

        double q1 = PriceReferenceService.quantile(perM2, 0.25) * factor;
        double q2 = PriceReferenceService.quantile(perM2, 0.5) * factor;
        double q3 = PriceReferenceService.quantile(perM2, 0.75) * factor;
        int step = subject.rent() ? 100 : 10_000;
        int stepM2 = subject.rent() ? 1 : 100;
        return new Result(
                scope,
                n,
                round(q1 * subject.surface(), step),
                round(q2 * subject.surface(), step),
                round(q3 * subject.surface(), step),
                round(q2, stepM2),
                reliability(scope, n),
                corrections);
    }

    /** Les trois corrections, toujours dans cet ordre, même quand elles valent zéro. */
    static List<Correction> corrections(Subject subject, double medianSurface) {
        List<Correction> out = new ArrayList<>();
        double gap = (subject.surface() - medianSurface) / medianSurface * 100;
        double surface = clamp(-SURFACE_ELASTICITY * gap, SURFACE_CAP);
        out.add(new Correction("SURFACE", oneDecimal(surface), null, oneDecimal(medianSurface)));
        FloorBand band = subject.floorBand();
        out.add(
                new Correction(
                        "FLOOR",
                        band == null ? 0 : band.percent(),
                        band == null ? null : band.name(),
                        null));
        out.add(
                new Correction(
                        "CONDITION",
                        conditionPercent(subject.condition()),
                        subject.condition(),
                        null));
        return out;
    }

    static double conditionPercent(String condition) {
        if (condition == null) {
            return 0;
        }
        return switch (condition.toLowerCase(Locale.ROOT)) {
            case "neuf" -> 5.0;
            case "a_rafraichir" -> -3.0;
            case "a_renover" -> -10.0;
            default -> 0;
        };
    }

    /**
     * Garde une annonce par bien et range les comparables du moins cher au plus cher au m² : deux
     * lectures des mêmes annonces donnent la même liste.
     */
    static List<Comparable> ordered(List<Comparable> comparables) {
        return comparables.stream()
                .sorted(
                        Comparator.comparingDouble(Comparable::perM2)
                                .thenComparingDouble(Comparable::surface))
                .toList();
    }

    private static double clamp(double value, double cap) {
        return Math.max(-cap, Math.min(cap, value));
    }

    static double oneDecimal(double value) {
        double r = Math.round(value * 10) / 10.0;
        return r == 0 ? 0 : r;
    }

    static long round(double value, int step) {
        return Math.round(value / step) * (long) step;
    }
}
