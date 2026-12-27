package com.example.backend.accounting;

import com.example.backend.accounting.AccountingReconFinding.Kind;
import com.example.backend.accounting.connector.AccountingConnector;
import com.example.backend.accounting.connector.AccountingDocuments.RemoteInvoice;
import com.example.backend.accounting.connector.AccountingEndpoint;
import com.example.backend.accounting.connector.AccountingRejection;
import com.example.backend.accounting.connector.AccountingUnavailable;
import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.mandate.AgencyAlert;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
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
 * Contrôle quotidien (EX-CPT-018) : relit dans le logiciel chaque facture émise par Atlas et pas
 * encore soldée, et signale ce qui diffère (absente, plus validée, montant, reste dû) sans rien
 * corriger (R-CPT-10). Prévient aussi l'administrateur et le comptable 15 puis 3 jours avant
 * l'échéance de la clé d'API (EX-CPT-020) ; à l'échéance, la file attend une nouvelle clé.
 */
@Component
public class AccountingReconciliationService {

    private static final Logger log =
            LoggerFactory.getLogger(AccountingReconciliationService.class);
    private static final List<Integer> KEY_WARNINGS = List.of(15, 3);

    private final AccountingConnectionRepository accounting;
    private final AccountingExternalRefRepository refs;
    private final AccountingReconFindingRepository findings;
    private final FeeInvoiceRequestRepository requests;
    private final IntegrationConnectionRepository connections;
    private final ApplicationEventPublisher events;
    private final Map<IntegrationProvider, AccountingConnector> connectors =
            new EnumMap<>(IntegrationProvider.class);
    private final TransactionTemplate tx;

