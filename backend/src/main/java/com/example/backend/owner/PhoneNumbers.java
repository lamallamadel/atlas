package com.example.backend.owner;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Numéros de téléphone au format E.164 ; les numéros marocains locaux (06…, 07…, 05…) sont repris.
 */
public final class PhoneNumbers {

    private static final Pattern E164 = Pattern.compile("^\\+[1-9]\\d{7,14}$");
    private static final Pattern MA_LOCAL = Pattern.compile("^0[5-7]\\d{8}$");

    private PhoneNumbers() {}

    public static Optional<String> normalize(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String s = raw.replaceAll("[\\s.\\-()]", "");
        if (s.startsWith("00")) {
            s = "+" + s.substring(2);
        }
        if (MA_LOCAL.matcher(s).matches()) {
            s = "+212" + s.substring(1);
        }
        if (s.startsWith("+2120")) {
            s = "+212" + s.substring(5);
        }
        return E164.matcher(s).matches() ? Optional.of(s) : Optional.empty();
    }

    /**
     * Forme enregistrée d'un numéro (SF-31, R-QDD-01) : le format international quand Atlas sait le
     * lire, sinon le numéro tel qu'il a été saisi, sans espaces autour. Un numéro illisible n'est
     * jamais refusé pour ce seul motif ; {@link #isReadable} permet de le signaler.
     */
    public static String canonical(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        return normalize(trimmed).orElse(trimmed);
    }

    /** Vrai si le numéro se lit au format international (R-QDD-01). */
    public static boolean isReadable(String raw) {
        return normalize(raw).isPresent();
    }

    /**
     * Un début de numéro tapé comme on l'écrit (06…, 00212…, avec espaces ou points), sous la forme
     * enregistrée, pour une recherche « contient » (SF-31) ; tout autre texte reste tel quel.
     */
    public static String searchForm(String q) {
        if (q == null || !q.matches("[+0-9 .()\\-]+") || q.replaceAll("[^0-9]", "").length() < 4) {
            return q;
        }
        String s = q.replaceAll("[\\s.\\-()]", "");
        if (s.startsWith("00")) {
            s = "+" + s.substring(2);
        } else if (s.matches("0[5-7][0-9]*")) {
            s = "+212" + s.substring(1);
        }
        return s.startsWith("+2120") ? "+212" + s.substring(5) : s;
    }

    /** Écritures d'un même numéro, sans séparateur : tel que saisi, +212…, 00212…, 0…. */
    public static java.util.Set<String> spellings(String raw) {
        java.util.Set<String> all = new java.util.LinkedHashSet<>();
        all.add(raw.replaceAll("[\\s.\\-]", ""));
        normalize(raw)
                .ifPresent(
                        e164 -> {
                            all.add(e164);
                            all.add("00" + e164.substring(1));
                            if (e164.startsWith("+212")) {
                                all.add("0" + e164.substring(4));
                            }
                        });
        return all;
    }

    /** Pour les journaux : +2126•••••34. */
    public static String mask(String phone) {
        if (phone == null || phone.length() < 6) {
            return "***";
        }
        return phone.substring(0, 5)
                + "•".repeat(phone.length() - 7)
                + phone.substring(phone.length() - 2);
    }
}
