package com.example.backend.accounting;

import static com.example.backend.accounting.FeeRequestService.bad;
import static com.example.backend.accounting.FeeRequestService.conflict;

import com.example.backend.accounting.AccountingReviewDtos.FindingView;
import com.example.backend.accounting.AccountingReviewDtos.OperationView;
import com.example.backend.accounting.AccountingReviewDtos.PaymentView;
import com.example.backend.accounting.AccountingReviewDtos.ReviewView;
import com.example.backend.accounting.AccountingSyncLog.Outcome;
import com.example.backend.accounting.connector.AccountingConnector;
import com.example.backend.accounting.connector.AccountingDocuments.RemoteInvoice;
import com.example.backend.accounting.connector.AccountingRejection;
import com.example.backend.accounting.connector.AccountingUnavailable;
import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/**
 * Revue comptable (EX-CPT-016) : relancer, lier à un document existant du logiciel, marquer comme
 * traité dans le logiciel ou annuler une opération jamais émise ; écarts du contrôle et règlements
 * au-delà du reste dû. Chaque action est écrite au journal des échanges.
 */
@Service
public class AccountingReviewService {

    private static final Set<OutboxStatus> TO_HANDLE =
            Set.of(OutboxStatus.MANUAL_REVIEW, OutboxStatus.FAILED);

    private final AccountingOutboxRepository outbox;
    private final AccountingConnectionRepository accounting;
    private final AccountingExternalRefRepository refs;
    private final AccountingSyncLogRepository syncLog;
    private final AccountingReconFindingRepository findings;
    private final FeeInvoiceRequestRepository requests;
    private final FeePaymentRepository payments;
    private final BillingPartyRepository parties;
    private final IntegrationConnectionRepository connections;
    private final AccountingOutboxWorker worker;
    private final FeeRequestService feeRequests;
    private final AccountingOutboxService outboxService;
    private final Map<IntegrationProvider, AccountingConnector> connectors =
            new EnumMap<>(IntegrationProvider.class);

    public AccountingReviewService(
            AccountingOutboxRepository outbox,
            AccountingConnectionRepository accounting,
            AccountingExternalRefRepository refs,
            AccountingSyncLogRepository syncLog,
            AccountingReconFindingRepository findings,
            FeeInvoiceRequestRepository requests,
            FeePaymentRepository payments,
            BillingPartyRepository parties,
            IntegrationConnectionRepository connections,
            AccountingOutboxWorker worker,
            FeeRequestService feeRequests,
            AccountingOutboxService outboxService,
            List<AccountingConnector> connectorList) {
        this.outbox = outbox;
        this.accounting = accounting;
        this.refs = refs;
        this.syncLog = syncLog;
        this.findings = findings;
        this.requests = requests;
        this.payments = payments;
        this.parties = parties;
        this.connections = connections;
        this.worker = worker;
        this.feeRequests = feeRequests;
        this.outboxService = outboxService;
        connectorList.forEach(c -> connectors.put(c.provider(), c));
    }

    @Transactional(readOnly = true)
    public ReviewView list() {
        AccessPolicy.requireCanHandleAccountingReview();
        String orgId = requireOrg();
        List<OperationView> ops = new ArrayList<>();
        for (AccountingOutbox op : outbox.findByOrgIdAndStatusInOrderByIdAsc(orgId, TO_HANDLE)) {
            ops.add(view(op));
        }
        List<FindingView> open = new ArrayList<>();
        for (AccountingReconFinding f :
                findings.findByOrgIdAndResolvedAtIsNullOrderByIdAsc(orgId)) {
            FeeInvoiceRequest r = requests.findById(f.getRequestId()).orElse(null);
            open.add(
                    new FindingView(
                            f.getId(),
                            f.getKind(),
                            f.getRequestId(),
                            r == null ? null : r.getDossierId(),
                            r == null ? "Facture" : r.title(),
                            f.getAtlasValue(),
                            f.getRemoteValue(),
                            f.getMessage(),
                            f.getDetectedAt()));
        }
        List<PaymentView> extra = new ArrayList<>();
        for (FeePayment p :
                payments.findByOrgIdAndStatusOrderByIdAsc(orgId, PaymentStatus.REVIEW)) {
            FeeInvoiceRequest r = requests.findById(p.getRequestId()).orElse(null);
            extra.add(
                    new PaymentView(
                            p.getId(),
                            p.getRequestId(),
                            p.getDossierId(),
                            r == null ? "Facture" : r.title(),
                            p.getMethod(),
                            p.getAmountCents(),
                            p.getPaidOn()));
        }
        return new ReviewView(ops, open, extra, ops.size() + open.size() + extra.size());
    }

