package com.example.backend.util;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Orthographes d'une même origine de dossier (« Website », « Site web ») : les rapports les
 * comptent ensemble et le filtre des dossiers les trouve toutes. Mêmes libellés que {@code
 * frontend/src/app/utils/lead-source.ts} (changer les deux).
 */
public final class LeadSources {

    public static final String UNKNOWN = "UNKNOWN";

    private static final Map<String, List<String>> SPELLINGS = new LinkedHashMap<>();

    static {
        SPELLINGS.put("Site web", List.of("site web", "website", "web"));
        SPELLINGS.put("Visite en agence", List.of("visite en agence", "walk in"));
        SPELLINGS.put("Téléphone", List.of("téléphone", "telephone", "phone", "phone call", "call"));
        SPELLINGS.put("E-mail", List.of("e mail", "email"));
        SPELLINGS.put("Recommandation", List.of("recommandation", "referral"));
        SPELLINGS.put(
                "Réseaux sociaux", List.of("réseaux sociaux", "reseaux sociaux", "social media"));
        SPELLINGS.put("Application mobile", List.of("application mobile", "mobile app", "mobile"));
        SPELLINGS.put("Publicité", List.of("publicité", "publicite", "advertisement"));
        SPELLINGS.put("Autre", List.of("autre", "other"));
        SPELLINGS.put(UNKNOWN, List.of("unknown", "non renseignée", "non renseignee"));
    }

    private LeadSources() {}

    /** Libellé commun d'une origine connue ; un autre texte est rendu tel quel. */
    public static String canonical(String raw) {
        if (raw == null || raw.isBlank()) {
            return UNKNOWN;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s_-]+", " ");
        return SPELLINGS.entrySet().stream()
                .filter(e -> e.getValue().contains(key))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(raw.trim());
    }

    /** Toutes les écritures, en minuscules, d'une origine connue ; vide sinon. */
    public static List<String> spellings(String raw) {
        return SPELLINGS.getOrDefault(canonical(raw), List.of()).stream()
                .flatMap(
                        s ->
                                List.of(s, s.replace(' ', '-'), s.replace(' ', '_')).stream()
                                        .distinct())
                .toList();
    }
}
