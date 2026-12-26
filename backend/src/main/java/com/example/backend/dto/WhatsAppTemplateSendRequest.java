package com.example.backend.dto;

/** Envoi d'un modèle WhatsApp depuis un dossier ; {@code annonceId} pour un message sur un bien. */
public record WhatsAppTemplateSendRequest(String name, String language, Long annonceId) {}