    /** Relance : nouvel essai tout de suite, compteur remis à zéro. */
    @Transactional
    public OperationView retry(Long id) {
        AccessPolicy.requireCanHandleAccountingReview();
        AccountingOutbox op = requireToHandle(id);
        if (connectionOf(op).isReplaced()) {
            return resend(op);
        }
        LocalDateTime now = LocalDateTime.now();
        if (op.getDependsOnId() != null) {
            // Client annulé quand le logiciel a été remplacé : la facture l'attendrait sans fin.
            outbox.findById(op.getDependsOnId())
                    .filter(d -> d.getOperation() == OutboxOperation.PARTNER)
                    .filter(d -> d.getStatus() == OutboxStatus.CANCELLED)
                    .ifPresent(d -> d.requeue(null, now));
        }
        op.restart(now);
        if (op.getOperation() == OutboxOperation.INVOICE
                || op.getOperation() == OutboxOperation.CREDIT_NOTE) {
            requests.findById(op.getSubjectId()).ifPresent(FeeInvoiceRequest::backToReady);
        }
        trace(op, Outcome.RETRIED, "Relancé depuis la revue.");
        sendAfterCommit(op.getConnectionId());
        return view(op);
    }

    /** Facture jamais émise par le logiciel remplacé : elle repart, client compris, au nouveau. */
    private OperationView resend(AccountingOutbox op) {
        if (op.getOperation() != OutboxOperation.INVOICE) {
            throw conflict(
                    "ACCOUNTING_SOFTWARE_REPLACED: cet envoi concerne une facture restée dans"
                            + " l'ancien logiciel ; faites-le là-bas, puis marquez-le traité.");
        }
        FeeInvoiceRequest r = requireRequest(op);
        feeRequests.requireSendable(r);
        op.cancel();
        r.backToReady();
        trace(op, Outcome.RETRIED, "Renvoyée au nouveau logiciel comptable.");
        outboxService.enqueueDocument(r, null);
        return view(op);
    }

    /**
     * Lie à un document déjà présent dans le logiciel : pour une facture ou un avoir, il doit y
     * être validé, avec les totaux d'Atlas au centime ; Atlas reprend son numéro légal.
     */
    @Transactional
    public OperationView link(Long id, Long remoteId) {
        AccessPolicy.requireCanHandleAccountingReview();
        if (remoteId == null || remoteId <= 0) {
            throw bad("REMOTE_ID_REQUIRED: identifiant du document dans le logiciel attendu.");
        }
        AccountingOutbox op = requireToHandle(id);
        AccountingConnection a = connectionOf(op);
        if (a.isReplaced()) {
            throw conflict(
                    "ACCOUNTING_SOFTWARE_REPLACED: l'ancien logiciel n'est plus relié ; marquez"
                            + " l'envoi traité avec le numéro qu'il y porte.");
        }
        LocalDateTime now = LocalDateTime.now();
        String ref;
        switch (op.getOperation()) {
            case INVOICE, CREDIT_NOTE -> {
                FeeInvoiceRequest r = requireRequest(op);
                RemoteInvoice remote = readRemote(a, remoteId);
                if (!remote.posted() || remote.number() == null) {
                    throw conflict(
                            "REMOTE_NOT_POSTED: ce document n'est pas validé dans le logiciel.");
                }
                if (remote.untaxedCents() != r.getTotalHtCents()
                        || remote.taxCents() != r.getTotalTvaCents()
                        || remote.totalCents() != r.getTotalTtcCents()) {
                    throw conflict(
                            "ACCOUNTING_TOTALS_MISMATCH: les totaux de ce document ("
                                    + FeeAmounts.format(remote.totalCents())
                                    + " TTC) ne sont pas ceux d'Atlas ("
                                    + FeeAmounts.format(r.getTotalTtcCents())
                                    + " TTC).");
                }
                r.markIssued(remote.number(), now);
                ref = r.atlasRef();
            }
            case PARTNER -> ref = "AT-" + op.getOrgId() + "-P" + op.getSubjectId();
            case PAYMENT -> ref = "AT-" + op.getOrgId() + "-R" + op.getSubjectId();
            default -> throw conflict("LINK_NOT_POSSIBLE: rien à lier pour cette opération.");
        }
        saveRef(a, op, ref, remoteId);
        op.synced(now);
        trace(op, Outcome.LINKED, "Lié au document " + remoteId + " du logiciel.");
        sendAfterCommit(op.getConnectionId());
        return view(op);
    }

