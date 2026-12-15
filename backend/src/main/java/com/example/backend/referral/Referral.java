package com.example.backend.referral;

/** Valeurs du programme de parrainage et d'affiliation (SF-14). */
public final class Referral {

    private Referral() {}

    /** Qui recommande : une agence cliente, ou un partenaire (consultant, comptable, réseau…). */
    public enum PartnerType {
        CLIENT,
        PARTENAIRE
    }

    /** Statut juridique d'un partenaire ; les particuliers ne sont pas acceptés (R-PAR-15). */
    public enum LegalStatus {
        SOCIETE,
        AUTO_ENTREPRENEUR,
        PARTICULIER
    }

    public enum PartnerStatus {
        CANDIDAT,
        ACTIF,
        SUSPENDU,
        CLOS,
        REFUSE
    }

    public enum AttributionSource {
        LIEN,
        CODE,
        DECLARATION,
        RECLAMATION
    }

    public enum AttributionStatus {
        EN_ATTENTE,
        QUALIFIEE,
        REJETEE,
        ANNULEE
    }

    /** AVOIR : mois offert à une agence cliente ; PRIME : versée à un partenaire. */
    public enum RewardType {
        AVOIR,
        PRIME
    }

    public enum RewardStatus {
        EN_ATTENTE,
        ACQUISE,
        VERSEE,
        REPRISE
    }

    public enum PayoutStatus {
        PREPARE,
        VERSE
    }

    /**
     * Alertes d'une attribution (R-PAR-03). Les cinq premières rejettent l'attribution ; {@code
     * DEMO_ANTERIEURE} est affichée à l'équipe, qui décide.
     */
    public enum Signal {
        MEME_ICE("Même entreprise"),
        MEME_RC("Même entreprise"),
        MEME_TELEPHONE("Même entreprise"),
        MEME_DOMAINE("Même entreprise"),
        DEJA_CLIENTE("Déjà cliente"),
        DEMO_ANTERIEURE(null);

        private final String rejection;

        Signal(String rejection) {
            this.rejection = rejection;
        }

        /** Motif de rejet automatique, ou null si le signal ne rejette pas. */
        public String rejection() {
            return rejection;
        }
    }
}
