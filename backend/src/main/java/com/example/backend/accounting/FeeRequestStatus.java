package com.example.backend.accounting;

import java.util.EnumSet;
import java.util.Set;

/**
 * État d'une demande de facture ou d'avoir (SF-25 § 6). Atlas ne numérote jamais : le document
 * n'est une facture qu'une fois émis par le logiciel comptable, qui rend son numéro légal.
 */
public enum FeeRequestStatus {
    /** Préparée, modifiable. */
    DRAFT,
    /** Validée, pas encore partie vers le logiciel. */
    READY,
    /** Envoyée au logiciel, en attente de son numéro (« En attente d'émission »). */
    ISSUING,
    ISSUED,
    PARTIALLY_PAID,
    PAID,
    /** Annulée par un avoir total. */
    CREDITED,
    /** Rejetée ou en échec avant émission : à traiter par l'agence. */
    REVIEW,
    /** Abandonnée avant émission. */
    CANCELLED;

    /** Émis par le logiciel : figé (R-CPT-03), seuls l'état de paiement et le réglé évoluent. */
    public static final Set<FeeRequestStatus> ISSUED_STATES =
            EnumSet.of(ISSUED, PARTIALLY_PAID, PAID, CREDITED);

    public boolean issued() {
        return ISSUED_STATES.contains(this);
    }
}
