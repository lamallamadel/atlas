package com.example.backend.billing;

import java.util.ArrayList;
import java.util.List;

/** Prix d'une période d'abonnement : lignes hors taxes, TVA, total. Montants en centimes. */
public final class Pricing {

    private Pricing() {}

    public record Line(String label, int quantity, long unitCents, long totalCents) {}

    public record Quote(
            Plan plan,
            BillingPeriod period,
            /** Utilisateurs payés. */
            int seats,
            List<Line> lines,
            long htCents,
            long tvaCents,
            long ttcCents,
            /** Équivalent mensuel hors taxes de toute l'agence. */
            long monthlyHtCents,
            /** Remise du prix fondateur appliquée à cette période. */
            boolean founder) {}

    public static Quote quote(Plan plan, BillingPeriod period, int seats) {
        return quote(plan, period, seats, false);
    }

    /**
     * Prix du niveau multiplié par le nombre d'utilisateurs (grille du 2026-12-29). {@code founder}
     * : la période commence avant la fin des 12 mois du prix fondateur ; une ligne négative retire
     * {@link Plan#FOUNDER_DISCOUNT_PERCENT} % du hors taxes, la TVA suit.
     */
    public static Quote quote(Plan plan, BillingPeriod period, int seats, boolean founder) {
        if (seats < 1 || seats > Plan.MAX_SEATS) {
            throw new IllegalArgumentException(
                    "SEATS_INVALID: entre 1 et " + Plan.MAX_SEATS + " utilisateurs.");
        }
        int months = period.months();
        List<Line> lines = new ArrayList<>();
        long unit = plan.seatPeriodCents(period);
        lines.add(
                new Line(
                        "Abonnement Atlas "
                                + plan.label()
                                + ", par utilisateur, "
                                + periodLabel(period),
                        seats,
                        unit,
                        unit * seats));
        if (founder) {
            long subtotal = lines.stream().mapToLong(Line::totalCents).sum();
            long discount = Math.round(subtotal * Plan.FOUNDER_DISCOUNT_PERCENT / 100.0);
            lines.add(
                    new Line(
                            "Prix fondateur −"
                                    + Plan.FOUNDER_DISCOUNT_PERCENT
                                    + " % ("
                                    + Plan.FOUNDER_MONTHS
                                    + " premiers mois)",
                            1,
                            -discount,
                            -discount));
        }
        long ht = lines.stream().mapToLong(Line::totalCents).sum();
        long tva = Math.round(ht * Plan.TVA_PERCENT / 100.0);
        return new Quote(
                plan,
                period,
                seats,
                List.copyOf(lines),
                ht,
                tva,
                ht + tva,
                Math.round((double) ht / months),
                founder);
    }

    /**
     * Même devis avec des lignes en plus (mois offerts du parrainage, montants négatifs) : hors
     * taxes, TVA et total recalculés. Le hors taxes ne descend jamais sous zéro.
     */
    public static Quote withLines(Quote quote, List<Line> extra) {
        if (extra == null || extra.isEmpty()) {
            return quote;
        }
        List<Line> lines = new ArrayList<>(quote.lines());
        lines.addAll(extra);
        long ht = Math.max(0, lines.stream().mapToLong(Line::totalCents).sum());
        long tva = Math.round(ht * Plan.TVA_PERCENT / 100.0);
        return new Quote(
                quote.plan(),
                quote.period(),
                quote.seats(),
                List.copyOf(lines),
                ht,
                tva,
                ht + tva,
                Math.round((double) ht / quote.period().months()),
                quote.founder());
    }

    static String periodLabel(BillingPeriod period) {
        return period == BillingPeriod.ANNUAL ? "12 mois" : "1 mois";
    }
}
