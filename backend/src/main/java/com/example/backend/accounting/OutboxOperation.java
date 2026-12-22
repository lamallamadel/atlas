package com.example.backend.accounting;

/** Opération de la file comptable, dans l'ordre où elles dépendent (R-CPT-05). */
public enum OutboxOperation {
    /** Client facturé, créé ou retrouvé dans le logiciel. */
    PARTNER,
    INVOICE,
    CREDIT_NOTE,
    PAYMENT,
    PAYMENT_CANCEL
}