    /**
     * Traité directement dans le logiciel : pour une facture ou un avoir, le numéro légal qu'il y
     * porte est obligatoire.
     */
    @Transactional
    public OperationView handled(Long id, String legalNumber, String note) {
        AccessPolicy.requireCanHandleAccountingReview();
        AccountingOutbox op = requireToHandle(id);
        if (op.getOperation() == OutboxOperation.INVOICE
                || op.getOperation() == OutboxOperation.CREDIT_NOTE) {
            if (legalNumber == null || legalNumber.isBlank()) {
                throw bad(
                        "LEGAL_NUMBER_REQUIRED: indiquez le numéro que le logiciel a donné au"
                                + " document.");
            }
            requireRequest(op).markIssued(legalNumber.trim(), LocalDateTime.now());
        }
        op.synced(LocalDateTime.now());
        trace(
                op,
                Outcome.HANDLED,
                "Traité dans le logiciel"
                        + (note == null || note.isBlank() ? "." : " : " + note.trim()));
        sendAfterCommit(op.getConnectionId());
        return view(op);
    }

    /** Annule une opération jamais émise : la demande est abandonnée, rien ne part. */
    @Transactional
    public OperationView cancel(Long id, String reason) {
        AccessPolicy.requireCanHandleAccountingReview();
        if (reason == null || reason.isBlank()) {
            throw bad("REASON_REQUIRED: indiquez le motif de l'annulation.");
        }
        AccountingOutbox op = requireToHandle(id);
        if (op.getOperation() == OutboxOperation.PARTNER) {
            throw conflict(
                    "CANCEL_NOT_POSSIBLE: un client n'est pas annulé ; annulez la facture qui"
                            + " l'attend ou relancez-le.");
        }
        if (op.getOperation() == OutboxOperation.INVOICE
                || op.getOperation() == OutboxOperation.CREDIT_NOTE) {
            requireRequest(op).cancel(reason.trim(), LocalDateTime.now());
        }
        op.cancel();
        trace(op, Outcome.CANCELLED, "Annulé : " + reason.trim());
        return view(op);
    }

    @Transactional
    public void resolveFinding(Long id, String note) {
        AccessPolicy.requireCanHandleAccountingReview();
        if (note == null || note.isBlank()) {
            throw bad("NOTE_REQUIRED: indiquez ce qui a été fait.");
        }
        AccountingReconFinding f =
                findings.findById(id)
                        .filter(AccountingReconFinding::open)
                        .orElseThrow(() -> notFound("Écart introuvable ou déjà traité."));
        f.resolve(CurrentUser.id().orElse(null), note.trim(), LocalDateTime.now());
    }

    // ---- Outils ----

