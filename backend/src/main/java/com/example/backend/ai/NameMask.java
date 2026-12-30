package com.example.backend.ai;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Remplace, le temps d'un échange avec un modèle, les noms et les coordonnées par des repères («
 * [client 1] »), puis les remet dans la réponse (SF-27, A7). Un repère inconnu n'est jamais inventé
 * : il devient « ce client ».
 *
 * <p>Limite : un nom qu'Atlas ne connaît pas, tapé à la main, n'est pas reconnu.
 */
public final class NameMask {

    public static final String CLIENT = "client";
    public static final String MEMBER = "membre";

    private static final Pattern TOKEN =
            Pattern.compile(
                    "\\[(client|membre|acheteur|vendeur|bien|téléphone|e-mail|titre foncier|CIN)"
                            + " (\\d{1,4}|[A-Z]{1,2})](\\((?=/))?",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Même repère de personne écrit deux fois de suite. */
    private static final Pattern REPEATED =
            Pattern.compile("(\\[(?:client|membre) (?:\\d{1,4}|[A-Z]{1,2})])(?:[ \\t]+\\1)+");

    private static final String NOT_IN_NAME = "[^\\p{L}\\p{M}'-]+";
    private static final int MAX_NAME_WORDS = 8;

    /**
     * Une partie de nom qui est aussi un mot courant ne désigne personne : sinon un seul client
     * nommé « Tâche Essai » rendrait illisibles toutes les questions de l'agence. Le nom complet,
     * lui, reste toujours masqué.
     */
    private static final java.util.Set<String> COMMON =
            java.util.Set.of(
                    "abu", "accord", "achat", "acheter", "acheteur", "adresse", "agadir",
                    "agence", "agent", "agents", "and", "annonce", "annonces", "appartement",
                    "appel", "appeler", "atlas", "aujourd'hui", "avec", "bas", "ben", "bien",
                    "biens", "bint", "blanc", "bon", "bonjour", "bonne", "budget", "bureau",
                    "call", "casablanca", "chambre", "chambres", "cherche", "chez", "client",
                    "cliente", "clients", "contact", "contacts", "cree", "creer", "cuisine",
                    "dans", "date", "demain", "demande", "des", "dimanche", "donne",
                    "dossier", "dossiers", "ecris", "elle", "elles", "email", "envoie",
                    "essai", "est", "etage", "faire", "fait", "fes", "for", "gagne", "grand",
                    "haut", "heure", "hier", "house", "ils", "immeuble", "immobilier",
                    "information", "jeudi", "jour", "jours", "kenitra", "les", "leur",
                    "lien", "liste", "local", "locataire", "location", "louer", "loyer",
                    "lui", "lundi", "ma", "madame", "mail", "maison", "mandat", "marche",
                    "mardi", "maroc", "marrakech", "matin", "meknes", "merci", "mercredi",
                    "mes", "message", "messages", "metres", "midi", "mme", "moins", "mois",
                    "mon", "monsieur", "montre", "name", "noir", "nom", "non", "note",
                    "notes", "notre", "nouveau", "nouveaux", "nouvelle", "numero", "objet",
                    "offre", "oui", "oujda", "par", "perdu", "petit", "photo", "photos",
                    "planifie", "plus", "pour", "prenom", "prepare", "price", "prix",
                    "programme", "projet", "propose", "proprietaire", "qualifie", "quartier",
                    "que", "quel", "quelle", "qui", "quoi", "rabat", "rappel", "rappeler",
                    "relance", "relancer", "rendez", "reponse", "reserve", "resume", "riad",
                    "rue", "sa", "salon", "samedi", "sans", "semaine", "ses", "soir", "son",
                    "sont", "statut", "studio", "sur", "surface", "tache", "taches",
                    "tanger", "task", "telephone", "terrain", "terrasse", "test", "tetouan",
                    "the", "titre", "today", "tomorrow", "total", "tous", "tout", "toute",
                    "toutes", "trouve", "une", "vendeur", "vendre", "vendredi", "vente",
                    "vers", "villa", "ville", "visit", "visite", "visites", "votre", "vous",
                    "whatsapp", "with");

    private final boolean letters;
    private final Map<String, String> tokenByValue = new HashMap<>();
    private final Map<String, String> valueByToken = new HashMap<>();
    private final Map<String, Integer> counts = new HashMap<>();
    /** Nom replié → repère, du plus long au plus court au moment de remplacer. */
    private final Map<String, String> names = new LinkedHashMap<>();
    /** Partie de nom repliée → nom complet, ou null si plusieurs personnes la portent. */
    private final Map<String, String> parts = new HashMap<>();

    private NameMask(boolean letters) {
        this.letters = letters;
    }

    public static NameMask numbered() {
        return new NameMask(false);
    }

    /** Repères sans chiffre, pour les textes où l'on contrôle ou lit les nombres. */
    public static NameMask lettered() {
        return new NameMask(true);
    }

    /** Repère de la personne ; le même nom donne toujours le même repère. */
    public String register(String name, String kind) {
        String clean = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        String folded = fold(clean);
        if (clean.length() < 2 || clean.chars().noneMatch(Character::isLetter)) {
            return clean;
        }
        String known = names.get(folded);
        if (known != null) {
            return known;
        }
        String token = token(kind, clean);
        names.put(folded, token);
        String[] words = folded.split(NOT_IN_NAME);
        if (words.length > 1) {
            for (String w : words) {
                if (w.length() >= 3 && !COMMON.contains(w)) {
                    if (parts.containsKey(w)) {
                        parts.put(w, null);
                    } else {
                        parts.put(w, folded);
                    }
                }
            }
        }
        return token;
    }

    public void registerAll(Collection<String> all, String kind) {
        all.forEach(n -> register(n, kind));
    }

    private String token(String kind, String value) {
        String known = tokenByValue.get(kind + "|" + value);
        if (known != null) {
            return known;
        }
        int n = counts.merge(kind, 1, Integer::sum);
        String token = "[" + kind + " " + (letters ? letter(n) : n) + "]";
        tokenByValue.put(kind + "|" + value, token);
        valueByToken.put(token.toLowerCase(), value);
        return token;
    }

    private static String letter(int n) {
        String s = "";
        for (int i = n; i > 0; i = (i - 1) / 26) {
            s = (char) ('A' + (i - 1) % 26) + s;
        }
        return s;
    }

    public String mask(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        String out = PersonalData.replace(text, this::token);
        List<String> known = new ArrayList<>(names.keySet());
        known.sort(Comparator.comparingInt(String::length).reversed());
        for (String n : known) {
            out = swap(out, n, names.get(n), null);
        }
        for (String n : known) {
            for (String piece : pieces(n)) {
                out = swap(out, piece, names.get(n), null);
            }
        }
        for (Map.Entry<String, String> p : new ArrayList<>(parts.entrySet())) {
            // « Karim » porté par deux clients reste ambigu : son propre repère.
            String token = p.getValue() == null ? null : names.get(p.getValue());
            out = swap(out, p.getKey(), token, CLIENT);
        }
        // « Bennani Fatima » : une seule personne, un seul repère.
        return REPEATED.matcher(out).replaceAll("$1");
    }

    /**
     * Morceaux de plusieurs mots d'un nom, du plus long au plus court : « Fatima Zahra » pour «
     * Fatima Zahra Bennani ». Remplacés mot à mot, ils rendraient le nom complet deux fois et la
     * recherche ne trouverait plus personne. Un morceau compte s'il porte un mot propre à ce nom.
     */
    private List<String> pieces(String folded) {
        String[] words = folded.split(" ");
        int count = Math.min(words.length, MAX_NAME_WORDS);
        List<String> out = new ArrayList<>();
        for (int size = count - 1; size >= 2; size--) {
            for (int from = 0; from + size <= count; from++) {
                String piece = String.join(" ", List.of(words).subList(from, from + size));
                for (String w : piece.split(NOT_IN_NAME)) {
                    if (folded.equals(parts.get(w))) {
                        out.add(piece);
                        break;
                    }
                }
            }
        }
        return out;
    }

    /** Remplace les mots entiers, sans regarder accents ni majuscules, hors des repères posés. */
    private String swap(String text, String folded, String token, String ownKind) {
        String low = fold(text);
        int at = low.indexOf(folded);
        if (at < 0) {
            return text;
        }
        StringBuilder b = new StringBuilder();
        int from = 0;
        while (at >= 0) {
            int end = at + folded.length();
            if (starts(low, at)
                    && ends(low, end)
                    && !insideToken(text, at)
                    && !isKey(text, at, end)) {
                String found = text.substring(at, end);
                b.append(text, from, at).append(token != null ? token : token(ownKind, found));
                from = end;
            }
            at = low.indexOf(folded, end);
        }
        return b.append(text.substring(from)).toString();
    }

    private static boolean starts(String s, int at) {
        if (at == 0 || !Character.isLetterOrDigit(s.charAt(at - 1))) {
            return true;
        }
        // Préposition arabe collée au nom : « لكريم ».
        return "لوبف".indexOf(s.charAt(at - 1)) >= 0
                && (at == 1 || !Character.isLetterOrDigit(s.charAt(at - 2)));
    }

    private static boolean ends(String s, int end) {
        return end >= s.length() || !Character.isLetterOrDigit(s.charAt(end));
    }

    /** Nom d'un champ d'un résultat d'outil (« "agent": »), jamais une personne. */
    private static boolean isKey(String s, int at, int end) {
        return at > 0 && s.charAt(at - 1) == '"' && s.startsWith("\":", end);
    }

    private static boolean insideToken(String s, int at) {
        int open = s.lastIndexOf('[', at);
        if (open < 0) {
            return false;
        }
        Matcher m = TOKEN.matcher(s).region(open, s.length());
        return m.lookingAt() && m.end() > at;
    }

    /** Remet les noms ; rien d'autre n'est changé. */
    public String unmask(String text) {
        if (text == null || text.indexOf('[') < 0) {
            return text;
        }
        return TOKEN.matcher(text)
                .replaceAll(
                        m -> {
                            String token = "[" + m.group(1) + " " + m.group(2) + "]";
                            String value = valueByToken.get(token.toLowerCase());
                            String said = value != null ? value : unknown(m.group(1));
                            // « [client 1](/pro/…) » : le repère servait de texte au lien.
                            return Matcher.quoteReplacement(
                                    m.group(3) != null ? "[" + said + "](" : said);
                        });
    }

    private static String unknown(String kind) {
        return switch (kind.toLowerCase()) {
            case "client" -> "ce client";
            case "membre" -> "ce membre";
            case "acheteur" -> "l'acheteur";
            case "vendeur" -> "le vendeur";
            case "bien" -> "le bien";
            default -> "(non connu)";
        };
    }

    /** Remet les noms dans les paramètres d'un outil. */
    public Map<String, Object> unmask(Map<String, Object> input) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (input != null) {
            input.forEach((k, v) -> out.put(k, v instanceof String s ? unmask(s) : v));
        }
        return out;
    }

