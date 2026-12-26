package com.example.backend.accounting;

import com.example.backend.accounting.ManagementContract.FeeMode;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.deals.AccountEntity;
import com.example.backend.deals.AccountRepository;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.mandate.OrgScope;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.util.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Contrats de gestion (ADR 0015, V1.5) : un seul en cours par compte de gestion. Chaque matin, une
 * demande de facture est préparée pour chaque mois commencé ; l'administrateur et le comptable sont
 * prévenus et la valident comme les autres. Rien ne part vers le logiciel comptable sans eux.
 */
@Service
public class ManagementContractService {

    private static final Logger log = LoggerFactory.getLogger(ManagementContractService.class);
    static final ZoneId MOROCCO = ZoneId.of("Africa/Casablanca");
    private static final String TO_VALIDATE = "/pro/comptabilite?onglet=valider";

    /** {@code feePercent} du loyer mensuel, ou forfait ; montants HT en centimes. */
    public record ContractInput(
            FeeMode feeMode,
            Long monthlyRentCents,
            BigDecimal feePercent,
            Long flatFeeCents,
            Integer tvaRate,
            LocalDate startsOn,
            LocalDate endsOn) {}

    /** {@code nextPeriod} : prochain mois préparé par Atlas, vide si le contrat est terminé. */
    public record ContractView(
            Long id,
            Long accountId,
            FeeMode feeMode,
            Long monthlyRentCents,
            BigDecimal feePercent,
            Long flatFeeCents,
            long monthlyFeeCents,
            int tvaRate,
            LocalDate startsOn,
            LocalDate endsOn,
            boolean ended,
            String nextPeriod) {}

    private final ManagementContractRepository contracts;
    private final AccountRepository accounts;
    private final FeeRequestService requests;
    private final EntitlementService entitlements;
    private final SubscriptionService subscriptions;
    private final SuspendedOrganizations suspended;
    private final OrgScope orgScope;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public ManagementContractService(
            ManagementContractRepository contracts,
            AccountRepository accounts,
            FeeRequestService requests,
            EntitlementService entitlements,
            SubscriptionService subscriptions,
            SuspendedOrganizations suspended,
            OrgScope orgScope,
            ApplicationEventPublisher events,
            PlatformTransactionManager transactions) {
        this.contracts = contracts;
        this.accounts = accounts;
        this.requests = requests;
        this.entitlements = entitlements;
        this.subscriptions = subscriptions;
        this.suspended = suspended;
        this.orgScope = orgScope;
        this.events = events;
        this.tx = new TransactionTemplate(transactions);
    }

    /** Contrats d'un compte, du plus récent au plus ancien. */
    @Transactional(readOnly = true)
    public List<ContractView> forAccount(Long accountId) {
        accounts.findById(accountId)
                .filter(a -> a.getOrgId().equals(TenantContext.getOrgId()))
                .orElseThrow(FeeRequestService::noAccount);
        return contracts.findByAccountIdOrderByStartsOnDescIdDesc(accountId).stream()
                .map(c -> view(c, today()))
                .toList();
    }

    @Transactional
    public ContractView create(Long accountId, ContractInput in) {
        AccountEntity account = lockAccount(accountId);
        ManagementContract c = new ManagementContract(account.getOrgId(), accountId);
        apply(c, in);
        c.next(firstMonth(c.getStartsOn(), today()));
        requireNoOverlap(c);
        return view(contracts.save(c), today());
    }

