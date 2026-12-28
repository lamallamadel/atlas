package com.example.backend.dto;

import com.example.backend.ai.EvidenceLevel;
import java.util.Map;

/**
 * Critères suggérés à partir des notes et messages du client, à valider par l'agent.
 *
 * @param suggestion seuls les champs justifiés par une citation sont renseignés
 * @param evidence citation du client pour chaque champ suggéré (clé = nom du champ)
 * @param levels solidité de chaque champ ; seul {@code VERIFIED} remplit le formulaire
 * @param engine openai, ollama ou regles (sans IA)
 */
public record CriteriaSuggestionResponse(
        DossierSearchCriteria suggestion,
        Map<String, String> evidence,
        Map<String, EvidenceLevel> levels,
        String engine,
        int notesUsed,
        int messagesUsed) {}
