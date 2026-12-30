package com.example.backend.people;

/**
 * Canal par lequel une campagne est menée. Les codes communs avec le canal d'un dossier ({@link
 * com.example.backend.entity.enums.DossierSource}) portent le même nom.
 */
public enum CampaignChannel {
    /** Salon, portes ouvertes, journée de lancement. */
    EVENT,
    SOCIAL_MEDIA,
    /** Portail d'annonces. */
    PORTAL,
    /** Affichage, presse, radio, annonces payantes. */
    ADVERTISING,
    WEB,
    PHONE,
    /** Parrainage et recommandation. */
    REFERRAL,
    /** Personnes passées à l'agence. */
    WALK_IN,
    OTHER
}
