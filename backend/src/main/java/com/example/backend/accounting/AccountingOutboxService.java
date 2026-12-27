package com.example.backend.accounting;

import java.time.LocalDateTime;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/**
 * Met en file ce qui part vers le logiciel comptable (SF-25, lot 2.3) : client facturé, facture,
 * avoir, règlement, annulation d'un règlement. Chaque opération attend celle dont elle dépend
 * (R-CPT-05) ; l'envoi commence après le commit, puis la tâche planifiée reprend ce qui reste.
 */
@Service
public class AccountingOutboxService {

    private static final Logger log = LoggerFactory.getLogger(AccountingOutboxService.class);

    private final AccountingOutboxRepository outbox;
    private final AccountingConnectionRepository accounting;
    private final AccountingOutboxWorker worker;

    public AccountingOutboxService(
            AccountingOutboxRepository outbox,
            AccountingConnectionRepository accounting,
            AccountingOutboxWorker worker) {
        this.outbox = outbox;
        this.accounting = accounting;
        this.worker = worker;
    }

    /** Facture ou avoir validé : client d'abord, puis le document. */
    public void enqueueDocument(FeeInvoiceRequest r, FeeInvoiceRequest origin) {
        AccountingConnection a = requireConnection(r.getOrgId());
        LocalDateTime now = LocalDateTime.now();
        AccountingOutbox partner =
                existingOrNew(
                        a,
                        OutboxOperation.PARTNER,
                        r.getBillingParty().getId(),
                        null,
                        now);
        Long dependsOn = partner.getId();
        if (origin != null) {
            dependsOn =
                    outbox.findByConnectionIdAndIdempotencyKey(
                                    a.getId(),
                                    AccountingOutbox.key(OutboxOperation.INVOICE, origin.getId()))
                            .map(AccountingOutbox::getId)
                            .orElse(dependsOn);
        }
        OutboxOperation op =
                r.getKind() == FeeDocumentKind.CREDIT_NOTE
                        ? OutboxOperation.CREDIT_NOTE
                        : OutboxOperation.INVOICE;
        existingOrNew(a, op, r.getId(), dependsOn, now);
        sendAfterCommit(a.getId());
    }

    /** Règlement compté : après la facture. */
    public void enqueuePayment(FeePayment p) {
        Optional<AccountingConnection> linked = accounting.findByOrgId(p.getOrgId());
        if (linked.isEmpty()) {
            // Facture émise sans logiciel d'agence (reprise, tests) : rien à envoyer.
            log.warn("Règlement {} non envoyé : aucun logiciel comptable relié.", p.getId());
            return;
        }
        AccountingConnection a = linked.get();
        Long invoiceOp =
                outbox.findByConnectionIdAndIdempotencyKey(
                                a.getId(),
                                AccountingOutbox.key(OutboxOperation.INVOICE, p.getRequestId()))
                        .map(AccountingOutbox::getId)
                        .orElse(null);
        existingOrNew(a, OutboxOperation.PAYMENT, p.getId(), invoiceOp, LocalDateTime.now());
        sendAfterCommit(a.getId());
    }

    /**
     * Règlement annulé : s'il n'est pas encore parti, il ne part plus ; s'il est dans le logiciel,
     * son annulation y part à son tour.
     */
    public void cancelPayment(FeePayment p) {
        Optional<AccountingConnection> a = accounting.findByOrgId(p.getOrgId());
        if (a.isEmpty()) {
            return;
        }
        Optional<AccountingOutbox> sent =
                outbox.findByConnectionIdAndIdempotencyKey(
                        a.get().getId(), AccountingOutbox.key(OutboxOperation.PAYMENT, p.getId()));
        if (sent.isEmpty()) {
            return;
        }
        AccountingOutbox payment = sent.get();
        if (payment.getStatus() != OutboxStatus.SYNCED) {
            payment.cancel();
            outbox.save(payment);
            return;
        }
        existingOrNew(
                a.get(),
                OutboxOperation.PAYMENT_CANCEL,
                p.getId(),
                payment.getId(),
                LocalDateTime.now());
        sendAfterCommit(a.get().getId());
    }

    /**
     * Nom du logiciel remplacé qui tient ce document émis, vide si c'est le logiciel actif (ou
     * aucun) : là, le document ne se règle ni ne se crédite plus depuis Atlas.
     */
    public Optional<String> replacedSoftware(FeeInvoiceRequest r) {
        if (r.getId() == null || !r.getStatus().issued()) {
            return Optional.empty();
        }
        OutboxOperation op =
                r.getKind() == FeeDocumentKind.CREDIT_NOTE
                        ? OutboxOperation.CREDIT_NOTE
                        : OutboxOperation.INVOICE;
        return outbox.findBySubjectIdAndOperation(r.getId(), op).stream()
                .filter(o -> o.getStatus() != OutboxStatus.CANCELLED)
                .max(java.util.Comparator.comparing(AccountingOutbox::getId))
                .flatMap(o -> accounting.findById(o.getConnectionId()))
                .filter(AccountingConnection::isReplaced)
                .map(AccountingConnection::label);
    }

    private AccountingOutbox existingOrNew(
            AccountingConnection a,
            OutboxOperation op,
            Long subjectId,
            Long dependsOn,
            LocalDateTime now) {
        return outbox.findByConnectionIdAndIdempotencyKey(
                        a.getId(), AccountingOutbox.key(op, subjectId))
                .map(
                        o -> {
                            if (o.getStatus() == OutboxStatus.CANCELLED) {
                                o.requeue(dependsOn, now);
                            }
                            return o;
                        })
                .orElseGet(
                        () ->
                                outbox.save(
                                        new AccountingOutbox(
                                                a.getOrgId(),
                                                a.getId(),
                                                op,
                                                subjectId,
                                                dependsOn,
                                                now)));
    }

    private AccountingConnection requireConnection(String orgId) {
        return accounting
                .findByOrgId(orgId)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "ACCOUNTING_NOT_CONNECTED: reliez d'abord le logiciel"
                                                + " comptable de l'agence."));
    }

    /** Envoi tenté juste après le commit ; en cas d'échec, la tâche planifiée reprendra. */
    private void sendAfterCommit(Long connectionId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            worker.drain(connectionId);
                        } catch (RuntimeException e) {
                            log.warn(
                                    "Envoi comptable reporté (connexion {}) : {}",
                                    connectionId,
                                    e.getClass().getSimpleName());
                        }
                    }
                });
    }
}
