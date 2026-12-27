package com.example.backend.accounting;

import com.example.backend.accounting.AccountingSyncLog.Outcome;
import com.example.backend.accounting.connector.AccountingConnector;
import com.example.backend.accounting.connector.AccountingDocuments.InvoiceDraft;
import com.example.backend.accounting.connector.AccountingDocuments.LineDraft;
import com.example.backend.accounting.connector.AccountingDocuments.MoveKind;
import com.example.backend.accounting.connector.AccountingDocuments.PartnerDraft;
import com.example.backend.accounting.connector.AccountingDocuments.PaymentDraft;
import com.example.backend.accounting.connector.AccountingDocuments.RemoteInvoice;
import com.example.backend.accounting.connector.AccountingDocuments.RemotePayment;
import com.example.backend.accounting.connector.AccountingEndpoint;
import com.example.backend.accounting.connector.AccountingRejection;
import com.example.backend.accounting.connector.AccountingUnavailable;
import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationEvent;
import com.example.backend.integrations.connections.IntegrationEventRepository;
import com.example.backend.integrations.connections.IntegrationEventType;
import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.security.AgencyRole;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Envoie la file comptable (SF-25, lot 2.3). Une opération par transaction, sous le verrou de ligne
 * de la connexion : deux envois simultanés pour une même agence s'attendent (R-CPT-05). Avant toute
 * création, la référence Atlas est cherchée dans le logiciel : une réponse perdue ne crée pas de
 * doublon (R-CPT-04, CA-CPT-001). Une facture n'est validée dans le logiciel que si ses totaux sont
 * ceux d'Atlas au centime (R-CPT-09). Un refus métier part en revue sans nouvel essai (R-CPT-07),
 * une panne est réessayée selon {@link AccountingOutbox#DELAYS} (R-CPT-06).
 */
@Component
public class AccountingOutboxWorker {

    private static final Logger log = LoggerFactory.getLogger(AccountingOutboxWorker.class);

    /** Opérations envoyées au plus par connexion et par passage. */
    static final int BATCH = 50;

    /** Sixième échec : plus de deux heures sans réponse (30 s + 2 + 10 + 30 min + 2 h). */
    static final int UNREACHABLE_ALERT_ATTEMPT = 6;

    static final java.util.Set<String> ALERTED_ROLES =
            java.util.Set.of(AgencyRole.ADMIN.name(), AgencyRole.ACCOUNTANT.name());

    public static final String REVIEW_PATH = "/pro/comptabilite?onglet=traiter";

    private final AccountingConnectionRepository accounting;
    private final AccountingOutboxRepository outbox;
    private final AccountingExternalRefRepository refs;
    private final AccountingSyncLogRepository syncLog;
    private final AccountingTaxMappingRepository taxMappings;
    private final AccountingJournalMappingRepository journalMappings;
    private final AccountingFeeMappingRepository feeMappings;
    private final FeeInvoiceRequestRepository requests;
    private final FeePaymentRepository payments;
    private final BillingPartyRepository parties;
    private final IntegrationConnectionRepository connections;
    private final IntegrationEventRepository integrationEvents;
    private final ApplicationEventPublisher events;
    private final Map<IntegrationProvider, AccountingConnector> connectors =
            new EnumMap<>(IntegrationProvider.class);
    private final TransactionTemplate tx;

    public AccountingOutboxWorker(
            AccountingConnectionRepository accounting,
            AccountingOutboxRepository outbox,
            AccountingExternalRefRepository refs,
            AccountingSyncLogRepository syncLog,
            AccountingTaxMappingRepository taxMappings,
            AccountingJournalMappingRepository journalMappings,
            AccountingFeeMappingRepository feeMappings,
            FeeInvoiceRequestRepository requests,
            FeePaymentRepository payments,
            BillingPartyRepository parties,
            IntegrationConnectionRepository connections,
            IntegrationEventRepository integrationEvents,
            ApplicationEventPublisher events,
            List<AccountingConnector> connectorList,
            PlatformTransactionManager transactions) {
        this.accounting = accounting;
        this.outbox = outbox;
        this.refs = refs;
        this.syncLog = syncLog;
        this.taxMappings = taxMappings;
        this.journalMappings = journalMappings;
        this.feeMappings = feeMappings;
        this.requests = requests;
        this.payments = payments;
        this.parties = parties;
        this.connections = connections;
        this.integrationEvents = integrationEvents;
        this.events = events;
        connectorList.forEach(c -> connectors.put(c.provider(), c));
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Motif de revue des envois restés dans un logiciel remplacé. */
    static final String REPLACED = "ACCOUNTING_SOFTWARE_REPLACED";

    /** Toutes les connexions qui ont une opération à tenter. */
    @Scheduled(
            fixedDelayString = "${atlas.accounting.outbox-delay-ms:30000}",
            initialDelayString = "${atlas.accounting.outbox-initial-delay-ms:60000}")
    public void run() {
        for (Long connectionId : outbox.connectionsDue(LocalDateTime.now())) {
            try {
                drain(connectionId);
            } catch (RuntimeException e) {
                log.warn(
                        "File comptable interrompue (connexion {}) : {}",
                        connectionId,
                        e.getClass().getSimpleName());
            }
        }
    }

    /** Efface le contenu des échanges de plus de 24 mois ; les lignes restent (EX-CPT-019). */
    @Scheduled(cron = "${atlas.accounting.sync-log-purge-cron:0 30 3 * * *}")
    public int purgeOldMessages() {
        LocalDateTime now = LocalDateTime.now();
        Integer n = tx.execute(s -> syncLog.purgeBefore(now.minusMonths(24), now));
        return n == null ? 0 : n;
    }

    /** Envoie ce qui est dû pour une connexion ; rend le nombre d'opérations traitées. */
    public int drain(Long connectionId) {
        int done = 0;
        while (done < BATCH && Boolean.TRUE.equals(tx.execute(s -> step(connectionId)))) {
            done++;
        }
        return done;
    }

    /** Une opération, sous le verrou de la connexion ; {@code false} s'il n'y a rien à faire. */
    private boolean step(Long connectionId) {
        AccountingConnection a = accounting.lock(connectionId).orElse(null);
        if (a == null) {
            return false;
        }
        if (a.isReplaced()) {
            leaveToReview(a);
            return false;
        }
        IntegrationConnection link =
                connections.findById(a.getIntegrationConnectionId()).orElse(null);
        LocalDateTime now = LocalDateTime.now();
        if (link == null
                || link.getStatus() != ConnectionStatus.CONNECTEE
                || a.keyExpired(now.toLocalDate())) {
            // Logiciel délié, à reconnecter ou clé échue : les opérations attendent, sans essai
            // perdu.
            return false;
        }
        AccountingOutbox op = null;
        for (AccountingOutbox candidate : outbox.due(connectionId, now)) {
            if (ready(candidate)) {
                op = candidate;
                break;
            }
        }
        if (op == null) {
            return false;
        }
        if (!op.getOrgId().equals(a.getOrgId())) {
            op.review("ACCOUNTING_ORG_MISMATCH", "Opération d'une autre agence : non envoyée.");
            record(op, Outcome.REVIEW, op.getLastErrorMessage());
            return true;
        }
        AccountingConnector connector = connectors.get(a.getProvider());
        AccountingEndpoint endpoint = a.endpoint(link.getAccessToken());
        try {
            send(op, a, connector, endpoint, now);
        } catch (AccountingRejection e) {
            if ("ACCOUNTING_KEY_REFUSED".equals(e.code())) {
                link.moveTo(ConnectionStatus.A_RECONNECTER, now);
                link = connections.save(link);
                integrationEvents.save(
                        IntegrationEvent.of(
                                link, IntegrationEventType.RECONNECT_REQUIRED, e.code()));
                record(op, Outcome.RETRY, e.getMessage());
                return false;
            }
            op.review(e.code(), e.getMessage());
            documentToReview(op);
            record(op, Outcome.REVIEW, e.code() + " : " + e.getMessage());
            alert(op, "Envoi comptable à traiter", e.getMessage());
        } catch (AccountingUnavailable e) {
            failed(op, e.getMessage(), e.retryAfter(), now);
        } catch (RuntimeException e) {
            log.warn(
                    "Envoi comptable {} {} : erreur inattendue {}",
                    op.getOperation(),
                    op.getSubjectId(),
                    e.getClass().getSimpleName());
            failed(op, "Erreur inattendue lors de l'envoi.", null, now);
        }
        return true;
    }

    /**
     * Logiciel remplacé : rien n'y part plus. Ce qui n'était pas parti attend une décision en
     * revue ; Atlas ne le renvoie pas seul au nouveau, l'ancien l'a peut-être déjà reçu.
     */
    private void leaveToReview(AccountingConnection a) {
        AccountingOutbox first = null;
        int left = 0;
        for (AccountingOutbox op :
                outbox.findByConnectionIdAndStatusInOrderByIdAsc(
                        a.getId(),
                        List.of(
                                OutboxStatus.PENDING,
                                OutboxStatus.FAILED,
                                OutboxStatus.MANUAL_REVIEW))) {
            if (op.getOperation() == OutboxOperation.PARTNER) {
                op.cancel(); // le client sera recréé avec la facture, dans le nouveau logiciel
                continue;
            }
            if (REPLACED.equals(op.getLastErrorCode())
                    && op.getStatus() == OutboxStatus.MANUAL_REVIEW) {
                continue;
            }
            op.review(REPLACED, replacedMessage(a, op));
            documentToReview(op);
            record(op, Outcome.REVIEW, op.getLastErrorMessage());
            first = first == null ? op : first;
            left++;
        }
        if (first != null) {
            events.publishEvent(
                    AgencyAlert.forRoles(
                            a.getOrgId(),
                            ALERTED_ROLES,
                            "Logiciel comptable remplacé",
                            left
                                    + (left == 1 ? " envoi n'était" : " envois n'étaient")
                                    + " pas parti : à traiter dans Atlas.",
                            REVIEW_PATH));
        }
    }

    private String replacedMessage(AccountingConnection a, AccountingOutbox op) {
        return switch (op.getOperation()) {
            case PAYMENT ->
                    "Logiciel remplacé avant l'envoi : saisissez ce règlement dans l'ancien"
                            + " logiciel, puis marquez-le traité.";
            case PAYMENT_CANCEL ->
                    "Logiciel remplacé avant l'envoi : annulez ce règlement dans l'ancien"
                            + " logiciel, puis marquez-le traité.";
            case CREDIT_NOTE ->
                    "Logiciel remplacé avant l'envoi : faites cet avoir dans l'ancien logiciel,"
                            + " puis marquez-le traité avec son numéro.";
            default ->
                    maybeReceived(a, op)
                            ? "Logiciel remplacé pendant l'envoi : vérifiez que l'ancien n'a pas"
                                    + " déjà cette facture, puis relancez-la vers le nouveau."
                            : "Logiciel remplacé avant l'envoi : relancez cette facture pour"
                                    + " l'envoyer au nouveau logiciel.";
        };
    }

    /** Un envoi a été tenté : la facture est peut-être dans l'ancien logiciel. */
    private boolean maybeReceived(AccountingConnection a, AccountingOutbox op) {
        return op.getAttempts() > 0
                || op.getLastErrorCode() != null
                || refs.findByConnectionIdAndObjectTypeAndObjectId(
                                a.getId(), op.getOperation(), op.getSubjectId())
                        .isPresent()
                || requests.findById(op.getSubjectId())
                        .map(r -> r.getStatus() == FeeRequestStatus.ISSUING)
                        .orElse(false);
    }

    private boolean ready(AccountingOutbox op) {
        if (op.getDependsOnId() == null) {
            return true;
        }
        return outbox.findById(op.getDependsOnId())
                .map(d -> d.getStatus() == OutboxStatus.SYNCED)
                .orElse(true);
    }

    private void failed(
            AccountingOutbox op, String message, java.time.Duration wait, LocalDateTime now) {
        op.retryLater(message, wait, now);
        if (op.getStatus() == OutboxStatus.FAILED) {
            documentToReview(op);
            record(op, Outcome.FAILED, message);
            alert(op, "Envoi comptable en échec", "Huit essais sans réponse : " + message);
        } else {
            record(op, Outcome.RETRY, message);
            if (op.getAttempts() == UNREACHABLE_ALERT_ATTEMPT) {
                alert(
                        op,
                        "Logiciel comptable injoignable",
                        "Le logiciel ne répond plus depuis plus de deux heures ; Atlas"
                                + " réessaie seul.");
            }
        }
    }

    private void send(
            AccountingOutbox op,
            AccountingConnection a,
            AccountingConnector c,
            AccountingEndpoint e,
            LocalDateTime now) {
        switch (op.getOperation()) {
            case PARTNER -> sendPartner(op, a, c, e);
            case INVOICE, CREDIT_NOTE -> sendDocument(op, a, c, e, now);
            case PAYMENT -> sendPayment(op, a, c, e);
            case PAYMENT_CANCEL -> sendPaymentCancel(op, a, c, e);
        }
        if (op.getStatus() == OutboxStatus.PENDING) {
            op.synced(now);
            record(op, Outcome.SYNCED, "Envoyé au logiciel comptable.");
        }
    }

    // ---- Client facturé ----

    private void sendPartner(
            AccountingOutbox op,
            AccountingConnection a,
            AccountingConnector c,
            AccountingEndpoint e) {
        BillingParty p = parties.findById(op.getSubjectId()).orElseThrow(() -> gone("client"));
        requireSameOrg(p.getOrgId(), op);
        String ref = "AT-" + op.getOrgId() + "-P" + p.getId();
        long remote =
                c.findPartner(e, ref)
                        .orElseGet(
                                () ->
                                        c.createPartner(
                                                e,
                                                new PartnerDraft(
                                                        ref,
                                                        p.getLegalName(),
                                                        p.getKind() == BillingPartyKind.COMPANY,
                                                        p.getIce(),
                                                        p.getTaxId(),
                                                        p.getRcNumber(),
                                                        p.getAddressLine(),
                                                        p.getCity(),
                                                        p.getEmail(),
                                                        p.getPhone())));
        remember(a, OutboxOperation.PARTNER, p.getId(), ref, remote);
    }

    // ---- Facture et avoir ----

    private void sendDocument(
            AccountingOutbox op,
            AccountingConnection a,
            AccountingConnector c,
            AccountingEndpoint e,
            LocalDateTime now) {
        FeeInvoiceRequest r =
                requests.findById(op.getSubjectId()).orElseThrow(() -> gone("demande"));
        requireSameOrg(r.getOrgId(), op);
        if (r.getStatus() == FeeRequestStatus.CANCELLED) {
            op.cancel();
            record(op, Outcome.REVIEW, "Demande annulée avant l'envoi : rien n'est parti.");
            return;
        }
        if (r.getStatus().issued()) {
            return;
        }
        r.markIssuing();
        LocalDate date = now.toLocalDate();
        if (closed(a, date)) {
            throw new AccountingRejection(
                    "ACCOUNTING_PERIOD_CLOSED",
                    "La période est clôturée dans le logiciel (date de clôture "
                            + latest(a.getLockDate(), a.getTaxLockDate())
                            + ") : le document ne peut pas y être daté.");
        }
        MoveKind kind =
                r.getKind() == FeeDocumentKind.CREDIT_NOTE
                        ? MoveKind.CREDIT_NOTE
                        : MoveKind.INVOICE;
        String ref = r.atlasRef();
        Optional<RemoteInvoice> existing = c.findInvoice(e, ref, kind);
        RemoteInvoice remote;
        if (existing.isPresent()) {
            remote = existing.get();
        } else {
            long id = c.createInvoice(e, draft(a, r, kind, ref, date));
            remember(a, op.getOperation(), r.getId(), ref, id);
            remote = c.readInvoice(e, id);
        }
        remember(a, op.getOperation(), r.getId(), ref, remote.id());
        if (remote.untaxedCents() != r.getTotalHtCents()
                || remote.taxCents() != r.getTotalTvaCents()
                || remote.totalCents() != r.getTotalTtcCents()) {
            throw new AccountingRejection(
                    "ACCOUNTING_TOTALS_MISMATCH",
                    "Les totaux du logiciel ("
                            + FeeAmounts.format(remote.totalCents())
                            + " TTC) diffèrent de ceux d'Atlas ("
                            + FeeAmounts.format(r.getTotalTtcCents())
                            + " TTC) : le document reste en brouillon dans le logiciel.");
        }
        if (!remote.posted()) {
            remote = c.postInvoice(e, remote.id());
        }
        if (!remote.posted() || remote.number() == null) {
            throw new AccountingRejection(
                    "ACCOUNTING_NOT_POSTED",
                    "Le logiciel n'a pas validé le document ni rendu de numéro.");
        }
        r.markIssued(remote.number(), now);
        if (r.getKind() == FeeDocumentKind.CREDIT_NOTE) {
            requests.findById(r.getCreditedRequestId())
                    .ifPresent(
                            origin -> {
                                origin.applySettlement(origin.getPaidCents(), credited(origin));
                                if (deals != null) {
                                    deals.feesChanged(origin.getOrgId(), origin.getDossierId());
                                }
                            });
        }
    }

    private com.example.backend.deals.DealConversionService deals;

    /** Personnes et affaires de l'ADR 0015 ; absent des tests unitaires. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDeals(com.example.backend.deals.DealConversionService deals) {
        this.deals = deals;
    }

    private InvoiceDraft draft(
            AccountingConnection a,
            FeeInvoiceRequest r,
            MoveKind kind,
            String ref,
            LocalDate date) {
        long partner =
                refs.findByConnectionIdAndObjectTypeAndObjectId(
                                a.getId(), OutboxOperation.PARTNER, r.getBillingParty().getId())
                        .map(AccountingExternalRef::getRemoteId)
                        .orElseThrow(
                                () ->
                                        new AccountingRejection(
                                                "ACCOUNTING_PARTNER_MISSING",
                                                "Le client facturé n'est pas encore dans le"
                                                        + " logiciel."));
        long journal =
                journalMappings.findByConnectionId(a.getId()).stream()
                        .filter(m -> m.getUsage() == JournalUsage.SALES)
                        .findFirst()
                        .map(AccountingJournalMapping::getRemoteId)
                        .orElseThrow(() -> mappingMissing("le journal des ventes"));
        List<AccountingTaxMapping> taxes = taxMappings.findByConnectionId(a.getId());
        List<AccountingFeeMapping> fees = feeMappings.findByConnectionId(a.getId());
        List<LineDraft> lines = new ArrayList<>();
        for (FeeInvoiceLine l : r.getLines()) {
            long tax =
                    AccountingConnectionService.taxFor(taxes, l.getTvaRate(), date)
                            .map(AccountingTaxMapping::getRemoteId)
                            .orElseThrow(() -> mappingMissing("la TVA à " + l.getTvaRate() + " %"));
            long product =
                    fees.stream()
                            .filter(f -> f.getFeeKind() == l.getFeeKind())
                            .findFirst()
                            .map(AccountingFeeMapping::getRemoteId)
                            .orElseThrow(() -> mappingMissing("l'article des honoraires"));
            lines.add(
                    new LineDraft(l.getLabel(), product, l.getQuantity(), l.getUnitHtCents(), tax));
        }
        Long reversed = null;
        if (kind == MoveKind.CREDIT_NOTE) {
            reversed =
                    refs.findByConnectionIdAndObjectTypeAndObjectId(
                                    a.getId(), OutboxOperation.INVOICE, r.getCreditedRequestId())
                            .map(AccountingExternalRef::getRemoteId)
                            .orElse(null);
        }
        return new InvoiceDraft(ref, kind, partner, journal, date, reversed, lines);
    }

    private long credited(FeeInvoiceRequest invoice) {
        return requests.findByCreditedRequestId(invoice.getId()).stream()
                .filter(n -> n.getStatus().issued())
                .mapToLong(FeeInvoiceRequest::getTotalTtcCents)
                .sum();
    }

    // ---- Règlements ----

    private void sendPayment(
            AccountingOutbox op,
            AccountingConnection a,
            AccountingConnector c,
            AccountingEndpoint e) {
        FeePayment p = payments.findById(op.getSubjectId()).orElseThrow(() -> gone("règlement"));
        requireSameOrg(p.getOrgId(), op);
        if (p.getStatus() != PaymentStatus.RECORDED) {
            op.cancel();
            record(op, Outcome.REVIEW, "Règlement annulé ou en revue : rien n'est parti.");
            return;
        }
        long invoice =
                refs.findByConnectionIdAndObjectTypeAndObjectId(
                                a.getId(), OutboxOperation.INVOICE, p.getRequestId())
                        .map(AccountingExternalRef::getRemoteId)
                        .orElseThrow(
                                () ->
                                        new AccountingRejection(
                                                "ACCOUNTING_INVOICE_MISSING",
                                                "La facture de ce règlement n'est pas dans le"
                                                        + " logiciel."));
        JournalUsage usage = JournalUsage.of(p.getMethod());
        long journal =
                journalMappings.findByConnectionId(a.getId()).stream()
                        .filter(m -> m.getUsage() == usage)
                        .findFirst()
                        .map(AccountingJournalMapping::getRemoteId)
                        .orElseThrow(() -> mappingMissing("le journal « " + usage.label + " »"));
        String ref = "AT-" + op.getOrgId() + "-R" + p.getId();
        long remote =
                c.findPayment(e, ref)
                        .map(RemotePayment::id)
                        .orElseGet(
                                () ->
                                        c.registerPayment(
                                                e,
                                                new PaymentDraft(
                                                        ref,
                                                        invoice,
                                                        journal,
                                                        p.getAmountCents(),
                                                        p.getPaidOn())));
        remember(a, OutboxOperation.PAYMENT, p.getId(), ref, remote);
    }

    private void sendPaymentCancel(
            AccountingOutbox op,
            AccountingConnection a,
            AccountingConnector c,
            AccountingEndpoint e) {
        Optional<AccountingExternalRef> sent =
                refs.findByConnectionIdAndObjectTypeAndObjectId(
                        a.getId(), OutboxOperation.PAYMENT, op.getSubjectId());
        if (sent.isEmpty()) {
            return;
        }
        Optional<RemotePayment> remote = c.findPayment(e, sent.get().getAtlasRef());
        // Odoo 17 écrit « cancel », Odoo 18 et plus « canceled ».
        if (remote.isPresent()
                && (remote.get().state() == null || !remote.get().state().startsWith("cancel"))) {
            c.cancelPayment(e, remote.get().id());
        }
    }

    // ---- Outils ----

    private void remember(
            AccountingConnection a, OutboxOperation type, Long objectId, String ref, long remote) {
        if (refs.findByConnectionIdAndObjectTypeAndObjectId(a.getId(), type, objectId).isEmpty()) {
            refs.save(
                    new AccountingExternalRef(
                            a.getOrgId(), a.getId(), type, objectId, ref, remote));
        }
    }

    private void documentToReview(AccountingOutbox op) {
        if (op.getOperation() != OutboxOperation.INVOICE
                && op.getOperation() != OutboxOperation.CREDIT_NOTE) {
            return;
        }
        requests.findById(op.getSubjectId()).ifPresent(FeeInvoiceRequest::markReview);
    }

    /** Administrateurs et comptables de l'agence (SF-25 § 10). */
    private void alert(AccountingOutbox op, String subject, String message) {
        events.publishEvent(
                AgencyAlert.forRoles(
                        op.getOrgId(),
                        ALERTED_ROLES,
                        subject,
                        label(op) + " : " + message,
                        REVIEW_PATH));
    }

    private static String label(AccountingOutbox op) {
        return switch (op.getOperation()) {
            case PARTNER -> "Client facturé";
            case INVOICE -> "Facture";
            case CREDIT_NOTE -> "Avoir";
            case PAYMENT -> "Règlement";
            case PAYMENT_CANCEL -> "Annulation d'un règlement";
        };
    }

    private void record(AccountingOutbox op, Outcome outcome, String message) {
        syncLog.save(new AccountingSyncLog(op, outcome, message));
    }

    private static boolean closed(AccountingConnection a, LocalDate date) {
        LocalDate lock = latest(a.getLockDate(), a.getTaxLockDate());
        return lock != null && !date.isAfter(lock);
    }

    private static LocalDate latest(LocalDate x, LocalDate y) {
        if (x == null) {
            return y;
        }
        return y == null || x.isAfter(y) ? x : y;
    }

    private static void requireSameOrg(String orgId, AccountingOutbox op) {
        if (!op.getOrgId().equals(orgId)) {
            throw new AccountingRejection(
                    "ACCOUNTING_ORG_MISMATCH", "Objet d'une autre agence : non envoyé.");
        }
    }

    private static AccountingRejection gone(String what) {
        return new AccountingRejection(
                "ACCOUNTING_SUBJECT_MISSING", "Le " + what + " à envoyer n'existe plus.");
    }

    private static AccountingRejection mappingMissing(String what) {
        return new AccountingRejection(
                "ACCOUNTING_MAPPING_MISSING",
                "Associez d'abord dans le logiciel comptable " + what + ".");
    }
}
