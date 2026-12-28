package com.example.backend.ai;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Ce que l'IA peut lire, champ par champ (SF-27, A12). L'administrateur en coupe ; un champ coupé
 * disparaît d'Atlas IA, de Claude et ChatGPT branchés sur Atlas, et des textes lus par le modèle.
 */
public enum AiField {
    CLIENT("Client", "Nom du client"),
    STATUS("Client", "Statut du dossier et raison d'une perte"),
    AGENT("Client", "Agent qui suit le dossier"),
    PROJECT("Projet", "Critères de recherche"),
    BUDGET("Projet", "Budget"),
    NOTES("Échanges", "Notes de l'agent"),
    MESSAGES("Échanges", "Messages du client"),
    ACTIVITIES("Échanges", "Activités du dossier"),
    APPOINTMENTS("Agenda", "Rendez-vous et créneaux occupés"),
    PLACE("Agenda", "Lieu des rendez-vous"),
    LISTINGS("Biens", "Annonces de l'agence"),
    PRICE("Biens", "Prix des annonces"),
    FIGURES("Agence", "Chiffres de l'agence");

    private final String group;
    private final String label;

    AiField(String group, String label) {
        this.group = group;
        this.label = label;
    }

    public String group() {
        return group;
    }

    public String label() {
        return label;
    }

    /** Clés d'un résultat d'outil qui ne disent rien par elles-mêmes : toujours lisibles. */
    private static final Set<String> STRUCTURE =
            Set.of(
                    "erreur", "id", "lien", "total", "dossiers", "biens", "cree_le", "mis_a_jour",
                    "derniere_activite", "periode", "note");

    private static final Map<String, AiField> KEYS = keys();

    private static Map<String, AiField> keys() {
        Map<String, AiField> m = new HashMap<>();
        m.put("client", CLIENT);
        for (String k : new String[] {"statut", "raison_perte", "passages_possibles"}) {
            m.put(k, STATUS);
        }
        for (String k : new String[] {"agent", "membre"}) {
            m.put(k, AGENT);
        }
        m.put("projet", PROJECT);
        for (String k : new String[] {"budgetMin", "budgetMax"}) {
            m.put(k, BUDGET);
        }
        m.put("notes", NOTES);
        m.put("activites", ACTIVITIES);
        for (String k : new String[] {"rendez_vous", "creneaux_occupes"}) {
            m.put(k, APPOINTMENTS);
        }
        m.put("lieu", PLACE);
        for (String k :
                new String[] {
                    "bien", "titre", "ville", "categorie", "transaction", "surface_m2", "pieces",
                    "a_verifier", "score", "correspond"
                }) {
            m.put(k, LISTINGS);
        }
        m.put("prix", PRICE);
        for (String k :
                new String[] {
                    "dossiers_par_etape_actuelle",
                    "premiere_reponse_heures",
                    "rendez_vous_honores_pourcent",
                    "delai_moyen_gain_jours"
                }) {
            m.put(k, FIGURES);
        }
        return m;
    }

    /** Champ d'une clé ; vide pour une clé de structure ou inconnue ({@link #known}). */
    static Optional<AiField> of(String key) {
        return Optional.ofNullable(KEYS.get(key));
    }

    static boolean known(String key) {
        return STRUCTURE.contains(key) || KEYS.containsKey(key);
    }
}
