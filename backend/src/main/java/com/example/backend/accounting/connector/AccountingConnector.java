package com.example.backend.accounting.connector;

import com.example.backend.integrations.connections.IntegrationProvider;

/**
 * Port vers le logiciel comptable d'une agence (SF-25). Odoo d'abord ; Hisab s'ajoutera par une
 * autre implémentation sans toucher aux demandes ni aux règlements (EX-CPT-022). Les envois de
 * documents viendront au lot 2.3.
 *
 * <p>Erreurs : {@link AccountingRejection} pour un refus définitif, {@link AccountingUnavailable}
 * pour une panne passagère.
 */
public interface AccountingConnector {

    IntegrationProvider provider();

    /** Vérifie l'adresse, la clé, la version et la société, et choisit le transport. */
    AccountingProbe check(AccountingEndpoint endpoint);

    /** Lit taxes, journaux, articles et dates de clôture (après {@link #check}). */
    AccountingSetup readSetup(AccountingEndpoint endpoint);
}
