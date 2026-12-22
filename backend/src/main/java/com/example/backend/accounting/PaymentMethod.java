package com.example.backend.accounting;

/** Mode de règlement d'un client (SF-25 § 3) ; chacun va dans son journal du logiciel. */
public enum PaymentMethod {
    TRANSFER,
    CARD_TERMINAL,
    CHECK,
    CASH
}