    /** Corrige ou termine le contrat : seules les demandes à venir changent. */
    @Transactional
    public ContractView update(Long id, ContractInput in) {
        ManagementContract c =
                contracts
                        .findById(id)
                        .filter(x -> x.getOrgId().equals(TenantContext.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Contrat introuvable"));
        lockAccount(c.getAccountId());
        if (ended(c, today())) {
            throw conflict("CONTRACT_ENDED: ce contrat est terminé ; créez-en un nouveau.");
        }
        LocalDate start = c.getStartsOn();
        apply(c, in);
        if (!start.equals(c.getStartsOn())) {
            c.next(firstMonth(c.getStartsOn(), today()));
        }
        requireNoOverlap(c);
        return view(contracts.save(c), today());
    }

    @Scheduled(
            cron = "${atlas.accounting.management-fees-cron:0 0 6 * * *}",
            zone = "Africa/Casablanca")
    public void run() {
        prepareDue(today());
    }

    /**
     * Prépare les mois commencés à la date {@code day} et prévient chaque agence une fois ; rend le
     * nombre de demandes préparées. Une agence suspendue, en lecture seule ou sans le module attend
     * : ses mois seront préparés à la reprise.
     */
    public int prepareDue(LocalDate day) {
        YearMonth month = YearMonth.from(day);
        Map<String, Integer> prepared = new TreeMap<>();
        for (ManagementContract c : contracts.due(month.toString())) {
            String orgId = c.getOrgId();
            try {
                if (suspended.isSuspended(orgId)
                        || !entitlements.isEnabled(orgId, Feature.ADDON_INTEGRATIONS)
                        || !subscriptions.access(orgId).canWrite()) {
                    continue;
                }
                Integer n =
                        orgScope.as(orgId, () -> tx.execute(s -> prepareMonths(c.getId(), month)));
                prepared.merge(orgId, n == null ? 0 : n, Integer::sum);
            } catch (RuntimeException e) {
                log.warn(
                        "Contrat de gestion {} non préparé : {}",
                        c.getId(),
                        e.getClass().getSimpleName());
            }
        }
        prepared.forEach(
                (orgId, n) -> {
                    if (n > 0) {
                        events.publishEvent(alert(orgId, n));
                    }
                });
        return prepared.values().stream().mapToInt(Integer::intValue).sum();
    }

    private int prepareMonths(Long contractId, YearMonth current) {
        ManagementContract c = contracts.findById(contractId).orElseThrow();
        AccountEntity account = accounts.lockById(c.getAccountId()).orElseThrow();
        int n = 0;
        for (YearMonth m = c.nextMonth(); m != null && !m.isAfter(current); m = c.nextMonth()) {
            // Compte suspendu : ses mois ne sont pas dus. Demande déjà faite, même annulée par
            // l'agence : Atlas ne la refait pas.
            if (account.getStatus() != AccountEntity.Status.SUSPENDED
                    && !requests.hasMonth(account.getId(), m)) {
                requests.prepareMonth(account, m, c.monthlyFeeCents(), c.getTvaRate(), basis(c));
                n++;
            }
            c.next(m.plusMonths(1));
        }
        contracts.save(c);
        return n;
    }

    private static String basis(ManagementContract c) {
        return c.getFeeMode() == FeeMode.FLAT
                ? null
                : c.getFeePercent().stripTrailingZeros().toPlainString().replace('.', ',')
                        + " % du loyer de "
                        + FeeAmounts.format(c.getMonthlyRentCents());
    }

    private static AgencyAlert alert(String orgId, int n) {
        return AgencyAlert.forRoles(
                orgId,
                AccountingOutboxWorker.ALERTED_ROLES,
                "Honoraires de gestion à valider",
                n == 1
                        ? "Une demande de facture de gestion est préparée. Relisez-la puis"
                                + " validez-la."
                        : n
                                + " demandes de facture de gestion sont préparées. Relisez-les puis"
                                + " validez-les.",
                TO_VALIDATE);
    }

    /** Un contrat ancien repris dans Atlas ne facture pas les mois passés. */
    private static YearMonth firstMonth(LocalDate start, LocalDate today) {
        LocalDate from = start.isBefore(today) ? today : start;
        return YearMonth.from(from);
    }

    private void apply(ManagementContract c, ContractInput in) {
        if (in == null || in.feeMode() == null) {
            throw bad("FEE_MODE_REQUIRED: pourcentage du loyer ou forfait attendu.");
        }
        if (in.feeMode() == FeeMode.FLAT) {
            c.flat(positive(in.flatFeeCents()));
        } else {
            BigDecimal p = in.feePercent();
            if (p == null
                    || p.signum() <= 0
                    || p.compareTo(BigDecimal.valueOf(100)) > 0
                    || p.stripTrailingZeros().scale() > 2) {
                throw bad("PERCENT_INVALID: pourcentage entre 0 et 100 attendu, deux décimales.");
            }
            c.percent(positive(in.monthlyRentCents()), p);
        }
        positive(c.monthlyFeeCents());
        int rate = in.tvaRate() == null ? FeeAmounts.DEFAULT_TVA_RATE : in.tvaRate();
        if (!FeeAmounts.TVA_RATES.contains(rate)) {
            throw bad("TVA_RATE_INVALID: taux de TVA attendu 0, 7, 10, 14 ou 20 %.");
        }
        if (in.startsOn() == null) {
            throw bad("START_REQUIRED: date de début attendue.");
        }
        if (in.endsOn() != null && in.endsOn().isBefore(in.startsOn())) {
            throw bad("END_INVALID: la fin ne peut pas précéder le début.");
        }
        c.terms(rate, in.startsOn(), in.endsOn());
    }

    private static long positive(Long cents) {
        if (cents == null || cents <= 0) {
            throw bad("AMOUNT_INVALID: montant positif attendu.");
        }
        return cents;
    }

    private void requireNoOverlap(ManagementContract c) {
        boolean overlap =
                contracts.findByAccountIdOrderByStartsOnDescIdDesc(c.getAccountId()).stream()
                        .filter(o -> !o.getId().equals(c.getId()))
                        .anyMatch(
                                o ->
                                        (o.getEndsOn() == null
                                                        || !o.getEndsOn().isBefore(c.getStartsOn()))
                                                && (c.getEndsOn() == null
                                                        || !c.getEndsOn()
                                                                .isBefore(o.getStartsOn())));
        if (overlap) {
            throw conflict(
                    "CONTRACT_OVERLAP: un autre contrat couvre déjà ces dates ; terminez-le"
                            + " d'abord.");
        }
    }

    private AccountEntity lockAccount(Long accountId) {
        AccountEntity a =
                accounts.lockById(accountId)
                        .filter(x -> x.getOrgId().equals(TenantContext.getOrgId()))
                        .orElseThrow(FeeRequestService::noAccount);
        if (a.getKind() != AccountEntity.Kind.MANAGEMENT) {
            throw conflict("ACCOUNT_NOT_MANAGEMENT: ce compte n'est pas un compte de gestion.");
        }
        if (a.getStatus() == AccountEntity.Status.CLOSED) {
            throw conflict("ACCOUNT_CLOSED: ce compte est clos.");
        }
        return a;
    }

    private static LocalDate today() {
        return LocalDate.now(MOROCCO);
    }

    private static boolean ended(ManagementContract c, LocalDate today) {
        return c.getEndsOn() != null && c.getEndsOn().isBefore(today);
    }

    private static ContractView view(ManagementContract c, LocalDate today) {
        YearMonth next = c.nextMonth();
        return new ContractView(
                c.getId(),
                c.getAccountId(),
                c.getFeeMode(),
                c.getMonthlyRentCents(),
                c.getFeePercent(),
                c.getFlatFeeCents(),
                c.monthlyFeeCents(),
                c.getTvaRate(),
                c.getStartsOn(),
                c.getEndsOn(),
                ended(c, today),
                next == null ? null : next.toString());
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
