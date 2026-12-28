package com.example.backend.llm;

/** Fournisseur de modèle de langage qu'une agence ou la plateforme peut choisir (SF-29). */
public enum LlmProvider {
    ANTHROPIC,
    OPENAI,
    OPENAI_COMPATIBLE,
    /** Adresse connue du brain : l'agence ne saisit que sa clé et le modèle. */
    CEREBRAS,
    /** Adresse européenne fixe, connue du brain (SF-27, A15). */
    MISTRAL
}
