package com.example.backend.workflow;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Actions automatiques d'un passage de statut ({@code actionsJson} d'une transition d'un workflow
 * d'agence), réglées dans l'éditeur graphique des règles et exécutées après le changement de statut
 * ({@link TransitionActionRunner}).
 *
 * <ul>
 *   <li>{@code CREATE_TASK} : {@code title} (obligatoire, 200 caractères au plus), {@code
 *       dueInDays} (0 à 365, 1 par défaut), {@code assignTo} {@code DOSSIER_AGENT} (agent du
 *       dossier, sinon l'auteur du passage) ou {@code MOVER} (l'auteur du passage).
 *   <li>{@code SEND_EMAIL} : {@code text} (obligatoire, 2000 caractères au plus ; {@code {prenom}},
 *       {@code {nom}}, {@code {agence}} remplacés), {@code subject} facultatif. Envoyé au client
 *       seulement avec son accord « suivi du dossier » par e-mail.
 * </ul>
 */
public final class TransitionActions {

    public static final String CREATE_TASK = "CREATE_TASK";
    public static final String SEND_EMAIL = "SEND_EMAIL";
    public static final String DOSSIER_AGENT = "DOSSIER_AGENT";
    public static final String MOVER = "MOVER";

    private TransitionActions() {}

    /** Erreurs en français des actions des passages ; vide si tout est valable. */
    @SuppressWarnings("unchecked")
    public static List<String> validate(List<Map<String, Object>> transitions) {
        List<String> errors = new ArrayList<>();
        if (transitions == null) {
            return errors;
        }
        for (Map<String, Object> t : transitions) {
            Object approval = t.get("requiresApproval");
            if (approval != null && !(approval instanceof Boolean)) {
                errors.add(
                        "Validation du passage "
                                + t.get("fromState")
                                + " → "
                                + t.get("toState")
                                + " : oui ou non attendu.");
            }
            Object raw = t.get("actionsJson");
            if (raw == null) {
                continue;
            }
            String move = t.get("fromState") + " → " + t.get("toState");
            if (!(raw instanceof List<?> list)) {
                errors.add("Actions illisibles pour le passage " + move + ".");
                continue;
            }
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> a)) {
                    errors.add("Action illisible pour le passage " + move + ".");
                    continue;
                }
                Map<String, Object> action = (Map<String, Object>) a;
                String type = str(action.get("type"));
                if (CREATE_TASK.equals(type)) {
                    String title = str(action.get("title")).trim();
                    if (title.isEmpty() || title.length() > 200) {
                        errors.add("Tâche du passage " + move + " : titre de 1 à 200 caractères.");
                    }
                    Integer due = dueInDays(action);
                    if (due == null || due < 0 || due > 365) {
                        errors.add("Tâche du passage " + move + " : échéance de 0 à 365 jours.");
                    }
                    String who = str(action.get("assignTo"));
                    if (!who.isEmpty() && !DOSSIER_AGENT.equals(who) && !MOVER.equals(who)) {
                        errors.add("Tâche du passage " + move + " : destinataire inconnu.");
                    }
                } else if (SEND_EMAIL.equals(type)) {
                    String text = str(action.get("text")).trim();
                    if (text.isEmpty() || text.length() > 2000) {
                        errors.add(
                                "E-mail du passage " + move + " : texte de 1 à 2000 caractères.");
                    }
                    if (str(action.get("subject")).length() > 200) {
                        errors.add(
                                "E-mail du passage "
                                        + move
                                        + " : objet de 200 caractères au plus.");
                    }
                } else {
                    errors.add("Action inconnue pour le passage " + move + " : " + type + ".");
                }
            }
        }
        return errors;
    }

    /** Échéance en jours (1 par défaut), null si ce n'est pas un nombre entier. */
    public static Integer dueInDays(Map<String, Object> action) {
        Object v = action.get("dueInDays");
        if (v == null) {
            return 1;
        }
        if (v instanceof Number n && n.doubleValue() == Math.floor(n.doubleValue())) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(v.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Description en français, pour l'aperçu « Tester les règles ». */
    public static String describe(Map<String, Object> action) {
        String type = str(action.get("type"));
        if (CREATE_TASK.equals(type)) {
            Integer d = dueInDays(action);
            String due =
                    d == null || d == 0
                            ? "à faire le jour même"
                            : "à faire sous " + d + (d > 1 ? " jours" : " jour");
            return "Tâche « " + str(action.get("title")).trim() + " », " + due;
        }
        if (SEND_EMAIL.equals(type)) {
            String subject = str(action.get("subject")).trim();
            return "E-mail au client"
                    + (subject.isEmpty() ? "" : " « " + subject + " »")
                    + " (avec son accord)";
        }
        return type;
    }

    /** {@code {prenom}}, {@code {nom}}, {@code {agence}} remplacés. */
    public static String fill(String text, String leadName, String agency) {
        String name = leadName == null ? "" : leadName.trim();
        String first = name.isEmpty() ? "" : name.split("\\s+")[0];
        return text.replace("{prenom}", first)
                .replace("{nom}", name)
                .replace("{agence}", agency == null ? "" : agency);
    }

    static String str(Object o) {
        return o == null ? "" : o.toString();
    }
}
