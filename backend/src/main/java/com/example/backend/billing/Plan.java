package com.example.backend.billing;

/**
 * Offre par paliers (lot 5, offre 1) : un forfait mensuel par agence selon le nombre d'utilisateurs
 * inclus, toutes les fonctions comprises. Montants hors taxes, en centimes de dirham.
 */
public enum Plan {
    ESSENTIEL("Essentiel", 69_000, 3),
    AGENCE("Agence", 129_000, 10),
    RESEAU("Réseau", 249_000, 30);

    /** Utilisateur au-delà de ceux du palier, par mois, hors taxes. */
    public static final long EXTRA_USER_CENTS = 9_900;

    /** Remise de l'abonnement annuel. */
    public static final int ANNUAL_DISCOUNT_PERCENT = 20;

    /** TVA marocaine. */
    public static final int TVA_PERCENT = 20;

    /** Utilisateurs supplémentaires au plus, quel que soit le palier. */
    public static final int MAX_EXTRA_USERS = 50;

    /**
     * Prix fondateur (décision du 2026-12-14) : moitié prix pendant les 12 premiers mois payés, pour
     * toute agence qui choisit son offre tant que l'offre est ouverte ({@code
     * atlas.billing.founder-offer.enabled}), sans limite du nombre d'agences.
     */
    public static final int FOUNDER_DISCOUNT_PERCENT = 50;

    public static final int FOUNDER_MONTHS = 12;

    private final String label;
    private final long monthlyCents;
    private final int includedUsers;

    Plan(String label, long monthlyCents, int includedUsers) {
        this.label = label;
        this.monthlyCents = monthlyCents;
        this.includedUsers = includedUsers;
    }

    public String label() {
        return label;
    }

    public long monthlyCents() {
        return monthlyCents;
    }

    public int includedUsers() {
        return includedUsers;
    }
}
