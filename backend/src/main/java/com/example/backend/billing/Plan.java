package com.example.backend.billing;

/**
 * Offre par utilisateur (décision du 2026-12-29, SF-08) : quatre niveaux, un prix par utilisateur
 * et par mois. Un niveau n'est lié à aucun nombre d'agents : l'agence choisit son niveau et son
 * nombre d'utilisateurs, et paie le prix du niveau multiplié par ses utilisateurs. Les niveaux ne
 * se distinguent que par leurs fonctions ({@link PlanFeatures}) et leurs quotas ({@link
 * PlanLimits}). Montants hors taxes, en centimes de dirham.
 *
 * <p>L'ordre des constantes est l'ordre des niveaux : un niveau contient tout ce que contiennent
 * ceux qui le précèdent ({@link #includes(Plan)}).
 */
public enum Plan {
    ESSENTIEL("Essentiel", 11_900, 9_500),
    AGENCE("Agence", 18_900, 15_100),
    PREMIUM("Premium", 24_900, 19_900),
    RESEAU("Réseau", 29_900, 23_900);

    /** Remise affichée de l'abonnement annuel ; les prix annuels exacts sont dans chaque niveau. */
    public static final int ANNUAL_DISCOUNT_PERCENT = 20;

    /** TVA marocaine. */
    public static final int TVA_PERCENT = 20;

    /** Garde contre une faute de frappe : il n'y a ni minimum ni plafond décidé par niveau. */
    public static final int MAX_SEATS = 999;

    /**
     * Prix fondateur (décisions du 2026-12-14 et du 2026-12-29) : moitié prix pendant les 12
     * premiers mois payés, sur le prix par utilisateur, pour les {@value #FOUNDER_MAX_AGENCIES}
     * premières agences qui choisissent leur offre tant que l'offre est ouverte ({@code
     * atlas.billing.founder-offer.enabled}).
     */
    public static final int FOUNDER_DISCOUNT_PERCENT = 50;

    public static final int FOUNDER_MONTHS = 12;

    /** Places du prix fondateur (décision du 2026-12-29 : « les 20 premières »). */
    public static final int FOUNDER_MAX_AGENCIES = 20;

    private final String label;
    private final long seatMonthlyCents;
    private final long seatAnnualMonthlyCents;

    Plan(String label, long seatMonthlyCents, long seatAnnualMonthlyCents) {
        this.label = label;
        this.seatMonthlyCents = seatMonthlyCents;
        this.seatAnnualMonthlyCents = seatAnnualMonthlyCents;
    }

    public String label() {
        return label;
    }

    /** Prix d'un utilisateur pour un mois, en mensuel. */
    public long seatMonthlyCents() {
        return seatMonthlyCents;
    }

    /** Prix d'un utilisateur par mois, en annuel (95, 151, 199 et 239 MAD décidés). */
    public long seatAnnualMonthlyCents() {
        return seatAnnualMonthlyCents;
    }

    /** Prix d'un utilisateur pour une période entière. */
    public long seatPeriodCents(BillingPeriod period) {
        return period == BillingPeriod.ANNUAL
                ? seatAnnualMonthlyCents * period.months()
                : seatMonthlyCents * period.months();
    }

    /** Ce niveau contient tout ce que contient {@code other}. */
    public boolean includes(Plan other) {
        return other == null || ordinal() >= other.ordinal();
    }
}
