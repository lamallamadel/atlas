package com.example.backend.dto;

/**
 * Envoi d'un modèle WhatsApp depuis un dossier, désigné par son nom et sa langue ; {@code
 * annonceId} pour un message sur un bien choisi pour ce client.
 */
public record WhatsAppTemplateSendRequest(String name, String language, Long annonceId) {}
