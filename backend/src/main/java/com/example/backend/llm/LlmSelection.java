package com.example.backend.llm;

/**
 * Fournisseur retenu pour une agence : sa propre configuration, ou le défaut de la plateforme.
 * La clé vit ici en clair le temps d'un appel, jamais dans une réponse ni un journal.
 */
public record LlmSelection(
        LlmProvider provider,
        String model,
        String baseUrl,
        String apiKey,
        boolean ownedByAgency) {

    @Override
    public String toString() {
        return "LlmSelection[provider=" + provider + ", model=" + model + ", ownedByAgency=" + ownedByAgency + "]";
    }
}