    private OperationView view(AccountingOutbox op) {
        Long requestId = null;
        Long dossierId = null;
        String subject;
        switch (op.getOperation()) {
            case INVOICE, CREDIT_NOTE -> {
                FeeInvoiceRequest r = requests.findById(op.getSubjectId()).orElse(null);
                requestId = op.getSubjectId();
                dossierId = r == null ? null : r.getDossierId();
                subject = r == null ? "Demande " + op.getSubjectId() : r.title();
            }
            case PAYMENT, PAYMENT_CANCEL -> {
                FeePayment p = payments.findById(op.getSubjectId()).orElse(null);
                requestId = p == null ? null : p.getRequestId();
                dossierId = p == null ? null : p.getDossierId();
                subject =
                        p == null
                                ? "Règlement"
                                : "Règlement de " + FeeAmounts.format(p.getAmountCents());
            }
            default ->
                    subject =
                            parties.findById(op.getSubjectId())
                                    .map(BillingParty::getLegalName)
                                    .orElse("Client facturé");
        }
        return new OperationView(
                op.getId(),
                op.getOperation(),
                op.getStatus(),
                subject,
                requestId,
                dossierId,
                op.getLastErrorCode(),
                op.getLastErrorMessage(),
                op.getAttempts(),
                op.getUpdatedAt(),
                TO_HANDLE.contains(op.getStatus()) ? actions(op) : List.of());
    }

    private List<String> actions(AccountingOutbox op) {
        if (connectionOf(op).isReplaced()) {
            return op.getOperation() == OutboxOperation.INVOICE
                    ? List.of("RETRY", "HANDLED", "CANCEL")
                    : List.of("HANDLED", "CANCEL");
        }
        return switch (op.getOperation()) {
            case PARTNER -> List.of("RETRY", "LINK", "HANDLED");
            case INVOICE, CREDIT_NOTE, PAYMENT -> List.of("RETRY", "LINK", "HANDLED", "CANCEL");
            case PAYMENT_CANCEL -> List.of("RETRY", "HANDLED", "CANCEL");
        };
    }

    private AccountingOutbox requireToHandle(Long id) {
        AccountingOutbox op =
                outbox.findById(id).orElseThrow(() -> notFound("Opération introuvable."));
        if (!TO_HANDLE.contains(op.getStatus())) {
            throw conflict("OPERATION_NOT_IN_REVIEW: cette opération n'attend aucune action.");
        }
        return op;
    }

    private FeeInvoiceRequest requireRequest(AccountingOutbox op) {
        return requests.findById(op.getSubjectId())
                .orElseThrow(() -> notFound("Demande de facture introuvable."));
    }

    private AccountingConnection connectionOf(AccountingOutbox op) {
        return accounting
                .findById(op.getConnectionId())
                .orElseThrow(() -> notFound("Logiciel comptable introuvable."));
    }

    private RemoteInvoice readRemote(AccountingConnection a, long remoteId) {
        IntegrationConnection link =
                connections.findById(a.getIntegrationConnectionId()).orElse(null);
        if (link == null || link.getStatus() != ConnectionStatus.CONNECTEE) {
            throw conflict("ACCOUNTING_NOT_CONNECTED: reliez d'abord le logiciel comptable.");
        }
        try {
            return connectors
                    .get(a.getProvider())
                    .readInvoice(a.endpoint(link.getAccessToken()), remoteId);
        } catch (AccountingRejection e) {
            throw bad(e.code() + ": " + e.getMessage());
        } catch (AccountingUnavailable e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "ACCOUNTING_UNAVAILABLE: " + e.getMessage());
        }
    }

    private void saveRef(AccountingConnection a, AccountingOutbox op, String ref, long remoteId) {
        OutboxOperation type =
                op.getOperation() == OutboxOperation.CREDIT_NOTE
                        ? OutboxOperation.CREDIT_NOTE
                        : op.getOperation();
        Optional<AccountingExternalRef> existing =
                refs.findByConnectionIdAndObjectTypeAndObjectId(a.getId(), type, op.getSubjectId());
        if (existing.isEmpty()) {
            refs.save(
                    new AccountingExternalRef(
                            a.getOrgId(), a.getId(), type, op.getSubjectId(), ref, remoteId));
        }
    }

    private void trace(AccountingOutbox op, Outcome outcome, String message) {
        String by = CurrentUser.id().orElse("?");
        syncLog.save(new AccountingSyncLog(op, outcome, message + " (" + by + ")"));
    }

    /** Ce qui attendait l'opération repart après le commit. */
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
                        } catch (RuntimeException ignored) {
                            // La tâche planifiée reprendra.
                        }
                    }
                });
    }

    private static String requireOrg() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Agence requise.");
        }
        return orgId;
    }

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
