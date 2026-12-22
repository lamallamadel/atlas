package com.example.backend.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Set;

/**
 * Calculs au centime (EX-CPT-007) : HT, TVA et TTC ligne par ligne, la TVA arrondie au centime le
 * plus proche (demi vers le haut), puis les totaux comme sommes des lignes.
 */
public final class FeeAmounts {

    /** Taux de TVA marocains admis sur une ligne. */
    public static final Set<Integer> TVA_RATES = Set.of(0, 7, 10, 14, 20);

    /** Taux proposé par défaut pour les honoraires (D-CPT-11, à confirmer par un comptable). */
    public static final int DEFAULT_TVA_RATE = 20;

    private FeeAmounts() {}

    public static long tva(long htCents, int rate) {
        return BigDecimal.valueOf(htCents)
                .multiply(BigDecimal.valueOf(rate))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    /** Part {@code percent} (jusqu'à deux décimales) d'un montant, arrondie au centime. */
    public static long percentOf(long cents, BigDecimal percent) {
        return BigDecimal.valueOf(cents)
                .multiply(percent)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    /** « 1 234,50 MAD » : montant en centimes écrit pour un message. */
    public static String format(long cents) {
        java.text.DecimalFormatSymbols s =
                java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE);
        s.setGroupingSeparator(' ');
        return new java.text.DecimalFormat("#,##0.00", s).format(BigDecimal.valueOf(cents, 2))
                + " MAD";
    }

    /** Montant en dirhams (deux décimales au plus) en centimes. */
    public static long cents(BigDecimal mad) {
        return mad.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }
}
