package com.example.backend.integrations.connections;

/**
 * La connexion ne peut pas appeler l'éditeur maintenant : état qui ne synchronise pas (à
 * reconnecter, déconnectée, suspendue) ou pause après une erreur passagère, jusqu'à {@code
 * next_attempt_at}.
 */
public class IntegrationPausedException extends RuntimeException {

    public IntegrationPausedException(String message) {
        super(message);
    }
}
