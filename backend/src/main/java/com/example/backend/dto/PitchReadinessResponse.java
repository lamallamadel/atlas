package com.example.backend.dto;

import java.util.List;

/**
 * Peut-on envoyer un bien à ce client ? Lu avant le premier clic, pour ne pas ouvrir un message qui
 * ne partira pas.
 *
 * @param possible au moins un canal (WhatsApp ou SMS) est utilisable
 * @param missing ce qui manque, en français ; vide si l'envoi est possible
 */
public record PitchReadinessResponse(boolean possible, List<String> missing) {}
