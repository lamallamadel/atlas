package com.example.backend.ai;

/**
 * Solidité d'une valeur lue dans les échanges (SF-27, A9). Seul {@link #VERIFIED} remplit le
 * formulaire ; le reste attend l'agent. Une valeur sans citation est écartée avant.
 */
public enum EvidenceLevel {
    /** Le client l'a écrit et les règles d'Atlas retrouvent la même valeur. */
    VERIFIED,
    /** Le client l'a écrit, la valeur est déduite par le modèle. */
    LIKELY,
    /** Vient d'une note de l'agent seulement, ou un autre passage dit autre chose. */
    POSSIBLE;

    public static EvidenceLevel of(String source, boolean foundByRules, boolean contradicted) {
        if (contradicted || source == null || "notes".equals(source)) {
            return POSSIBLE;
        }
        return foundByRules ? VERIFIED : LIKELY;
    }
}
