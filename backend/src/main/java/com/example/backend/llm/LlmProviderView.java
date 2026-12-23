package com.example.backend.llm;

import java.time.LocalDateTime;

/** Ce que l'écran affiche d'un fournisseur. Aucune clé n'y figure (SF-29, EX-IAF-003). */
public record LlmProviderView(
        LlmProvider provider,
        String model,
        String baseUrl,
        LocalDateTime verifiedAt,
        boolean ownedByAgency) {}
