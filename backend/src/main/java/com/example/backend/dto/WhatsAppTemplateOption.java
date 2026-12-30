package com.example.backend.dto;

import java.util.List;

/**
 * Modèle WhatsApp proposé dans un dossier.
 *
 * @param id null pour un modèle d'Atlas que l'agence n'a pas encore préparé
 * @param status état chez Meta ; MISSING sans modèle préparé
 * @param text message complété ; null si une donnée manque
 * @param blockers ce qui empêche l'envoi, vide si le modèle est prêt
 */
public record WhatsAppTemplateOption(
        Long id,
        String name,
        String title,
        String language,
        String category,
        String status,
        String text,
        List<String> blockers) {}
