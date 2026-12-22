package com.example.backend.accounting;

/** État d'un règlement saisi dans Atlas. */
public enum PaymentStatus {
    RECORDED,
    /** Supérieur au reste dû : ni compté ni envoyé, à traiter (EX-CPT-012). */
    REVIEW,
    CANCELLED
}
