package com.example.backend.billing;

/**
 * État enregistré de l'abonnement. L'accès réel (complet, délai de grâce, lecture seule) se déduit
 * des dates : voir {@link SubscriptionAccess}.
 */
public enum SubscriptionStatus {
    /** Essai de 14 jours, aucune offre payée. */
    TRIAL,
    /** Offre choisie ; couverte jusqu'à {@code paidUntil}. */
    ACTIVE,
    /** Résilié : l'accès complet s'arrête à la fin de la période payée. */
    CANCELLED,
    /** Accès offert par la plateforme (démonstration, partenaire). */
    COMPLIMENTARY
}
