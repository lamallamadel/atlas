package com.example.backend.accounting;

/** État d'une opération de la file comptable (SF-25 § 6). */
public enum OutboxStatus {
    PENDING,
    IN_PROGRESS,
    SYNCED,
    /** Huit essais sans réponse : visible en revue (R-CPT-06). */
    FAILED,
    /** Refus métier du logiciel : ne se relance pas seul (R-CPT-07). */
    MANUAL_REVIEW,
    CANCELLED
}
