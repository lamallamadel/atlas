package com.example.backend.accounting.connector;

import com.example.backend.accounting.connector.AccountingDocuments.InvoiceDraft;
import com.example.backend.accounting.connector.AccountingDocuments.MoveKind;
import com.example.backend.accounting.connector.AccountingDocuments.PartnerDraft;
import com.example.backend.accounting.connector.AccountingDocuments.PaymentDraft;
import com.example.backend.accounting.connector.AccountingDocuments.RemoteInvoice;
import com.example.backend.accounting.connector.AccountingDocuments.RemotePayment;
import com.example.backend.integrations.connections.IntegrationProvider;
import java.util.Optional;

/**
 * Port vers le logiciel comptable d'une agence (SF-25). Odoo d'abord ; Hisab s'ajoutera par une
 * autre implémentation sans toucher aux demandes ni aux règlements (EX-CPT-022).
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

    // ---- Envois (lot 2.3). Chercher par référence Atlas avant de créer (R-CPT-04). ----

    Optional<Long> findPartner(AccountingEndpoint e, String atlasRef);

    long createPartner(AccountingEndpoint e, PartnerDraft partner);

    Optional<RemoteInvoice> findInvoice(AccountingEndpoint e, String atlasRef, MoveKind kind);

    /** Crée la facture ou l'avoir en brouillon. */
    long createInvoice(AccountingEndpoint e, InvoiceDraft invoice);

    RemoteInvoice readInvoice(AccountingEndpoint e, long remoteId);

    /** Valide le brouillon : le logiciel lui donne son numéro légal. */
    RemoteInvoice postInvoice(AccountingEndpoint e, long remoteId);

    Optional<RemotePayment> findPayment(AccountingEndpoint e, String atlasRef);

    /** Enregistre le règlement et le lettre avec la facture. */
    long registerPayment(AccountingEndpoint e, PaymentDraft payment);

    void cancelPayment(AccountingEndpoint e, long remoteId);
}
