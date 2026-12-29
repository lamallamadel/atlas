package com.example.backend.accounting;

import com.example.backend.accounting.AccountingDtos.ConnectRequest;
import com.example.backend.accounting.AccountingDtos.ConnectionView;
import com.example.backend.accounting.AccountingDtos.FeeMappingInput;
import com.example.backend.accounting.AccountingDtos.JournalMappingInput;
import com.example.backend.accounting.AccountingDtos.MappingRow;
import com.example.backend.accounting.AccountingDtos.MappingsInput;
import com.example.backend.accounting.AccountingDtos.MappingsView;
import com.example.backend.accounting.AccountingDtos.TaxMappingInput;
import com.example.backend.accounting.connector.AccountingConnector;
import com.example.backend.accounting.connector.AccountingDocuments.MoveKind;
import com.example.backend.accounting.connector.AccountingEndpoint;
import com.example.backend.accounting.connector.AccountingProbe;
import com.example.backend.accounting.connector.AccountingRejection;
import com.example.backend.accounting.connector.AccountingSetup;
import com.example.backend.accounting.connector.AccountingUnavailable;
import com.example.backend.accounting.connector.AccountingUrlPolicy;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationAccess;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationEvent;
import com.example.backend.integrations.connections.IntegrationEventRepository;
import com.example.backend.integrations.connections.IntegrationEventType;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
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
 * Relier le logiciel comptable de l'agence (SF-25, UC-CPT4) et faire les correspondances
 * (EX-CPT-002). La vérification se fait avant tout enregistrement : rien n'est gardé si le logiciel
 * refuse ou ne répond pas. La clé d'API est celle de la connexion d'agence du socle, chiffrée et
 * jamais renvoyée.
 */
@Service
public class AccountingConnectionService {

    static final String TAX_ACCOUNT_HINT = "4455";
    static final int KEY_MAX_DAYS = 92;

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(AccountingConnectionService.class);

    private final AccountingConnectionRepository accounting;
    private final AccountingExternalRefRepository refs;
    private final FeeInvoiceRequestRepository requests;
    private final AccountingOutboxWorker worker;
    private final AccountingTaxMappingRepository taxMappings;
    private final AccountingJournalMappingRepository journalMappings;
    private final AccountingFeeMappingRepository feeMappings;
    private final IntegrationConnectionRepository connections;
    private final IntegrationEventRepository events;
    private final IntegrationAccess access;
    private final OrganizationRepository organizations;
    private final AccountingUrlPolicy urls;
    private final Map<IntegrationProvider, AccountingConnector> connectors =
            new EnumMap<>(IntegrationProvider.class);
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    public AccountingConnectionService(
            AccountingConnectionRepository accounting,
            AccountingTaxMappingRepository taxMappings,
            AccountingJournalMappingRepository journalMappings,
            AccountingFeeMappingRepository feeMappings,
            IntegrationConnectionRepository connections,
            IntegrationEventRepository events,
            IntegrationAccess access,
            OrganizationRepository organizations,
            AccountingUrlPolicy urls,
            AccountingExternalRefRepository refs,
            FeeInvoiceRequestRepository requests,
            AccountingOutboxWorker worker,
            List<AccountingConnector> connectorList) {
        this.accounting = accounting;
        this.taxMappings = taxMappings;
        this.journalMappings = journalMappings;
        this.feeMappings = feeMappings;
        this.connections = connections;
        this.events = events;
        this.access = access;
        this.organizations = organizations;
        this.urls = urls;
        this.refs = refs;
        this.requests = requests;
        this.worker = worker;
        connectorList.forEach(c -> connectors.put(c.provider(), c));
    }

    @Transactional(readOnly = true)
    public ConnectionView get() {
        String orgId = requireOrg();
        Optional<AccountingConnection> a = accounting.findByOrgId(orgId);
        if (a.isEmpty()) {
            return new ConnectionView(
                    ConnectionStatus.DECONNECTEE,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    false,
                    List.of());
        }
        IntegrationConnection c =
                connections.findById(a.get().getIntegrationConnectionId()).orElse(null);
        return view(a.get(), c, warnings(orgId, a.get()));
    }

