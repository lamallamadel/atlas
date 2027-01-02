package com.example.backend.valuation;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Argumentaire d'une estimation (SF-33, EX-AGT-087). Deux textes : celui qu'Atlas construit à
 * partir du calcul, sans modèle, et celui qu'un modèle rédige. Le second n'est gardé que s'il ne
 * contient rien d'autre que le calcul.
 *
 * <p>Le garde-fou, {@link #check}, écarte un texte rédigé par l'IA quand il porte un nombre absent
 * du calcul, le nom d'un autre annonceur ou d'un portail, une adresse, un lien ou un téléphone. Il
 * est plus strict que l'exigence, qui parle de montant : un identifiant d'annonce, une année ou un
 * délai sont des nombres, ils écartent donc le texte eux aussi.
 *
 * <p>Classe sans état et sans accès aux données : elle se teste seule.
 */
public final class ValuationPitch {

    /** Au-delà, le texte de l'IA est écarté : l'avis de valeur tient sur une page. */
    static final int MAX_CHARS = 1_200;

    /** Pourquoi le texte de l'IA n'a pas été gardé. */
    public enum Rejection {
        /** Un nombre absent du calcul : montant, pourcentage, surface, année, identifiant. */
        AMOUNT,
        /** Le nom d'un autre annonceur, ou d'un portail d'annonces. */
        ADVERTISER,
        /** Un lien, une adresse électronique ou un numéro de téléphone. */
        CONTACT,
        /** Un texte trop long. */
        LENGTH
    }

    /** Le calcul, tel que le texte peut le citer. Rien d'une annonce comparable n'y figure. */
    public record Facts(
            boolean rent,
            String category,
            String city,
            String district,
            ValuationRules.Scope scope,
            double surface,
            ValuationRules.FloorBand floorBand,
            String condition,
            long low,
            long median,
            long high,
            long pricePerM2,
            int comparables,
            ValuationRules.Reliability reliability,
            List<ValuationRules.Correction> corrections) {}

    private static final String NBSP = "\u00a0";

    /** Portails d'annonces : un avis de valeur de l'agence n'en cite aucun (EX-AGT-088). */
    private static final List<String> PORTALS =
            List.of("mubawab", "avito", "sarouty", "yakeey", "agenz", "marocannonces");

    /** Forme juridique : « Agence Détroit S.A.R.L. » se reconnaît écrite « Agence Détroit ». */
    private static final Pattern LEGAL_FORM =
            Pattern.compile("\\b(s a r l( a u)?|sarl( au)?|s a s?|sas?|ste|societe)\\b");

    private static final Pattern NUMBER = Pattern.compile("\\d[\\d\\s\u00a0\u202f.,]*\\d|\\d");
    private static final Pattern UNIT_AFTER =
            Pattern.compile(
                    "[\\s\u00a0\u202f]*(millions?|milliards?|mdh\\b|k\\b|mille\\b)",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern THOUSANDS = Pattern.compile("\\d{1,3}([.,]\\d{3})+");

    /**
     * Un montant écrit en toutes lettres échappe à la lecture des chiffres : il écarte le texte.
     */
    private static final Pattern AMOUNT_WORD =
            Pattern.compile(
                    "(?<![\\d\\s\u00a0\u202f])[\\s\u00a0\u202f]*\\b(millions?|milliards?|mdh)\\b"
                            + "|\\b(un|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|cent|cents)"
                            + "[\\s\u00a0\u202f-]+(millions?|milliards?|mille)\\b",
                    Pattern.CASE_INSENSITIVE);

    private static final Pattern CONTACT =
            Pattern.compile(
                    "https?://|www\\.|\\b[\\w.+-]+@[\\w-]+\\.[\\w.-]+"
                            + "|\\b[\\w-]+\\.(ma|com|net|org|fr|io)\\b"
                            + "|(\\+|00)\\s?212|\\b0[5-8](?:[\\s.-]?\\d{2}){4}\\b",
                    Pattern.CASE_INSENSITIVE);

    private ValuationPitch() {}

    // ── Texte sans IA ─────────────────────────────────────────────────────────

    /**
     * Texte construit à partir du calcul, sans appel à un modèle. Chaque nombre qu'il porte est un
     * nombre du calcul : il passe donc lui-même le garde-fou.
     */
    public static String plain(Facts f) {
        StringBuilder out = new StringBuilder();
        String perMonth = f.rent() ? " par mois" : "";
        out.append(f.rent() ? "Le loyer du bien est estimé entre " : "Le bien est estimé entre ")
                .append(amount(f.low()))
                .append(" et ")
                .append(amount(f.high()))
                .append(NBSP)
                .append("MAD")
                .append(perMonth)
                .append(", avec une médiane de ")
                .append(amount(f.median()))
                .append(NBSP)
                .append("MAD, soit ")
                .append(amount(f.pricePerM2()))
                .append(NBSP)
                .append("MAD par m²")
                .append(perMonth)
                .append(". Le calcul s’appuie sur ")
                .append(f.comparables())
                .append(" annonces comparables dans ")
                .append(zone(f))
                .append(".");
        List<String> applied = new ArrayList<>();
        for (ValuationRules.Correction c : f.corrections()) {
            if (c.percent() != 0) {
                applied.add(correctionName(c.code()) + " " + percent(c.percent()));
            }
        }
        if (applied.isEmpty()) {
            out.append(" Aucune correction de surface, d’étage ou d’état ne s’applique.");
        } else {
            out.append(
                            applied.size() == 1
                                    ? " Correction appliquée : "
                                    : " Corrections appliquées : ")
                    .append(String.join(", ", applied))
                    .append(".");
        }
        return out.toString();
    }

    static String zone(Facts f) {
        return f.scope() == ValuationRules.Scope.CITY || f.district() == null
                ? "la ville de " + f.city()
                : "le quartier " + f.district();
    }

    private static String correctionName(String code) {
        return switch (code) {
            case "SURFACE" -> "surface";
            case "FLOOR" -> "étage";
            default -> "état";
        };
    }

    /** « 1 440 000 », avec des espaces insécables. */
    static String amount(long value) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRANCE);
        symbols.setGroupingSeparator('\u00a0');
        return new DecimalFormat("#,##0", symbols).format(value);
    }

    /** « −0,5 % », « +1,5 % ». */
    static String percent(double value) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRANCE);
        String abs = new DecimalFormat("0.#", symbols).format(Math.abs(value));
        return (value > 0 ? "+" : "−") + abs + NBSP + "%";
    }

    // ── Ce que le modèle reçoit ───────────────────────────────────────────────

    /**
     * Le calcul envoyé au modèle, et rien d'autre (R-IA-08) : ni annonce comparable, ni nom, ni
     * identifiant. Les clés sont celles que le journal des appels garde.
     */
    public static Map<String, Object> modelBody(Facts f) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (f.category() != null) {
            body.put("type_bien", f.category());
        }
        body.put("transaction", f.rent() ? "location" : "vente");
        body.put("ville", f.city());
        if (f.district() != null) {
            body.put("quartier", f.district());
        }
        body.put("zone", f.scope() == ValuationRules.Scope.CITY ? "ville" : "quartier");
        body.put("surface", f.surface());
        if (f.floorBand() != null) {
            body.put("etage", floorLabel(f.floorBand()));
        }
        if (f.condition() != null) {
            body.put("etat", conditionLabel(f.condition()));
        }
        body.put("fourchette_basse", f.low());
        body.put("mediane", f.median());
        body.put("fourchette_haute", f.high());
        body.put("prix_m2", f.pricePerM2());
        body.put("devise", "MAD");
        body.put("comparables", f.comparables());
        body.put(
                "fiabilite",
                switch (f.reliability()) {
                    case GOOD -> "bonne";
                    case MEDIUM -> "moyenne";
                    case LOW -> "faible";
                });
        List<Map<String, Object>> corrections = new ArrayList<>();
        for (ValuationRules.Correction c : f.corrections()) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("nom", correctionName(c.code()));
            one.put("pourcentage", c.percent());
            if (c.reference() != null) {
                one.put(
                        "detail",
                        "surface médiane des comparables : " + number(c.reference()) + " m²");
            }
            corrections.add(one);
        }
        body.put("corrections", corrections);
        return body;
    }

    static String floorLabel(ValuationRules.FloorBand band) {
        return switch (band) {
            case GROUND -> "rez-de-chaussée";
            case LOW -> "du 1er au 3e étage";
            case HIGH_LIFT -> "4e étage ou plus, avec ascenseur";
            case HIGH_NO_LIFT -> "4e étage ou plus, sans ascenseur";
        };
    }

    static String conditionLabel(String condition) {
        return switch (condition) {
            case "neuf" -> "neuf ou refait";
            case "bon_etat" -> "bon état";
            case "a_rafraichir" -> "à rafraîchir";
            case "a_renover" -> "à rénover";
            default -> condition;
        };
    }

    private static String number(double value) {
        return new DecimalFormat("0.#", new DecimalFormatSymbols(Locale.FRANCE)).format(value);
    }

    // ── Garde-fou ─────────────────────────────────────────────────────────────

    /**
     * Relit un texte rédigé par l'IA.
     *
     * @param otherAdvertisers noms des autres annonceurs dont une annonce a été lue pour ce calcul
     * @return la raison de l'écarter ; vide quand le texte peut être gardé
     */
    public static Optional<Rejection> check(
            String text, Facts f, Collection<String> otherAdvertisers) {
        if (text == null || text.isBlank() || text.length() > MAX_CHARS) {
            return Optional.of(Rejection.LENGTH);
        }
        if (CONTACT.matcher(text).find()) {
            return Optional.of(Rejection.CONTACT);
        }
        if (namesAnAdvertiser(text, f, otherAdvertisers)) {
            return Optional.of(Rejection.ADVERTISER);
        }
        String digits = asciiDigits(text);
        if (AMOUNT_WORD.matcher(digits).find() || !unknownNumbers(digits, f).isEmpty()) {
            return Optional.of(Rejection.AMOUNT);
        }
        return Optional.empty();
    }

    /**
     * Le texte porte un nombre absent de {@code known}, ou un montant en toutes lettres (« un
     * million »). Égalité stricte : un prix proche du vrai reste un prix faux. « m2 » est une
     * unité. Les petits nombres en toutes lettres (« deux chambres ») ne sont pas lus.
     */
    public static boolean inventsNumber(String text, Collection<Double> known) {
        String digits = asciiDigits(text).replaceAll("(?i)(?<![a-z])m2\\b", "m²");
        return AMOUNT_WORD.matcher(digits).find()
                || numbersIn(digits).stream()
                        .anyMatch(n -> known.stream().noneMatch(k -> Math.abs(n - k) < 1e-6));
    }

    private static boolean namesAnAdvertiser(String text, Facts f, Collection<String> others) {
        String haystack = " " + plainWords(text) + " ";
        for (String portal : PORTALS) {
            if (haystack.contains(" " + portal + " ")) {
                return true;
            }
        }
        // Une agence qui porte le nom de la ville ou du quartier ne fait pas écarter le texte.
        List<String> places = new ArrayList<>();
        places.add(plainWords(f.city()));
        places.add(plainWords(f.district()));
        for (String name : others == null ? List.<String>of() : others) {
            String needle = LEGAL_FORM.matcher(plainWords(name)).replaceAll(" ").trim();
            needle = needle.replaceAll(" +", " ");
            if (needle.length() < 3 || places.contains(needle)) {
                continue;
            }
            if (haystack.contains(" " + needle + " ")) {
                return true;
            }
        }
        return false;
    }

    /** Minuscules, sans accent, sans ponctuation : « Agence Détroit, S.A.R.L. » se compare. */
    static String plainWords(String value) {
        if (value == null) {
            return "";
        }
        String noAccent =
                Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return noAccent.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Nombres du texte qui ne sont pas dans le calcul. */
    static List<Double> unknownNumbers(String text, Facts f) {
        List<Double> allowed = allowedNumbers(f);
        List<Double> unknown = new ArrayList<>();
        for (double n : numbersIn(text)) {
            boolean known = false;
            for (double a : allowed) {
                // Un montant peut être écrit en millions (« 1,44 million ») : même valeur.
                if (Math.abs(n - a) < 1e-6 || (a >= 1000 && Math.abs(n - a) <= a * 0.005)) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                unknown.add(n);
            }
        }
        return unknown;
    }

    static List<Double> allowedNumbers(Facts f) {
        List<Double> out = new ArrayList<>();
        out.add((double) f.low());
        out.add((double) f.median());
        out.add((double) f.high());
        out.add((double) f.pricePerM2());
        out.add(f.surface());
        out.add((double) f.comparables());
        for (ValuationRules.Correction c : f.corrections()) {
            out.add(Math.abs(c.percent()));
            if (c.reference() != null) {
                out.add(c.reference());
            }
        }
        // Les étages tels que le modèle les a reçus : « du 1er au 3e », « 4e étage ou plus ».
        if (f.floorBand() == ValuationRules.FloorBand.LOW) {
            out.add(1d);
            out.add(3d);
        } else if (f.floorBand() == ValuationRules.FloorBand.HIGH_LIFT
                || f.floorBand() == ValuationRules.FloorBand.HIGH_NO_LIFT) {
            out.add(4d);
        }
        return out;
    }

    static List<Double> numbersIn(String text) {
        List<Double> out = new ArrayList<>();
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            String raw = m.group().replaceAll("[.,]+$", "");
            Double value = parse(raw);
            if (value == null) {
                continue;
            }
            Matcher unit = UNIT_AFTER.matcher(text);
            unit.region(m.end(), text.length());
            if (unit.lookingAt()) {
                String u = unit.group(1).toLowerCase(Locale.ROOT);
                if (u.startsWith("milliard")) {
                    value *= 1_000_000_000d;
                } else if (u.startsWith("million") || u.equals("mdh")) {
                    value *= 1_000_000d;
                } else {
                    value *= 1_000d;
                }
            }
            out.add(value);
        }
        return out;
    }

    private static Double parse(String raw) {
        String s = raw.replaceAll("[\\s\u00a0\u202f]", "");
        if (THOUSANDS.matcher(s).matches()) {
            s = s.replaceAll("[.,]", "");
        } else {
            s = s.replace(',', '.');
            if (s.chars().filter(c -> c == '.').count() > 1) {
                s = s.replace(".", "");
            }
        }
        try {
            return Double.valueOf(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Chiffres arabes orientaux et persans ramenés à 0-9. */
    private static String asciiDigits(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') {
                out.append((char) ('0' + (c - '\u0660')));
            } else if (c >= '\u06f0' && c <= '\u06f9') {
                out.append((char) ('0' + (c - '\u06f0')));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
