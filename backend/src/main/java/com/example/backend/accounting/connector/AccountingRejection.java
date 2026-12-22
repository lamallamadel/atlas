package com.example.backend.accounting.connector;

/**
 * Refus définitif du logiciel comptable (clé refusée, droits, version, base inconnue, donnée
 * refusée) : ne se relance pas seul (R-CPT-07). Le message est en français, pour l'agence, sans clé
 * ni trace technique (EX-CPT-019).
 */
public class AccountingRejection extends RuntimeException {

    private final String code;

    public AccountingRejection(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