    public AccountingReconciliationService(
            AccountingConnectionRepository accounting,
            AccountingExternalRefRepository refs,
            AccountingReconFindingRepository findings,
            FeeInvoiceRequestRepository requests,
            IntegrationConnectionRepository connections,
            ApplicationEventPublisher events,
            List<AccountingConnector> connectorList,
            PlatformTransactionManager transactions) {
        this.accounting = accounting;
        this.refs = refs;
        this.findings = findings;
        this.requests = requests;
        this.connections = connections;
        this.events = events;
        connectorList.forEach(c -> connectors.put(c.provider(), c));
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Scheduled(cron = "${atlas.accounting.reconciliation-cron:0 15 4 * * *}")
    public void run() {
        for (AccountingConnection a : accounting.findAll()) {
            if (a.isReplaced()) {
                continue; // l'agence ne corrige plus rien dans l'ancien logiciel depuis Atlas
            }
            try {
                warnKey(a.getId(), LocalDate.now());
                reconcile(a.getId());
            } catch (RuntimeException e) {
                log.warn(
                        "Contrôle comptable interrompu (connexion {}) : {}",
                        a.getId(),
                        e.getClass().getSimpleName());
            }
        }
    }

    /** Relit les factures émises d'une connexion ; rend le nombre d'écarts ouverts. */
    public int reconcile(Long connectionId) {
        Integer open = tx.execute(s -> reconcileNow(connectionId));
        return open == null ? 0 : open;
    }

    private int reconcileNow(Long connectionId) {
        AccountingConnection a = accounting.findById(connectionId).orElse(null);
        if (a == null) {
            return 0;
        }
        IntegrationConnection link =
                connections.findById(a.getIntegrationConnectionId()).orElse(null);
        LocalDateTime now = LocalDateTime.now();
        if (link == null
                || link.getStatus() != ConnectionStatus.CONNECTEE
                || a.keyExpired(now.toLocalDate())) {
            return 0;
        }
        AccountingConnector connector = connectors.get(a.getProvider());
        AccountingEndpoint endpoint = a.endpoint(link.getAccessToken());
        int open = 0;
        for (FeeInvoiceRequest r : requests.findByOrgIdAndStatusIn(a.getOrgId(), CHECKED)) {
            if (r.getKind() != FeeDocumentKind.INVOICE) {
                continue;
            }
            Optional<AccountingExternalRef> ref =
                    refs.findByConnectionIdAndObjectTypeAndObjectId(
                            a.getId(), OutboxOperation.INVOICE, r.getId());
            if (ref.isEmpty()) {
                continue;
            }
            RemoteInvoice remote;
            try {
                remote = connector.readInvoice(endpoint, ref.get().getRemoteId());
            } catch (AccountingRejection e) {
                if ("ACCOUNTING_DOCUMENT_MISSING".equals(e.code())) {
                    open += flag(a, r, Kind.MISSING, r.getLegalNumber(), null, e.getMessage(), now);
                    continue;
                }
                throw e;
            } catch (AccountingUnavailable e) {
                return open;
            }
            open += compare(a, r, remote, now);
        }
        return open;
    }

    private static final java.util.Set<FeeRequestStatus> CHECKED =
            java.util.EnumSet.of(FeeRequestStatus.ISSUED, FeeRequestStatus.PARTIALLY_PAID);

    private int compare(
            AccountingConnection a, FeeInvoiceRequest r, RemoteInvoice remote, LocalDateTime now) {
        int open = 0;
        boolean notPosted = !remote.posted();
        open +=
                notPosted
                        ? flag(
                                a,
                                r,
                                Kind.NOT_POSTED,
                                "validée",
                                remote.state(),
                                "La facture "
                                        + r.getLegalNumber()
                                        + " n'est plus validée dans le logiciel (annulée ou"
                                        + " remise en brouillon).",
                                now)
                        : clear(r, Kind.NOT_POSTED, now);
        boolean amount = remote.totalCents() != r.getTotalTtcCents();
        open +=
                amount
                        ? flag(
                                a,
                                r,
                                Kind.AMOUNT_CHANGED,
                                FeeAmounts.format(r.getTotalTtcCents()),
                                FeeAmounts.format(remote.totalCents()),
                                "Le montant TTC de la facture "
                                        + r.getLegalNumber()
                                        + " a changé dans le logiciel.",
                                now)
                        : clear(r, Kind.AMOUNT_CHANGED, now);
        long due = Math.max(0, r.getTotalTtcCents() - credited(r) - r.getPaidCents());
        boolean residual = !notPosted && remote.residualCents() != due;
        open +=
                residual
                        ? flag(
                                a,
                                r,
                                Kind.RESIDUAL_MISMATCH,
                                FeeAmounts.format(due),
                                FeeAmounts.format(remote.residualCents()),
                                "Le reste dû de la facture "
                                        + r.getLegalNumber()
                                        + " diffère dans le logiciel : un règlement y a peut-être"
                                        + " été saisi sans passer par Atlas.",
                                now)
                        : clear(r, Kind.RESIDUAL_MISMATCH, now);
        open += clear(r, Kind.MISSING, now);
        return open;
    }

    /** Ouvre l'écart, ou met à jour celui qui l'est déjà ; prévient au premier constat. */
    private int flag(
            AccountingConnection a,
            FeeInvoiceRequest r,
            Kind kind,
            String atlas,
            String remote,
            String message,
            LocalDateTime now) {
        Optional<AccountingReconFinding> existing =
                findings.findByRequestIdAndResolvedAtIsNull(r.getId()).stream()
                        .filter(f -> f.getKind() == kind)
                        .findFirst();
        if (existing.isPresent()) {
            existing.get().observe(atlas, remote, message);
            return 1;
        }
        findings.save(
                new AccountingReconFinding(
                        a.getOrgId(), a.getId(), r.getId(), kind, atlas, remote, message, now));
        events.publishEvent(
                AgencyAlert.forRoles(
                        a.getOrgId(),
                        AccountingOutboxWorker.ALERTED_ROLES,
                        "Écart avec le logiciel comptable",
                        message,
                        AccountingOutboxWorker.REVIEW_PATH));
        return 1;
    }

    /** L'écart n'est plus observé : il se referme, sans rien changer d'autre. */
    private int clear(FeeInvoiceRequest r, Kind kind, LocalDateTime now) {
        findings.findByRequestIdAndResolvedAtIsNull(r.getId()).stream()
                .filter(f -> f.getKind() == kind)
                .forEach(f -> f.resolve("Atlas", "Plus observé au contrôle.", now));
        return 0;
    }

    private long credited(FeeInvoiceRequest invoice) {
        return requests.findByCreditedRequestId(invoice.getId()).stream()
                .filter(n -> n.getStatus().issued())
                .mapToLong(FeeInvoiceRequest::getTotalTtcCents)
                .sum();
    }

    /** Avertit 15 puis 3 jours avant l'échéance de la clé, une fois chacun. */
    void warnKey(Long connectionId, LocalDate today) {
        tx.executeWithoutResult(s -> warnKeyNow(connectionId, today));
    }

    private void warnKeyNow(Long connectionId, LocalDate today) {
        AccountingConnection a = accounting.findById(connectionId).orElse(null);
        if (a == null || a.getKeyExpiresOn() == null) {
            return;
        }
        long left = ChronoUnit.DAYS.between(today, a.getKeyExpiresOn());
        // Palier atteint : le plus petit seuil au-dessus des jours restants (3, sinon 15).
        Integer level =
                KEY_WARNINGS.stream()
                        .filter(t -> left >= 0 && left <= t)
                        .min(Integer::compare)
                        .orElse(null);
        if (level != null && (a.getKeyWarnedDays() == null || a.getKeyWarnedDays() > level)) {
            a.keyWarned(level);
            {
                events.publishEvent(
                        AgencyAlert.forRoles(
                                a.getOrgId(),
                                AccountingOutboxWorker.ALERTED_ROLES,
                                "Clé du logiciel comptable bientôt échue",
                                "La clé d'API du logiciel comptable expire le "
                                        + a.getKeyExpiresOn()
                                        + " ("
                                        + left
                                        + " jour(s)). Créez-en une nouvelle et reliez-la : à"
                                        + " l'échéance, les envois attendront, sans rien perdre.",
                                "/pro/parametres/integrations?onglet=agence"));
            }
        }
    }
}
