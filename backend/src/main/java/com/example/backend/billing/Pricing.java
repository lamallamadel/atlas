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
            int extraUsers,
            List<Line> lines,
            long htCents,
            long tvaCents,
            long ttcCents,
            /** Équivalent mensuel hors taxes (le prix affiché sur les cartes de palier). */
            long monthlyHtCents,
            /** Remise du prix fondateur appliquée à cette période. */
            boolean founder) {}

    public static Quote quote(Plan plan, BillingPeriod period, int extraUsers) {
        return quote(plan, period, extraUsers, false);
    }

    /**
     * {@code founder} : la période commence avant la fin des 12 mois du prix fondateur ; une ligne
     * négative retire {@link Plan#FOUNDER_DISCOUNT_PERCENT} % du hors taxes, la TVA suit.
     */
    public static Quote quote(Plan plan, BillingPeriod period, int extraUsers, boolean founder) {
        if (extraUsers < 0 || extraUsers > Plan.MAX_EXTRA_USERS) {
            throw new IllegalArgumentException(
                    "EXTRA_USERS_INVALID: entre 0 et "
                            + Plan.MAX_EXTRA_USERS
                            + " utilisateurs en plus.");
        }
        int months = period.months();
        List<Line> lines = new ArrayList<>();
        long planCents = discounted(plan.monthlyCents() * months, period);
        lines.add(
                new Line(
                        "Abonnement Atlas "
                                + plan.label()
                                + " ("
                                + plan.includedUsers()
                                + " utilisateurs), "
                                + periodLabel(period),
                        1,
                        planCents,
                        planCents));
        long extraUnit = discounted(Plan.EXTRA_USER_CENTS * months, period);
        if (extraUsers > 0) {
            lines.add(
                    new Line(
                            "Utilisateur supplémentaire, " + periodLabel(period),
                            extraUsers,
                            extraUnit,
                            extraUnit * extraUsers));
        }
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
                extraUsers,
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
                quote.extraUsers(),
                List.copyOf(lines),
                ht,
                tva,
                ht + tva,
                Math.round((double) ht / quote.period().months()),
                quote.founder());
    }

    static long discounted(long cents, BillingPeriod period) {
        return period == BillingPeriod.ANNUAL
                ? Math.round(cents * (100 - Plan.ANNUAL_DISCOUNT_PERCENT) / 100.0)
                : cents;
    }

    static String periodLabel(BillingPeriod period) {
        return period == BillingPeriod.ANNUAL ? "12 mois" : "1 mois";
    }
}
