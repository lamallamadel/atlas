package com.example.backend.billing;

/** Facture à payer, payée, ou annulée (remplacée après un changement d'offre). */
public enum InvoiceStatus {
    OPEN,
    PAID,
    VOID
}
