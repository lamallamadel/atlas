package com.example.backend.ai;

/** Fonctions d'Atlas qui peuvent appeler un modèle (SF-27, A6). Tout nouvel appel en nomme une. */
public enum AiFunction {
    ASSISTANT,
    SUGGESTION,
    CRITERIA,
    REPLY,
    PITCH,
    CLAUSES,
    PHOTOS,
    DESCRIPTION,
    /** Argumentaire d'une estimation (SF-33, EX-AGT-123). */
    PORTAL,
    SYNDICATION,
    FOLLOW_UP,
    ESTIMATE
}
