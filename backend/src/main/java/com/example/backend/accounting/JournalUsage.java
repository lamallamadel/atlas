package com.example.backend.accounting;

/**
 * Usage d'un journal du logiciel comptable : le journal des ventes, où naissent factures et
 * avoirs, et un journal par mode de règlement.
 */
public enum JournalUsage {
    SALES("sale", "Journal des ventes", "7124"),
    TRANSFER("bank", "Virements", "5141"),
    CARD_TERMINAL("bank", "Cartes (TPE)", "5141"),
    CHECK("bank", "Chèques", "5141"),
    CASH("cash", "Espèces", "5161");

    /** Type de journal attendu dans Odoo. */
    public final String journalType;

    public final String label;

    /** Compte CGNC indicatif, à confirmer par le comptable (D-CPT-11). */
    public final String cgncHint;

    JournalUsage(String journalType, String label, String cgncHint) {
        this.journalType = journalType;
        this.label = label;
        this.cgncHint = cgncHint;
    }

    public static JournalUsage of(PaymentMethod method) {
        return valueOf(method.name());
    }
}
