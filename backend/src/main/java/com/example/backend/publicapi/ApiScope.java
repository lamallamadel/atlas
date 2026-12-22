package com.example.backend.publicapi;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Portée d'une clé d'API publique (SF-20, EX-API-015). {@code WRITE} comprend {@code READ} : une
 * clé lit toujours, et crée seulement si elle a {@code WRITE}.
 *
 * <p>Stockée dans {@code api_key.scopes} sous la forme {@code READ} ou {@code READ,WRITE}. Une clé
 * d'avant SF-20 (colonne vide ou valeurs anciennes) est en lecture seule : elle n'a jamais pu
 * écrire.
 */
public enum ApiScope {
    READ,
    WRITE;

    /** Portées d'une clé enregistrée ; tout ce qui n'est pas reconnu est ignoré. */
    public static Set<ApiScope> of(String stored) {
        Set<ApiScope> scopes = EnumSet.of(READ);
        if (stored == null) {
            return scopes;
        }
        for (String part : stored.split("[,\\s]+")) {
            if (part.trim().equalsIgnoreCase(WRITE.name())) {
                scopes.add(WRITE);
            }
        }
        return scopes;
    }

    /**
     * Portées demandées à la création ou à la modification d'une clé : vide = lecture seule ;
     * une valeur inconnue est refusée.
     */
    public static Set<ApiScope> parse(String requested) {
        Set<ApiScope> scopes = EnumSet.of(READ);
        if (requested == null || requested.isBlank()) {
            return scopes;
        }
        for (String part : requested.split("[,\\s]+")) {
            if (part.isBlank()) {
                continue;
            }
            try {
                scopes.add(ApiScope.valueOf(part.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(
                        "API_SCOPE_INVALID: portée inconnue « "
                                + part.trim()
                                + " » (READ ou WRITE).");
            }
        }
        return scopes;
    }

    /** Forme stockée : {@code READ} ou {@code READ,WRITE}. */
    public static String format(Set<ApiScope> scopes) {
        return scopes.contains(WRITE) ? "READ,WRITE" : "READ";
    }
}
