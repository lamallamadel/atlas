package com.example.backend.dto;

import java.util.List;

/**
 * Modèle WhatsApp prêt à envoyer depuis un dossier.
 *
 * @param text message complété ; null si une donnée manque
 * @param blockers ce qui empêche l'envoi, vide si rien
 */
public record WhatsAppTemplateOption(
        String name, String language, String text, List<String> blockers) {}
