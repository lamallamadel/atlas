package com.example.backend.billing;

/** Carte bancaire (Stripe, prélèvement automatique) ou virement sur facture. */
public enum PaymentMethod {
    CARD,
    TRANSFER
}
