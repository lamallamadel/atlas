package com.example.backend.ai;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

/** Coordonnées et numéros d'identité reconnus dans un texte libre (SF-27, A7 ; EX-MCP-007). */
public final class PersonalData {

    /** Commence en début de mot et ne revient pas en arrière : temps linéaire sur tout texte. */
    private static final Pattern EMAIL =
            Pattern.compile(
                    "(?<![\\p{Alnum}._%+-])[\\p{Alnum}._%+-]++@[\\p{Alnum}.-]{1,253}\\.\\p{Alpha}{2,}");

    /**
     * Numéro international (« + », « 00 » ou 212 sans rien, comme dans un lien WhatsApp), ou
     * national marocain ou français à dix chiffres.
     */
    private static final Pattern PHONE =
            Pattern.compile(
                    "(?<!\\d)(?:(?:\\+|00)\\d(?:[\\s.()-]{0,3}\\d){7,13}"
                            + "|212[\\s.()-]{0,3}(?:0[\\s.()-]{0,3})?[5-7](?:[\\s.-]{0,3}\\d){8}"
                            + "|0[1-9](?:[\\s.-]{0,3}\\d){8})(?!\\d)");

    /** « titre foncier n° 12345/67 », « TF 12345/C ». */
    private static final Pattern LAND_TITLE =
            Pattern.compile(
                    "(?iu)(?<!\\p{L})(?:titre\\s{1,5}foncier|t\\.?f\\.?)\\s{0,5}(?:n\\s{0,5}[°o]\\s{0,5})?:?\\s{0,5}"
                            + "\\d{2,}(?:\\s{0,5}/\\s{0,5}\\p{Alnum}{1,3})?(?!\\p{Alnum})");

    /** Carte nationale marocaine : une ou deux lettres et cinq ou six chiffres. */
    private static final Pattern ID_CARD =
            Pattern.compile("(?i)(?<![\\p{Alnum}/])[a-z]{1,2}\\s?\\d{5,6}(?![\\p{Alnum}/])");

    private static final Map<String, Pattern> KINDS = kinds();

    private PersonalData() {}

    private static Map<String, Pattern> kinds() {
        Map<String, Pattern> m = new LinkedHashMap<>();
        m.put("e-mail", EMAIL);
        m.put("téléphone", PHONE);
        m.put("titre foncier", LAND_TITLE);
        m.put("CIN", ID_CARD);
        return m;
    }

    /** Remplace chaque donnée ; {@code by} reçoit son genre et le texte trouvé. */
    static String replace(String text, BiFunction<String, String, String> by) {
        String out = text;
        for (Map.Entry<String, Pattern> k : KINDS.entrySet()) {
            out =
                    k.getValue()
                            .matcher(out)
                            .replaceAll(
                                    m ->
                                            java.util.regex.Matcher.quoteReplacement(
                                                    by.apply(k.getKey(), m.group())));
        }
        return out;
    }

    /** Masque sans retour : « [téléphone masqué] ». */
    public static String masked(String text) {
        return text == null ? null : replace(text, (kind, value) -> "[" + kind + " masqué]");
    }
}
