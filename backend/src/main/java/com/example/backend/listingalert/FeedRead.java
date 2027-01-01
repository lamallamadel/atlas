package com.example.backend.listingalert;

import com.example.backend.integrations.IntegrationFeedEntity;

/**
 * Un portail vient de lire le flux de l'agence (SF-33, EX-AGT-101) : l'alerte « flux non lu »
 * ouverte sur ce portail n'a plus de cause.
 */
public record FeedRead(String orgId, IntegrationFeedEntity.Kind kind) {}
