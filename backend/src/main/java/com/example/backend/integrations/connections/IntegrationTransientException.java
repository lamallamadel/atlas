package com.example.backend.integrations.connections;

import java.time.Duration;

/**
 * Panne passagère de l'éditeur (indisponibilité, réseau, limite de débit) : on réessaie plus tard,
 * la connexion reste valide (EX-INT-008). {@code retryAfter} est le délai demandé par l'éditeur
 * (en-tête {@code Retry-After} d'une réponse 429), ou {@code null}.
 */
public class IntegrationTransientException extends RuntimeException {

    private final String code;
    private final Duration retryAfter;

    public IntegrationTransientException(String code, String message, Duration retryAfter) {
        super(message);
        this.code = code;
        this.retryAfter = retryAfter;
    }

    public IntegrationTransientException(String code, String message) {
        this(code, message, null);
    }

    public String code() {
        return code;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
