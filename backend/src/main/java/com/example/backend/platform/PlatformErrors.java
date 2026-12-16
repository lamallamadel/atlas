package com.example.backend.platform;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Refus de la console, au format du dépôt : « CODE: phrase en français. ». */
final class PlatformErrors {

    static final int REASON_MIN = 3;
    static final int REASON_MAX = 500;

    private PlatformErrors() {}

    static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }

    /** Motif interne de 3 à 500 caractères, sans les espaces autour. */
    static String requireReason(String reason) {
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.length() < REASON_MIN || trimmed.length() > REASON_MAX) {
            throw bad("REASON_REQUIRED: indiquez un motif de 3 à 500 caractères.");
        }
        return trimmed;
    }

    /** Texte obligatoire, limité à la taille de sa colonne. */
    static String requireText(String value, int max, String message) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty() || trimmed.length() > max) {
            throw bad(message);
        }
        return trimmed;
    }
}
