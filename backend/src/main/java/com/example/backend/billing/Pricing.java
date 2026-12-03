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
            long monthlyHtCents) {}

    public static Quote quote(Plan plan, BillingPeriod period, int extraUsers) {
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
                Math.round((double) ht / months));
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
