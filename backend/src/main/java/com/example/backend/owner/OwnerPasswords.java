package com.example.backend.owner;

import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Règles du mot de passe d'un propriétaire, vérifiées avant d'appeler l'annuaire (et avant de
 * consommer le code reçu par SMS) : mêmes règles que la politique du realm posée par {@code
 * infra/scripts/keycloak-realm-hardening.sh} ({@code length(10) and notUsername and notEmail}).
 * L'historique des 3 derniers mots de passe n'est connu que de Keycloak : son refus arrive après,
 * en {@link #rejected()}.
 */
public final class OwnerPasswords {

    public static final int MIN_LENGTH = 10;

    private OwnerPasswords() {}

    /** Lève 400 {@code PASSWORD_WEAK} si le mot de passe ne suit pas les règles. */
    public static void check(String password, String username, String email) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw bad("PASSWORD_WEAK: " + MIN_LENGTH + " caractères au moins.");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (username != null && lower.equals(username.toLowerCase(Locale.ROOT))) {
            throw bad("PASSWORD_WEAK: le mot de passe ne peut pas être votre numéro.");
        }
        if (email != null && !email.isBlank() && lower.equals(email.trim().toLowerCase(Locale.ROOT))) {
            throw bad("PASSWORD_WEAK: le mot de passe ne peut pas être votre e-mail.");
        }
    }

    /** Refus de l'annuaire (politique du realm, dont l'historique des mots de passe). */
    public static ResponseStatusException rejected() {
        return bad(
                "PASSWORD_REJECTED: mot de passe refusé. Choisissez-en un autre (10 caractères au"
                        + " moins, différent de vos derniers mots de passe).");
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
