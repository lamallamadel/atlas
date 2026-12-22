package com.example.backend.security;

import java.util.Collection;
import java.util.Locale;

/**
 * Rôles d'une agence, portés par les rôles de realm Keycloak du même nom. L'ancien rôle {@code PRO}
 * est lu comme {@link #AGENT}. Le comptable (SF-25) est à part : il n'est pas membre de terrain
 * (pas de {@code ROLE_PRO}) et n'ouvre que la comptabilité et son compte ({@link AccountantScope}).
 */
public enum AgencyRole {
    ADMIN("Administrateur"),
    MANAGER("Manager"),
    AGENT("Agent"),
    ACCOUNTANT("Comptable");

    /** Rôles Keycloak qu'un changement de rôle d'agence remplace. */
    public static final java.util.List<String> KEYCLOAK_ROLES =
            java.util.List.of("ADMIN", "MANAGER", "AGENT", "PRO", "ACCOUNTANT");

    /** Message des refus de rôle inconnu. */
    public static final String EXPECTED =
            "INVALID_ROLE: rôle attendu ADMIN, MANAGER, AGENT ou ACCOUNTANT.";

    private final String label;

    AgencyRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** {@code null} si la valeur n'est pas un rôle d'agence. */
    public static AgencyRole parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "ADMIN", "ADMIN_ORG" -> ADMIN;
            case "MANAGER" -> MANAGER;
            case "AGENT", "PRO" -> AGENT;
            case "ACCOUNTANT", "COMPTABLE" -> ACCOUNTANT;
            default -> null;
        };
    }

    /** Le plus élevé des rôles d'agence présents, ou {@code null}. */
    public static AgencyRole highest(Collection<String> roles) {
        AgencyRole best = null;
        if (roles == null) {
            return null;
        }
        for (String r : roles) {
            AgencyRole role = parse(r);
            if (role != null && (best == null || role.ordinal() < best.ordinal())) {
                best = role;
            }
        }
        return best;
    }
}
