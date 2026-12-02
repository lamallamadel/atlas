package com.example.backend.closing;

/**
 * Montant entier en toutes lettres, en français (orthographe traditionnelle : traits d'union sous
 * cent, « et » sans trait d'union ; « cents » et « quatre-vingts » s'accordent en fin de nombre ; «
 * mille » est invariable ; « million » et « milliard » prennent un s au pluriel).
 */
public final class MontantEnLettres {

    private static final String[] UNITS = {
        "zéro",
        "un",
        "deux",
        "trois",
        "quatre",
        "cinq",
        "six",
        "sept",
        "huit",
        "neuf",
        "dix",
        "onze",
        "douze",
        "treize",
        "quatorze",
        "quinze",
        "seize",
        "dix-sept",
        "dix-huit",
        "dix-neuf"
    };

    private static final String[] TENS = {
        "",
        "",
        "vingt",
        "trente",
        "quarante",
        "cinquante",
        "soixante",
        "soixante",
        "quatre-vingt",
        "quatre-vingt"
    };

    private MontantEnLettres() {}

    public static String of(long n) {
        if (n < 0) {
            return "moins " + of(-n);
        }
        if (n == 0) {
            return UNITS[0];
        }
        StringBuilder out = new StringBuilder();
        long billions = n / 1_000_000_000L;
        long millions = (n / 1_000_000L) % 1000;
        long thousands = (n / 1000L) % 1000;
        long rest = n % 1000;
        if (billions > 0) {
            append(out, below1000(billions, false) + (billions > 1 ? " milliards" : " milliard"));
        }
        if (millions > 0) {
            append(out, below1000(millions, false) + (millions > 1 ? " millions" : " million"));
        }
        if (thousands > 0) {
            append(out, thousands == 1 ? "mille" : below1000(thousands, true) + " mille");
        }
        if (rest > 0) {
            append(out, below1000(rest, false));
        }
        return out.toString();
    }

    private static void append(StringBuilder out, String part) {
        if (out.length() > 0) {
            out.append(' ');
        }
        out.append(part);
    }

    /**
     * @param beforeMille {@code true} si le nombre précède « mille » : « cent » et « vingt » ne
     *     prennent alors pas de s (« deux cent mille », « quatre-vingt mille »).
     */
    private static String below1000(long n, boolean beforeMille) {
        int hundreds = (int) (n / 100);
        int rest = (int) (n % 100);
        StringBuilder s = new StringBuilder();
        if (hundreds > 0) {
            if (hundreds > 1) {
                s.append(UNITS[hundreds]).append(' ');
            }
            s.append("cent");
            if (hundreds > 1 && rest == 0 && !beforeMille) {
                s.append('s');
            }
        }
        if (rest > 0) {
            if (s.length() > 0) {
                s.append(' ');
            }
            s.append(below100(rest, beforeMille));
        }
        return s.toString();
    }

    private static String below100(int n, boolean beforeMille) {
        if (n < 20) {
            return UNITS[n];
        }
        int tens = n / 10;
        int unit = n % 10;
        if (tens == 7 || tens == 9) {
            // 70-79 et 90-99 : soixante / quatre-vingt + dix à dix-neuf.
            int teen = 10 + unit;
            String base = TENS[tens];
            if (tens == 7 && unit == 1) {
                return base + " et onze";
            }
            return base + "-" + UNITS[teen];
        }
        String base = TENS[tens];
        if (unit == 0) {
            return tens == 8 && !beforeMille ? base + "s" : base;
        }
        if (unit == 1 && tens != 8) {
            return base + " et un";
        }
        return base + "-" + UNITS[unit];
    }
}
