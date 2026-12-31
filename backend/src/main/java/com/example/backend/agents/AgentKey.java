package com.example.backend.agents;

import com.example.backend.entitlement.Feature;
import java.util.Arrays;
import java.util.Optional;

/**
 * Les quatre agents IA d'une agence (SF-33, code {@code AGENT_KEY}). Chacun a sa clé de module,
 * coupée par défaut (EX-AGT-120). Atlas IA, l'assistant de l'espace Pro, n'en fait pas partie : il
 * a ses propres réglages.
 */
public enum AgentKey {
    PORTAL(Feature.MODULE_AGENT_PORTAL, "Assistant du portail"),
    FOLLOW_UP(Feature.MODULE_AGENT_FOLLOW_UP, "Suivi des leads"),
    VALUATION(Feature.MODULE_AGENT_VALUATION, "Estimation du bien"),
    SYNDICATION(Feature.MODULE_AGENT_SYNDICATION, "Diffusion des annonces");

    private final Feature feature;
    private final String label;

    AgentKey(Feature feature, String label) {
        this.feature = feature;
        this.label = label;
    }

    /** Module qui ouvre cet agent IA à une agence. */
    public Feature feature() {
        return feature;
    }

    public String label() {
        return label;
    }

    /** Clé d'une adresse ({@code follow_up} ou {@code FOLLOW_UP}). */
    public static Optional<AgentKey> fromPath(String value) {
        if (value == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(k -> k.name().equalsIgnoreCase(value)).findFirst();
    }
}
