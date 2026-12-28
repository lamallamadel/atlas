package com.example.backend.oauthapps;

/**
 * Ce que les membres d'une agence peuvent autoriser (SF-28, EX-OAU-009, D-OAU-04). « Toute
 * application vérifiée » viendra avec les applications publiques (EX-OAU-002).
 */
public enum OAuthMemberPolicy {
    /** Par défaut : seulement les applications que l'administrateur a permises. */
    ALLOWED_ONLY,
    /** Aucune : seul l'administrateur autorise une application en son nom. */
    NONE
}
