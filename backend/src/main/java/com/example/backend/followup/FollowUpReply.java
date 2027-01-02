package com.example.backend.followup;

import java.util.Map;

/**
 * Réponse proposée à l'agent quand le client d'un plan de suivi écrit (EX-AGT-070) : ce que le
 * modèle reçoit et le contrôle de ce qu'il rend. Le jeu d'essai passe par ici aussi.
 */
public final class FollowUpReply {

    public enum Rejection {
        LENGTH,
        /** Un lien, une adresse ou un chiffre : rien de tel n'a été donné au modèle. */
        CONTACT,
        LANGUAGE
    }

    private FollowUpReply() {}

    /** Le message du client ne part pas au modèle. */
    public static Map<String, Object> body(String language) {
        return Map.of(
                "task",
                "reply",
                "language",
                language,
                "facts",
                Map.of("event", "message_received"));
    }

    /** Pourquoi la réponse n'est pas proposée ; null si elle l'est. */
    public static Rejection check(String text, String language) {
        if (text.isBlank() || text.length() > 500) return Rejection.LENGTH;
        if (text.matches("(?is).*(https?:|www[.]|@|[<>]|\\p{Nd}).*")) return Rejection.CONTACT;
        boolean arabic =
                text.codePoints()
                        .anyMatch(
                                c ->
                                        Character.UnicodeScript.of(c)
                                                == Character.UnicodeScript.ARABIC);
        return "ar".equals(language) == arabic ? null : Rejection.LANGUAGE;
    }
}
