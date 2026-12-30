package com.example.backend.whatsapptemplates;

import com.example.backend.entity.WhatsAppTemplate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Texte d'un modèle : écrit avec des parties nommées ({@code {{CLIENT_FIRST_NAME}}}), envoyé à Meta
 * avec des numéros ({@code {{1}}}). Chaque apparition a son numéro, dans l'ordre du texte.
 *
 * @param body texte numéroté, celui de Meta
 * @param fields {@code fields.get(0)} remplit {@code {{1}}}
 */
public record TemplateText(String body, List<TemplateField> fields) {

    public static final int MAX_LENGTH = 1024;

    private static final Pattern NAMED = Pattern.compile("\\{\\{\\s*([A-Z_]+)\\s*}}");
    private static final Pattern NUMBERED = Pattern.compile("\\{\\{(\\d+)}}");
    private static final Pattern ANY = Pattern.compile("\\{\\{[^{}]*}}");
    private static final Pattern STARTS = Pattern.compile("(?s)^[\\s\\p{Punct}«»]*\\{\\{.*");
    private static final Pattern ENDS = Pattern.compile("(?s).*}}[\\s\\p{Punct}«»،؟]*$");

    /** Lit le texte écrit par l'agence ; un refus dit quoi corriger. */
    public static TemplateText parse(String source) {
        String text = source == null ? "" : source.replace("\r\n", "\n").strip();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("Écrivez le texte du message.");
        }
        List<TemplateField> fields = new ArrayList<>();
        Matcher m = ANY.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            Matcher named = NAMED.matcher(m.group());
            TemplateField field = named.matches() ? field(named.group(1)) : null;
            if (field == null) {
                throw new IllegalArgumentException(
                        "« " + m.group() + " » n'est pas une partie connue : choisissez-la dans la liste.");
            }
            fields.add(field);
            m.appendReplacement(out, Matcher.quoteReplacement("{{" + fields.size() + "}}"));
        }
        m.appendTail(out);
        String body = out.toString();
        if (STARTS.matcher(body).matches() || ENDS.matcher(body).matches()) {
            throw new IllegalArgumentException(
                    "WhatsApp refuse un message qui commence ou finit par une partie variable :"
                            + " ajoutez un mot avant ou après.");
        }
        if (body.replaceAll("\\{\\{\\d+}}", "").contains("{{") || body.contains("\n\n\n")) {
            throw new IllegalArgumentException(
                    "Retirez les accolades seules et les lignes vides en trop : WhatsApp les refuse.");
        }
        if (body.length() > MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "Ce texte est trop long : " + MAX_LENGTH + " caractères au plus.");
        }
        return new TemplateText(body, List.copyOf(fields));
    }

    /** Texte en service du modèle ; vide s'il n'en a pas ou si ses parties sont inconnues. */
    public static TemplateText of(WhatsAppTemplate t) {
        String body = body(t.getComponents());
        List<TemplateField> fields = fields(t.getVariables());
        if (fields == null) {
            fields =
                    com.example.backend.integrations.WhatsAppTemplateCatalog.find(
                                    t.getName(), t.getLanguage())
                            .map(e -> e.fields())
                            .orElse(List.of());
        }
        return new TemplateText(body, fields);
    }

    /** Faux si une partie du texte n'a pas de sens connu : Atlas ne saurait pas le remplir. */
    public boolean fillable() {
        if (body == null) {
            return false;
        }
        List<Integer> used =
                NUMBERED.matcher(body).results().map(r -> Integer.parseInt(r.group(1))).toList();
        for (int i = 0; i < used.size(); i++) {
            if (used.get(i) != i + 1) {
                return false;
            }
        }
        return used.size() == fields.size() && ANY.matcher(body).results().count() == used.size();
    }

    /** Texte à relire et modifier, avec ses parties nommées. */
    public String source() {
        return replace(
                i -> i < fields.size() ? "{{" + fields.get(i).name() + "}}" : "{{" + (i + 1) + "}}");
    }

    public String fill(List<String> values) {
        return replace(i -> i < values.size() ? values.get(i) : "");
    }

    public List<String> codes() {
        return fields.stream().map(Enum::name).toList();
    }

    /** Composant BODY de Meta, avec un exemple par partie variable. */
    public List<Map<String, Object>> components(String language, String publicBaseUrl) {
        Map<String, Object> component = new LinkedHashMap<>();
        component.put("type", "BODY");
        component.put("text", body);
        if (!fields.isEmpty()) {
            component.put(
                    "example",
                    Map.of(
                            "body_text",
                            List.of(
                                    fields.stream()
                                            .map(f -> f.example(language, publicBaseUrl))
                                            .toList())));
        }
        return new ArrayList<>(List.of(component));
    }

    private String replace(java.util.function.IntFunction<String> value) {
        if (body == null) {
            return null;
        }
        return NUMBERED.matcher(body)
                .replaceAll(
                        r ->
                                Matcher.quoteReplacement(
                                        value.apply(Integer.parseInt(r.group(1)) - 1)));
    }

    static List<TemplateField> fields(List<String> codes) {
        if (codes == null) {
            return null;
        }
        List<TemplateField> found = new ArrayList<>();
        for (String code : codes) {
            TemplateField f = field(code);
            if (f == null) {
                return List.of();
            }
            found.add(f);
        }
        return found;
    }

    private static TemplateField field(String code) {
        for (TemplateField f : TemplateField.values()) {
            if (f.name().equals(code)) {
                return f;
            }
        }
        return null;
    }

    static String body(List<Map<String, Object>> components) {
        if (components == null) {
            return null;
        }
        return components.stream()
                .filter(c -> "BODY".equalsIgnoreCase(String.valueOf(c.get("type"))))
                .map(c -> c.get("text"))
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .findFirst()
                .orElse(null);
    }
}