    /** Masque un résultat d'outil : ses noms d'abord, puis tous ses textes. */
    public Object maskResult(Object value) {
        collect(value);
        return maskAll(value);
    }

    private void collect(Object value) {
        if (value instanceof Map<?, ?> m) {
            m.forEach(
                    (k, v) -> {
                        if (v instanceof String s) {
                            if ("client".equals(k)) {
                                register(s, CLIENT);
                            } else if (("agent".equals(k)
                                            || "membre".equals(k)
                                            || "auteur".equals(k))
                                    && !"à attribuer".equals(s)) {
                                register(s, MEMBER);
                            }
                        } else {
                            collect(v);
                        }
                    });
        } else if (value instanceof Collection<?> c) {
            c.forEach(this::collect);
        }
    }

    private Object maskAll(Object value) {
        if (value instanceof Map<?, ?> m) {
            Map<Object, Object> out = new LinkedHashMap<>();
            m.forEach((k, v) -> out.put(k, "lien".equals(k) ? v : maskAll(v)));
            return out;
        }
        if (value instanceof Collection<?> c) {
            return c.stream().map(this::maskAll).toList();
        }
        return value instanceof String s ? mask(s) : value;
    }

    /** Minuscules sans accents, lettre par lettre : la longueur reste celle du texte. */
    static String fold(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            String one = Normalizer.normalize(String.valueOf(s.charAt(i)), Normalizer.Form.NFD);
            char c = one.isEmpty() ? s.charAt(i) : one.charAt(0);
            b.append(Character.toLowerCase(c == '’' ? '\'' : c));
        }
        return b.toString();
    }

    static boolean common(String folded) {
        return COMMON.contains(folded);
    }
}
