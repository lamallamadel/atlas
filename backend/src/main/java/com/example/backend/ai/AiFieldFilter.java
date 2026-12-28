package com.example.backend.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Retire d'un résultat d'outil les champs que l'agence a coupés. Une clé sans champ déclaré ne sort
 * pas : un nouvel outil doit la nommer dans {@link AiField}.
 */
public final class AiFieldFilter {

    private AiFieldFilter() {}

    /** Outil inutile quand son champ est coupé. */
    private static final Map<String, AiField> TOOLS =
            Map.of(
                    "chercher_biens", AiField.LISTINGS,
                    "biens_pour_client", AiField.LISTINGS,
                    "agenda", AiField.APPOINTMENTS,
                    "chiffres_agence", AiField.FIGURES);

    public static boolean offers(String tool, Set<AiField> off) {
        AiField f = TOOLS.get(tool);
        return f == null || !off.contains(f);
    }

    public static Object keep(Object value, Set<AiField> off) {
        if (value instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            m.forEach(
                    (k, v) -> {
                        String key = String.valueOf(k);
                        if (!AiField.known(key)
                                || AiField.of(key).filter(off::contains).isPresent()) {
                            return;
                        }
                        // Contenu libre : critères du client, activités, chiffres par étape.
                        out.put(key, whole(key) ? inside(v, off) : keep(v, off));
                    });
            return out;
        }
        if (value instanceof List<?> l) {
            List<Object> out = new ArrayList<>();
            l.forEach(v -> out.add(keep(v, off)));
            return out;
        }
        return value;
    }

    private static boolean whole(String key) {
        return switch (key) {
            case "projet",
                            "activites",
                            "rendez_vous",
                            "creneaux_occupes",
                            "passages_possibles",
                            "dossiers_par_etape_actuelle" ->
                    true;
            default -> false;
        };
    }

    /** Sous une clé déjà permise, seuls les champs coupés partent (le budget dans le projet). */
    private static Object inside(Object value, Set<AiField> off) {
        if (value instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            m.forEach(
                    (k, v) -> {
                        String key = String.valueOf(k);
                        if (AiField.of(key).filter(off::contains).isEmpty()) {
                            out.put(key, inside(v, off));
                        }
                    });
            return out;
        }
        if (value instanceof List<?> l) {
            List<Object> out = new ArrayList<>();
            l.forEach(v -> out.add(inside(v, off)));
            return out;
        }
        return value;
    }
}