    /**
     * Relie le logiciel : vérifie l'adresse, la clé, la version et la société, lit le paramétrage,
     * puis enregistre. Un autre logiciel déjà relié doit d'abord être délié.
     */
    @Transactional
    public ConnectionView connect(ConnectRequest in) {
        String orgId = requireOrg();
        if (in == null) {
            throw bad("ACCOUNTING_CONNECTION_REQUIRED: adresse, base et clé d'API attendues.");
        }
        IntegrationProvider provider =
                in.provider() == null ? IntegrationProvider.ODOO : in.provider();
        AccountingConnector connector = connectors.get(provider);
        if (connector == null) {
            throw bad(
                    "ACCOUNTING_PROVIDER_UNSUPPORTED: ce logiciel n'est pas encore pris en"
                            + " charge.");
        }
        access.require(
                orgId, CurrentUser.email().orElse(null), provider, IntegrationProduct.ACCOUNTING);
        if (in.keyExpiresOn() != null && in.keyExpiresOn().isBefore(LocalDate.now())) {
            throw bad("ACCOUNTING_KEY_EXPIRED: la date d'expiration de la clé est passée.");
        }
        String baseUrl = guard(() -> urls.check(in.baseUrl()));
        String database = trim(in.database());
        String login = trim(in.login());

        Optional<AccountingConnection> existing = accounting.findByOrgId(orgId);
        IntegrationConnection current =
                existing.flatMap(a -> connections.findById(a.getIntegrationConnectionId()))
                        .orElse(null);
        boolean sameSoftware = existing.map(a -> a.sameSoftware(baseUrl, database)).orElse(false);
        if (current != null
                && current.getStatus() != ConnectionStatus.DECONNECTEE
                && !sameSoftware) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "ACCOUNTING_ALREADY_CONNECTED: un autre logiciel comptable est relié ;"
                            + " déliez-le d'abord.");
        }

        AccountingEndpoint asked =
                new AccountingEndpoint(baseUrl, database, login, in.apiKey(), null, null, null);
        AccountingProbe probe = guard(() -> connector.check(asked));
        AccountingEndpoint endpoint =
                asked.withTransport(probe.transport(), probe.remoteUserId(), probe.serverVersion());
        AccountingSetup setup = guard(() -> connector.readSetup(endpoint));

        LocalDateTime now = LocalDateTime.now();
        String accountId = accountId(baseUrl, database);
        IntegrationConnection c =
                connections.findByOrgIdOrderByIdAsc(orgId).stream()
                        .filter(
                                x ->
                                        x.getProduct() == IntegrationProduct.ACCOUNTING
                                                && x.getProvider() == provider
                                                && accountId.equals(x.getAccountId()))
                        .findFirst()
                        .orElseGet(
                                () ->
                                        IntegrationConnection.forOrg(
                                                orgId,
                                                provider,
                                                IntegrationProduct.ACCOUNTING,
                                                accountId));
        c.storeTokens(
                in.apiKey(),
                null,
                in.keyExpiresOn() == null ? null : in.keyExpiresOn().atStartOfDay());
        c.setAccountLabel(probe.companyName() != null ? probe.companyName() : accountId);
        c.markLinkedBy(CurrentUser.id().orElse(null));
        c.moveTo(ConnectionStatus.CONNECTEE, now);
        c.clearFailures();
        c.setLastSyncAt(now);
        c = connections.save(c);
        events.save(IntegrationEvent.of(c, IntegrationEventType.CONNECTED, provider.name()));

        AccountingConnection a = existing.orElse(null);
        if (a != null && !sameSoftware) {
            AccountingConnection former =
                    accounting.findByOrgIdAndReplacedAtIsNotNull(orgId).stream()
                            .filter(x -> x.sameSoftware(baseUrl, database))
                            .findFirst()
                            .orElse(null);
            if (former != null || !guard(() -> moved(existing.get(), connector, endpoint))) {
                // L'ancien garde ses factures, ses références et ses correspondances ; l'envoi
                // en cours se termine d'abord (verrou).
                Long replaced = a.getId();
                accounting.lock(replaced).orElseThrow().replace(now);
                accounting.flush();
                leaveAfterCommit(replaced);
                a = former;
                if (a != null) {
                    a.reactivate();
                }
            }
        }
        if (a == null) {
            a = new AccountingConnection(orgId, c.getId(), provider);
        } else {
            a.relinkTo(c.getId());
        }
        a.applyProbe(baseUrl, database, login, in.keyExpiresOn(), probe);
        a.storeSetup(write(setup), setup.lockDate(), setup.taxLockDate(), now);
        a = accounting.save(a);
        return view(a, c, warnings(orgId, a));
    }

    /** Délie le logiciel : la clé est effacée, les correspondances sont gardées. */
    @Transactional
    public ConnectionView disconnect() {
        String orgId = requireOrg();
        AccountingConnection a = requireConnection(orgId);
        IntegrationConnection c = connections.findById(a.getIntegrationConnectionId()).orElse(null);
        if (c != null && c.getStatus() != ConnectionStatus.DECONNECTEE) {
            c.moveTo(ConnectionStatus.DECONNECTEE, LocalDateTime.now());
            c = connections.save(c);
            events.save(IntegrationEvent.of(c, IntegrationEventType.DISCONNECTED, null));
        }
        return view(a, c, List.of());
    }

    /** Relit taxes, journaux, articles et dates de clôture. */
    @Transactional
    public ConnectionView refreshSetup() {
        String orgId = requireOrg();
        AccountingConnection a = requireConnection(orgId);
        IntegrationConnection c = requireLive(a);
        AccountingConnector connector = connectors.get(a.getProvider());
        AccountingSetup setup;
        try {
            setup = connector.readSetup(a.endpoint(c.getAccessToken()));
        } catch (AccountingRejection e) {
            if ("ACCOUNTING_KEY_REFUSED".equals(e.code())) {
                c.moveTo(ConnectionStatus.A_RECONNECTER, LocalDateTime.now());
                c = connections.save(c);
                events.save(
                        IntegrationEvent.of(c, IntegrationEventType.RECONNECT_REQUIRED, e.code()));
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, e.code() + ": " + e.getMessage());
            }
            throw bad(e.code() + ": " + e.getMessage());
        } catch (AccountingUnavailable e) {
            throw unavailable(e);
        }
        LocalDateTime now = LocalDateTime.now();
        a.storeSetup(write(setup), setup.lockDate(), setup.taxLockDate(), now);
        c.setLastSyncAt(now);
        return view(a, c, warnings(orgId, a));
    }

    @Transactional(readOnly = true)
    public MappingsView mappings() {
        AccountingConnection a = requireConnection(requireOrg());
        AccountingSetup setup = setupOf(a);
        Map<Integer, AccountingTaxMapping> taxByRate = new java.util.TreeMap<>();
        List<MappingRow> taxes = new ArrayList<>();
        for (AccountingTaxMapping m : taxMappings.findByConnectionId(a.getId())) {
            taxByRate.putIfAbsent(m.getTvaRate(), m);
            taxes.add(
                    new MappingRow(
                            String.valueOf(m.getTvaRate()),
                            "TVA " + m.getTvaRate() + " %",
                            m.getValidFrom(),
                            m.getRemoteId(),
                            m.getRemoteLabel(),
                            m.getCgncAccount(),
                            null,
                            TAX_ACCOUNT_HINT));
        }
        for (int rate : FeeAmounts.TVA_RATES) {
            if (!taxByRate.containsKey(rate)) {
                taxes.add(
                        new MappingRow(
                                String.valueOf(rate),
                                "TVA " + rate + " %",
                                null,
                                null,
                                null,
                                null,
                                proposeTax(setup, rate),
                                TAX_ACCOUNT_HINT));
            }
        }
        taxes.sort(Comparator.comparing(r -> Integer.parseInt(r.key())));

        Map<JournalUsage, AccountingJournalMapping> journalByUsage =
                new EnumMap<>(JournalUsage.class);
        journalMappings
                .findByConnectionId(a.getId())
                .forEach(m -> journalByUsage.put(m.getUsage(), m));
        List<MappingRow> journals = new ArrayList<>();
        for (JournalUsage u : JournalUsage.values()) {
            AccountingJournalMapping m = journalByUsage.get(u);
            journals.add(
                    new MappingRow(
                            u.name(),
                            u.label,
                            null,
                            m == null ? null : m.getRemoteId(),
                            m == null ? null : m.getRemoteLabel(),
                            m == null ? null : m.getCgncAccount(),
                            m == null ? proposeJournal(setup, u) : null,
                            u.cgncHint));
        }

        Map<FeeKind, AccountingFeeMapping> feeByKind = new EnumMap<>(FeeKind.class);
        feeMappings.findByConnectionId(a.getId()).forEach(m -> feeByKind.put(m.getFeeKind(), m));
        List<MappingRow> fees = new ArrayList<>();
        for (FeeKind k : FeeKind.values()) {
            AccountingFeeMapping m = feeByKind.get(k);
            fees.add(
                    new MappingRow(
                            k.name(),
                            feeLabel(k),
                            null,
                            m == null ? null : m.getRemoteId(),
                            m == null ? null : m.getRemoteLabel(),
                            m == null ? null : m.getCgncAccount(),
                            null,
                            k == FeeKind.OTHER ? "7127" : "7124"));
        }
        List<String> missing = new ArrayList<>();
        if (!journalByUsage.containsKey(JournalUsage.SALES)) {
            missing.add("le journal des ventes");
        }
        if (!taxByRate.containsKey(FeeAmounts.DEFAULT_TVA_RATE)) {
            missing.add("la TVA à " + FeeAmounts.DEFAULT_TVA_RATE + " %");
        }
        if (feeByKind.isEmpty()) {
            missing.add("au moins un article d'honoraires");
        }
        return new MappingsView(setup, taxes, journals, fees, missing);
    }

    /**
     * Remplace les correspondances. Chaque identifiant doit venir du paramétrage lu dans le
     * logiciel, et y avoir le bon type (taxe au même taux, hors prix TTC ; journal du bon type).
     */
    @Transactional
    public MappingsView saveMappings(MappingsInput in) {
        String orgId = requireOrg();
        AccountingConnection a = requireConnection(orgId);
        AccountingSetup setup = setupOf(a);
        if (in == null) {
            throw bad("MAPPINGS_REQUIRED: correspondances manquantes.");
        }
        List<AccountingTaxMapping> taxes = new ArrayList<>();
        Set<String> seenTax = new HashSet<>();
        for (TaxMappingInput t : nonNull(in.taxes())) {
            if (t == null || t.tvaRate() == null || t.remoteId() == null) {
                throw bad("MAPPING_INCOMPLETE: chaque taux a une taxe du logiciel.");
            }
            if (!FeeAmounts.TVA_RATES.contains(t.tvaRate())) {
                throw bad("TVA_RATE_INVALID: taux de TVA attendu 0, 7, 10, 14 ou 20 %.");
            }
            if (!seenTax.add(t.tvaRate() + "|" + t.validFrom())) {
                throw bad("MAPPING_DUPLICATE: un même taux à une même date, une seule fois.");
            }
            AccountingSetup.Tax tax =
                    setup.taxes().stream()
                            .filter(x -> x.id() == t.remoteId())
                            .findFirst()
                            .orElseThrow(
                                    () ->
                                            bad(
                                                    "MAPPING_UNKNOWN_TAX: cette taxe n'est pas dans"
                                                            + " le paramétrage lu ; relisez-le."));
            if (tax.priceIncluded() || Math.abs(tax.rate() - t.tvaRate()) > 0.001) {
                throw bad(
                        "MAPPING_TAX_MISMATCH: la taxe « "
                                + tax.name()
                                + " » n'est pas une TVA de "
                                + t.tvaRate()
                                + " % hors taxes.");
            }
            taxes.add(
                    new AccountingTaxMapping(
                            orgId,
                            a.getId(),
                            t.tvaRate(),
                            t.validFrom(),
                            tax.id(),
                            tax.name(),
                            account(t.cgncAccount())));
        }
        List<AccountingJournalMapping> journals = new ArrayList<>();
        Set<JournalUsage> seenJournal = new HashSet<>();
        for (JournalMappingInput j : nonNull(in.journals())) {
            if (j == null || j.usage() == null || j.remoteId() == null) {
                throw bad("MAPPING_INCOMPLETE: chaque usage a un journal du logiciel.");
            }
            if (!seenJournal.add(j.usage())) {
                throw bad("MAPPING_DUPLICATE: un journal par usage.");
            }
            AccountingSetup.Journal journal =
                    setup.journals().stream()
                            .filter(x -> x.id() == j.remoteId())
                            .findFirst()
                            .orElseThrow(
                                    () ->
                                            bad(
                                                    "MAPPING_UNKNOWN_JOURNAL: ce journal n'est pas"
                                                            + " dans le paramétrage lu."));
            if (!journal.type().equals(j.usage().journalType)) {
                throw bad(
                        "MAPPING_JOURNAL_MISMATCH: « "
                                + j.usage().label
                                + " » demande un journal de type "
                                + j.usage().journalType
                                + ".");
            }
            journals.add(
                    new AccountingJournalMapping(
                            orgId,
                            a.getId(),
                            j.usage(),
                            journal.id(),
                            journal.name(),
                            account(j.cgncAccount())));
        }
        List<AccountingFeeMapping> fees = new ArrayList<>();
        Set<FeeKind> seenFee = new HashSet<>();
        for (FeeMappingInput f : nonNull(in.fees())) {
            if (f == null || f.feeKind() == null || f.remoteId() == null) {
                throw bad("MAPPING_INCOMPLETE: chaque type d'honoraire a un article.");
            }
            if (!seenFee.add(f.feeKind())) {
                throw bad("MAPPING_DUPLICATE: un article par type d'honoraire.");
            }
            AccountingSetup.Product product =
                    setup.products().stream()
                            .filter(x -> x.id() == f.remoteId())
                            .findFirst()
                            .orElseThrow(
                                    () ->
                                            bad(
                                                    "MAPPING_UNKNOWN_PRODUCT: cet article n'est pas"
                                                            + " dans le paramétrage lu."));
            fees.add(
                    new AccountingFeeMapping(
                            orgId,
                            a.getId(),
                            f.feeKind(),
                            product.id(),
                            product.name(),
                            account(f.cgncAccount())));
        }
        clearMappings(a.getId());
        taxMappings.saveAll(taxes);
        journalMappings.saveAll(journals);
        feeMappings.saveAll(fees);
        return mappings();
    }

    // ---- Lecture pour la validation (EX-CPT-003) ----

    /**
     * Ce qui manque pour envoyer une demande : logiciel relié, journal des ventes, une taxe pour
     * chaque taux à la date donnée, un article pour chaque type d'honoraire.
     */
    @Transactional(readOnly = true)
    public List<String> missingFor(
            String orgId, Set<Integer> rates, Set<FeeKind> kinds, LocalDate on) {
        Optional<AccountingConnection> a = accounting.findByOrgId(orgId);
        boolean live =
                a.flatMap(x -> connections.findById(x.getIntegrationConnectionId()))
                        .map(c -> c.getStatus() == ConnectionStatus.CONNECTEE)
                        .orElse(false);
        if (!live) {
            return null;
        }
        Long id = a.get().getId();
        List<String> missing = new ArrayList<>();
        if (journalMappings.findByConnectionId(id).stream()
                .noneMatch(m -> m.getUsage() == JournalUsage.SALES)) {
            missing.add("le journal des ventes");
        }
        List<AccountingTaxMapping> taxes = taxMappings.findByConnectionId(id);
        for (int rate : new java.util.TreeSet<>(rates)) {
            if (taxFor(taxes, rate, on).isEmpty()) {
                missing.add("la TVA à " + rate + " %");
            }
        }
        Set<FeeKind> mapped = new HashSet<>();
        feeMappings.findByConnectionId(id).forEach(m -> mapped.add(m.getFeeKind()));
        for (FeeKind k : kinds) {
            if (!mapped.contains(k)) {
                missing.add("l'article « " + feeLabel(k) + " »");
            }
        }
        return missing;
    }

    /** Taxe valable à cette date : la plus récente dont la validité a commencé. */
    static Optional<AccountingTaxMapping> taxFor(
            List<AccountingTaxMapping> taxes, int rate, LocalDate on) {
        return taxes.stream()
                .filter(t -> t.getTvaRate() == rate)
                .filter(t -> t.getValidFrom() == null || !t.getValidFrom().isAfter(on))
                .max(
                        Comparator.comparing(
                                t -> t.getValidFrom() == null ? LocalDate.MIN : t.getValidFrom()));
    }

    // ---- Outils ----

    private ConnectionView view(
            AccountingConnection a, IntegrationConnection c, List<String> warnings) {
        ConnectionStatus status = c == null ? ConnectionStatus.DECONNECTEE : c.getStatus();
        boolean ready =
                status == ConnectionStatus.CONNECTEE
                        && missingFor(
                                        a.getOrgId(),
                                        Set.of(FeeAmounts.DEFAULT_TVA_RATE),
                                        Set.of(),
                                        LocalDate.now())
                                .isEmpty()
                        && !feeMappings.findByConnectionId(a.getId()).isEmpty();
        return new ConnectionView(
                status,
                a.getProvider(),
                a.getBaseUrl(),
                a.getDatabaseName(),
                a.getLogin(),
                a.getTransport(),
                a.getServerVersion(),
                a.getCompanyName(),
                a.getCompanyVat(),
                a.getKeyExpiresOn(),
                a.getLockDate(),
                a.getTaxLockDate(),
                a.getSetupReadAt(),
                ready,
                warnings);
    }

    /** Avertissements sans blocage : ICE de la société, échéance de la clé. */
    private List<String> warnings(String orgId, AccountingConnection a) {
        List<String> out = new ArrayList<>();
        String ice =
                organizations
                        .findByOrgId(orgId)
                        .map(OrganizationEntity::getVerificationIce)
                        .map(AccountingConnectionService::digits)
                        .orElse("");
        String remote = digits(a.getCompanyVat()) + " " + digits(a.getCompanyRegistry());
        if (!ice.isEmpty() && !remote.isBlank() && !remote.contains(ice)) {
            out.add(
                    "La société d'Odoo (« "
                            + a.getCompanyName()
                            + " ») ne porte pas l'ICE de l'agence ("
                            + ice
                            + ") : vérifiez que c'est la bonne société.");
        }
        if (a.getKeyExpiresOn() == null) {
            out.add(
                    "Date d'expiration de la clé non saisie : Atlas ne pourra pas prévenir avant"
                            + " qu'elle expire.");
        } else if (a.getKeyExpiresOn().isAfter(LocalDate.now().plusDays(KEY_MAX_DAYS))) {
            out.add("Odoo limite une clé d'API à trois mois : vérifiez la date d'expiration.");
        }
        return out;
    }

    private static Long proposeTax(AccountingSetup setup, int rate) {
        if (setup == null) {
            return null;
        }
        return setup.taxes().stream()
                .filter(t -> !t.priceIncluded() && Math.abs(t.rate() - rate) < 0.001)
                .map(AccountingSetup.Tax::id)
                .findFirst()
                .orElse(null);
    }

    private static Long proposeJournal(AccountingSetup setup, JournalUsage usage) {
        if (setup == null) {
            return null;
        }
        return setup.journals().stream()
                .filter(j -> j.type().equals(usage.journalType))
                .map(AccountingSetup.Journal::id)
                .findFirst()
                .orElse(null);
    }

    static String feeLabel(FeeKind k) {
        return switch (k) {
            case SALE_COMMISSION -> "Honoraires de vente";
            case RENTAL_COMMISSION -> "Honoraires de location";
            case FLAT_FEE -> "Honoraires forfaitaires";
            case MANAGEMENT_FEE -> "Honoraires de gestion";
            case OTHER -> "Autres prestations";
        };
    }

    private AccountingSetup setupOf(AccountingConnection a) {
        if (a.getSetupJson() == null) {
            return new AccountingSetup(List.of(), List.of(), List.of(), null, null);
        }
        try {
            return json.readValue(a.getSetupJson(), AccountingSetup.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Paramétrage comptable illisible", e);
        }
    }

    private String write(AccountingSetup setup) {
        try {
            return json.writeValueAsString(setup);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Paramétrage comptable non sérialisable", e);
        }
    }

    /**
     * Même logiciel à une nouvelle adresse : la dernière facture qu'Atlas y a émise s'y retrouve,
     * avec la même référence, le même identifiant et le même numéro.
     */
    private boolean moved(
            AccountingConnection a, AccountingConnector connector, AccountingEndpoint endpoint) {
        AccountingExternalRef ref =
                refs.findFirstByConnectionIdAndObjectTypeOrderByIdDesc(
                                a.getId(), OutboxOperation.INVOICE)
                        .orElse(null);
        FeeInvoiceRequest known =
                ref == null ? null : requests.findById(ref.getObjectId()).orElse(null);
        if (known == null || known.getLegalNumber() == null) {
            return false;
        }
        return connector
                .findInvoice(endpoint, known.atlasRef(), MoveKind.INVOICE)
                .filter(
                        r ->
                                r.id() == ref.getRemoteId()
                                        && known.getLegalNumber().equals(r.number()))
                .isPresent();
    }

    /** Range en revue, après le commit, ce qui n'était pas parti vers le logiciel remplacé. */
    private void leaveAfterCommit(Long replacedId) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            worker.drain(replacedId);
                        } catch (RuntimeException e) {
                            log.warn(
                                    "Envois du logiciel remplacé {} rangés plus tard : {}",
                                    replacedId,
                                    e.getClass().getSimpleName());
                        }
                    }
                });
    }

    private void clearMappings(Long connectionId) {
        taxMappings.deleteByConnectionId(connectionId);
        journalMappings.deleteByConnectionId(connectionId);
        feeMappings.deleteByConnectionId(connectionId);
        taxMappings.flush();
    }

    private AccountingConnection requireConnection(String orgId) {
        return accounting
                .findByOrgId(orgId)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "ACCOUNTING_NOT_CONNECTED: aucun logiciel comptable"
                                                + " n'est relié."));
    }

    private IntegrationConnection requireLive(AccountingConnection a) {
        return connections
                .findById(a.getIntegrationConnectionId())
                .filter(c -> c.getStatus() == ConnectionStatus.CONNECTEE && c.hasTokens())
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "ACCOUNTING_NOT_CONNECTED: reliez de nouveau le logiciel"
                                                + " comptable."));
    }

    /** Traduit les erreurs du connecteur : refus → 400, panne → 503 ; rien n'est enregistré. */
    private static <T> T guard(java.util.function.Supplier<T> call) {
        try {
            return call.get();
        } catch (AccountingRejection e) {
            throw bad(e.code() + ": " + e.getMessage());
        } catch (AccountingUnavailable e) {
            throw unavailable(e);
        }
    }

    private static ResponseStatusException unavailable(AccountingUnavailable e) {
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "ACCOUNTING_UNAVAILABLE: " + e.getMessage() + " Réessayez dans quelques minutes.");
    }

    static String accountId(String baseUrl, String database) {
        String host = URI.create(baseUrl).getHost();
        return host + "/" + (database == null || database.isBlank() ? "-" : database.trim());
    }

    private static String account(String s) {
        String a = trim(s);
        if (a != null && !a.matches("\\d{4,10}")) {
            throw bad("CGNC_ACCOUNT_INVALID: un compte CGNC compte de 4 à 10 chiffres.");
        }
        return a;
    }

    private static <T> List<T> nonNull(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static String digits(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String requireOrg() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Agence inconnue.");
        }
        return orgId;
    }

    private static ResponseStatusException bad(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
