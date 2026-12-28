package com.example.backend.accounting;

import com.example.backend.accounting.FeeRequestDtos.FeeRequestView;
import com.example.backend.accounting.FeeRequestDtos.LineInput;
import com.example.backend.accounting.FeeRequestDtos.LineView;
import com.example.backend.accounting.FeeRequestDtos.ManagementRequest;
import com.example.backend.accounting.FeeRequestDtos.PartyView;
import com.example.backend.accounting.FeeRequestDtos.PaymentView;
import com.example.backend.accounting.FeeRequestDtos.PrepareRequest;
import com.example.backend.accounting.FeeRequestDtos.Share;
import com.example.backend.accounting.FeeRequestDtos.UpdateRequest;
import com.example.backend.deals.AccountEntity;
import com.example.backend.deals.AccountRepository;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Demandes de facture d'honoraires (SF-25, UC-CPT1) : préparées depuis un dossier gagné et son
 * mandat, complétées, validées par l'administrateur ou le comptable, annulées avant émission. Atlas
 * ne numérote jamais : l'émission revient au logiciel comptable (lots 2.2 et 2.3).
 */
@Service
public class FeeRequestService {

    private static final Set<String> PAYERS = Set.of("SELLER", "BUYER");

    private final FeeInvoiceRequestRepository requests;
    private final FeePaymentRepository payments;
    private final BillingPartyService parties;
    private final DossierRepository dossiers;
    private final MandateRepository mandates;
    private final AccountingConnectionService connection;
    private final AccountingOutboxService outbox;

    public FeeRequestService(
            FeeInvoiceRequestRepository requests,
            FeePaymentRepository payments,
            BillingPartyService parties,
            DossierRepository dossiers,
            MandateRepository mandates,
            AccountingConnectionService connection,
            AccountingOutboxService outbox) {
        this.requests = requests;
        this.payments = payments;
        this.parties = parties;
        this.dossiers = dossiers;
        this.mandates = mandates;
        this.connection = connection;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public List<FeeRequestView> forDossier(Long dossierId) {
        requireDossier(dossierId);
        return requests.findByDossierIdOrderByIdAsc(dossierId).stream().map(this::view).toList();
    }

    /**
     * Demandes de l'agence dans ces états, des plus anciennes aux plus récentes (écran Comptabilité
     * : à valider, à encaisser). Le filtre « mes dossiers » s'applique.
     */
    @Transactional(readOnly = true)
    public List<FeeRequestView> list(java.util.Collection<FeeRequestStatus> statuses) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null || statuses == null || statuses.isEmpty()) {
            return List.of();
        }
        return requests.findByOrgIdAndStatusIn(orgId, statuses).stream()
                .sorted(java.util.Comparator.comparing(FeeInvoiceRequest::getId))
                .limit(LIST_LIMIT)
                .map(this::view)
                .toList();
    }

    static final int LIST_LIMIT = 200;

    @Transactional(readOnly = true)
    public FeeRequestView get(Long id) {
        return view(require(id));
    }

    /**
     * Prépare les demandes d'un dossier gagné (EX-CPT-004, EX-CPT-005) : une par payeur, lignes
     * proposées depuis le mandat (pourcentage du prix final ou forfait). Sans mandat, une demande
     * sans ligne, à compléter.
     */
    @Transactional
    public List<FeeRequestView> prepare(Long dossierId, PrepareRequest in) {
        Dossier dossier = requireDossier(dossierId);
        if (dossier.getStatus() != DossierStatus.WON) {
            throw conflict("DOSSIER_NOT_WON: seul un dossier gagné se facture.");
        }
        PrepareRequest req = in == null ? new PrepareRequest(null, null, null, null) : in;
        int rate = req.tvaRate() == null ? FeeAmounts.DEFAULT_TVA_RATE : req.tvaRate();
        if (!FeeAmounts.TVA_RATES.contains(rate)) {
            throw bad("TVA_RATE_INVALID: taux de TVA attendu 0, 7, 10, 14 ou 20 %.");
        }
        if (req.salePriceCents() != null && req.salePriceCents() <= 0) {
            throw bad("SALE_PRICE_INVALID: prix final positif attendu.");
        }
        // Laissé vide : le prix enregistré quand l'affaire a été conclue.
        Long salePrice =
                req.salePriceCents() != null || deals == null
                        ? req.salePriceCents()
                        : deals.salePriceCents(dossier);
        String orgId = TenantContext.getOrgId();
        MandateEntity mandate =
                mandates.findByDossierId(dossierId)
                        .filter(m -> orgId != null && orgId.equals(m.getAgencyOrgId()))
                        .orElse(null);
        List<Share> shares = shares(req.shares(), dossier, mandate, req.billingPartyId());
        long commission = commissionHt(mandate, salePrice);

        Set<String> taken = new HashSet<>();
        for (FeeInvoiceRequest existing : requests.findByDossierIdOrderByIdAsc(dossierId)) {
            if (existing.getKind() == FeeDocumentKind.INVOICE
                    && existing.getStatus() != FeeRequestStatus.CANCELLED) {
                taken.add(String.valueOf(existing.getPayer()));
            }
        }
        List<FeeRequestView> created = new ArrayList<>();
        long allotted = 0;
        for (int i = 0; i < shares.size(); i++) {
            Share share = shares.get(i);
            if (taken.contains(String.valueOf(share.payer()))) {
                throw conflict(
                        "FEE_REQUEST_EXISTS: une demande de ce dossier existe déjà pour ce payeur ;"
                                + " annulez-la pour en préparer une autre.");
            }
            Long mandateId = mandate == null ? null : mandate.getId();
            FeeInvoiceRequest r =
                    FeeInvoiceRequest.invoice(dossier.getOrgId(), dossierId, mandateId);
            if (deals != null) {
                r.setAccountId(deals.accountOfPayer(dossier, share.payer()));
            }
            boolean split = shares.size() > 1;
            r.setShare(share.payer(), split ? share.percent() : null);
            r.setSalePriceCents(salePrice);
            if (share.billingPartyId() != null) {
                r.setBillingParty(parties.require(share.billingPartyId()));
            }
            if (commission > 0) {
                // La dernière part prend le reste : les parts font l'honoraire au centime près.
                long part =
                        i == shares.size() - 1
                                ? commission - allotted
                                : FeeAmounts.percentOf(
                                        commission, BigDecimal.valueOf(share.percent()));
                allotted += part;
                r.replaceLines(
                        List.of(
                                new FeeInvoiceLine(
                                        label(mandate, dossier, share, split),
                                        feeKind(mandate, dossier),
                                        1,
                                        part,
                                        rate,
                                        null)));
            }
            created.add(view(requests.save(r)));
        }
        return created;
    }

    private AccountRepository accounts;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAccounts(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Transactional(readOnly = true)
    public List<FeeRequestView> forAccount(Long accountId) {
        accounts.findById(accountId)
                .filter(a -> a.getOrgId().equals(TenantContext.getOrgId()))
                .orElseThrow(FeeRequestService::noAccount);
        return requests.findByAccountIdAndDossierIdIsNullOrderByIdDesc(accountId).stream()
                .limit(LIST_LIMIT)
                .map(this::view)
                .toList();
    }

    /**
     * Honoraires de gestion d'un mois, facturés au bailleur sans dossier (ADR 0015). Un mois ne se
     * facture qu'une fois ; sans client indiqué, celui du mois précédent est repris.
     */
    @Transactional
    public FeeRequestView prepareForAccount(Long accountId, ManagementRequest in) {
        AccountEntity account =
                accounts.lockById(accountId)
                        .filter(a -> a.getOrgId().equals(TenantContext.getOrgId()))
                        .orElseThrow(FeeRequestService::noAccount);
        if (account.getKind() != AccountEntity.Kind.MANAGEMENT) {
            throw conflict(
                    "ACCOUNT_NOT_MANAGEMENT: seul un compte de gestion se facture au mois ; les"
                            + " autres honoraires se préparent depuis le dossier.");
        }
        if (account.getStatus() == AccountEntity.Status.CLOSED) {
            throw conflict("ACCOUNT_CLOSED: ce compte est clos.");
        }
        java.time.YearMonth month;
        try {
            month = java.time.YearMonth.parse(in.period());
        } catch (RuntimeException e) {
            throw bad("PERIOD_INVALID: mois attendu au format AAAA-MM.");
        }
        if (in.amountHtCents() == null || in.amountHtCents() <= 0) {
            throw bad("AMOUNT_INVALID: montant HT positif attendu.");
        }
        int rate = in.tvaRate() == null ? FeeAmounts.DEFAULT_TVA_RATE : in.tvaRate();
        if (!FeeAmounts.TVA_RATES.contains(rate)) {
            throw bad("TVA_RATE_INVALID: taux de TVA attendu 0, 7, 10, 14 ou 20 %.");
        }
        List<FeeInvoiceRequest> known =
                requests.findByAccountIdAndDossierIdIsNullOrderByIdDesc(accountId);
        // Une facture entièrement annulée par un avoir peut être refaite.
        boolean billed =
                known.stream()
                        .filter(r -> r.getKind() == FeeDocumentKind.INVOICE)
                        .filter(
                                r ->
                                        r.getStatus() != FeeRequestStatus.CANCELLED
                                                && r.getStatus() != FeeRequestStatus.CREDITED)
                        .anyMatch(r -> month.toString().equals(r.getPeriod()));
        if (billed) {
            throw conflict("FEE_PERIOD_EXISTS: ce mois a déjà sa demande de facture.");
        }
        return save(
                account,
                month,
                in.amountHtCents(),
                rate,
                null,
                in.billingPartyId() != null
                        ? parties.require(in.billingPartyId())
                        : lastParty(known));
    }

    /** Une demande existe pour ce mois, même annulée ou créditée. */
    boolean hasMonth(Long accountId, java.time.YearMonth month) {
        return requests.findByAccountIdAndDossierIdIsNullOrderByIdDesc(accountId).stream()
                .anyMatch(r -> month.toString().equals(r.getPeriod()));
    }

    /** Mois préparé par le contrat de gestion ; {@code basis} dit le calcul sur la ligne. */
    void prepareMonth(
            AccountEntity account,
            java.time.YearMonth month,
            long amountHtCents,
            int rate,
            String basis) {
        save(
                account,
                month,
                amountHtCents,
                rate,
                basis,
                lastParty(
                        requests.findByAccountIdAndDossierIdIsNullOrderByIdDesc(account.getId())));
    }

    private static BillingParty lastParty(List<FeeInvoiceRequest> known) {
        return known.stream()
                .map(FeeInvoiceRequest::getBillingParty)
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private FeeRequestView save(
            AccountEntity account,
            java.time.YearMonth month,
            long amountHtCents,
            int rate,
            String basis,
            BillingParty party) {
        FeeInvoiceRequest r =
                FeeInvoiceRequest.management(account.getOrgId(), account.getId(), month.toString());
        r.setBillingParty(party);
        r.replaceLines(
                List.of(
                        new FeeInvoiceLine(
                                "Honoraires de gestion : "
                                        + month.format(
                                                java.time.format.DateTimeFormatter.ofPattern(
                                                        "MMMM yyyy", Locale.FRENCH))
                                        + (basis == null ? "" : " (" + basis + ")"),
                                FeeKind.MANAGEMENT_FEE,
                                1,
                                amountHtCents,
                                rate,
                                null)));
        return view(requests.save(r));
    }

    static ResponseStatusException noAccount() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Compte introuvable.");
    }

    /** Complète une demande en préparation : client facturé et lignes (EX-CPT-007). */
    @Transactional
    public FeeRequestView update(Long id, UpdateRequest in) {
        FeeInvoiceRequest r = require(id);
        if (in == null) {
            return view(r);
        }
        if (in.billingPartyId() != null) {
            r.setBillingParty(parties.require(in.billingPartyId()));
        }
        if (in.lines() != null) {
            if (r.getKind() == FeeDocumentKind.CREDIT_NOTE) {
                throw conflict(
                        "CREDIT_NOTE_LINES_FIXED: les lignes d'un avoir viennent de la facture"
                                + " d'origine ; annulez-le pour en préparer un autre.");
            }
            r.replaceLines(lines(in.lines()));
        }
        return view(r);
    }

    /**
     * Valide une demande (EX-CPT-008) : administrateur ou comptable, client facturable, au moins
     * une ligne. Elle part ensuite vers le logiciel ; sans logiciel relié, rien ne change.
     */
    @Transactional
    public FeeRequestView validate(Long id) {
        AccessPolicy.requireCanValidateFeeRequest();
        FeeInvoiceRequest r = require(id);
        if (!r.editable()) {
            throw conflict("FEE_REQUEST_NOT_EDITABLE: seule une demande en préparation se valide.");
        }
        if (r.getBillingParty() == null) {
            throw bad("BILLING_PARTY_REQUIRED: choisissez le client facturé.");
        }
        if (!r.getBillingParty().invoiceable()) {
            throw bad("ICE_REQUIRED: l'ICE d'une entreprise compte 15 chiffres.");
        }
        if (r.getLines().isEmpty() || r.getTotalTtcCents() <= 0) {
            throw bad("FEE_LINES_REQUIRED: ajoutez au moins une ligne d'un montant positif.");
        }
        requireSendable(r);
        r.markValidated(CurrentUser.id().orElse(null), LocalDateTime.now());
        outbox.enqueueDocument(r, null);
        return view(r);
    }

    /** Logiciel relié et correspondances faites pour les taux et les types de la demande. */
    /** Une facture restée dans un logiciel remplacé se règle et se crédite là-bas. */
    void requireCurrentSoftware(FeeInvoiceRequest r) {
        outbox.replacedSoftware(r)
                .ifPresent(
                        name -> {
                            throw conflict(
                                    "ACCOUNTING_SOFTWARE_REPLACED: cette facture est restée dans"
                                            + " l'ancien logiciel, "
                                            + name
                                            + " : faites-y le règlement ou l'avoir.");
                        });
    }

    void requireSendable(FeeInvoiceRequest r) {
        Set<Integer> rates = new HashSet<>();
        Set<FeeKind> kinds = new HashSet<>();
        r.getLines()
                .forEach(
                        l -> {
                            rates.add(l.getTvaRate());
                            kinds.add(l.getFeeKind());
                        });
        List<String> missing = connection.missingFor(r.getOrgId(), rates, kinds, LocalDate.now());
        if (missing == null) {
            throw conflict(
                    "ACCOUNTING_NOT_CONNECTED: reliez d'abord le logiciel comptable de l'agence ;"
                            + " c'est lui qui émet la facture.");
        }
        if (!missing.isEmpty()) {
            throw conflict(
                    "ACCOUNTING_MAPPING_MISSING: associez d'abord dans le logiciel comptable "
                            + String.join(", ", missing)
                            + ".");
        }
    }

    /** Abandonne une demande jamais émise ; une facture émise se corrige par un avoir. */
    @Transactional
    public FeeRequestView cancel(Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw bad("REASON_REQUIRED: indiquez le motif de l'annulation.");
        }
        FeeInvoiceRequest r = require(id);
        if (r.getStatus() == FeeRequestStatus.READY) {
            AccessPolicy.requireCanValidateFeeRequest();
        }
        r.cancel(reason.trim(), LocalDateTime.now());
        return view(r);
    }

    FeeInvoiceRequest require(Long id) {
        return requests.findById(id)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Demande de facture introuvable."));
    }

    private com.example.backend.deals.DealConversionService deals;

    /** Personnes et affaires de l'ADR 0015 ; absent des tests unitaires. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDeals(com.example.backend.deals.DealConversionService deals) {
        this.deals = deals;
    }

    private Dossier requireDossier(Long dossierId) {
        return dossiers.findById(dossierId)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Dossier introuvable."));
    }

    /** Total TTC des avoirs émis d'une facture : il diminue ce qui reste à régler. */
    long creditedCents(FeeInvoiceRequest invoice) {
        if (invoice.getKind() != FeeDocumentKind.INVOICE || invoice.getId() == null) {
            return 0;
        }
        return requests.findByCreditedRequestId(invoice.getId()).stream()
                .filter(c -> c.getStatus().issued())
                .mapToLong(FeeInvoiceRequest::getTotalTtcCents)
                .sum();
    }

    FeeRequestView view(FeeInvoiceRequest r) {
        long credited = creditedCents(r);
        long remaining =
                r.getKind() == FeeDocumentKind.INVOICE && r.getStatus().issued()
                        ? Math.max(0, r.getTotalTtcCents() - credited - r.getPaidCents())
                        : 0;
        List<PaymentView> paid =
                r.getId() == null || r.getKind() != FeeDocumentKind.INVOICE
                        ? List.of()
                        : payments.findByRequestIdOrderByIdAsc(r.getId()).stream()
                                .map(PaymentView::of)
                                .toList();
        return new FeeRequestView(
                r.getId(),
                r.atlasRef(),
                r.title(),
                r.getLegalNumber() == null ? FeeInvoiceRequest.NOT_AN_INVOICE : null,
                r.getDossierId(),
                r.getAccountId(),
                r.getPeriod(),
                r.getMandateId(),
                r.getKind(),
                r.getCreditedRequestId(),
                r.getStatus(),
                r.getPayer(),
                r.getSharePercent(),
                r.getSalePriceCents(),
                PartyView.of(r.getBillingParty()),
                r.getLines().stream().map(LineView::of).toList(),
                r.getTotalHtCents(),
                r.getTotalTvaCents(),
                r.getTotalTtcCents(),
                r.getPaidCents(),
                credited,
                remaining,
                r.getReason(),
                r.getLegalNumber(),
                r.getIssuedAt(),
                r.getValidatedAt(),
                r.getCancelReason(),
                outbox.replacedSoftware(r).orElse(null),
                paid);
    }

    /** Parts demandées, sinon celles du mandat (partagé : moitié chacun), sinon un seul payeur. */
    private static List<Share> shares(List<Share> asked, Dossier dossier, MandateEntity mandate, Long partyId) {
        if (asked != null && !asked.isEmpty()) {
            int total = 0;
            Set<String> seen = new HashSet<>();
            List<Share> clean = new ArrayList<>();
            for (Share s : asked) {
                String payer = s.payer() == null ? null : s.payer().toUpperCase(Locale.ROOT);
                if (payer == null || !PAYERS.contains(payer) || !seen.add(payer)) {
                    throw bad("PAYER_INVALID: payeur attendu SELLER ou BUYER, une fois chacun.");
                }
                if (s.percent() == null || s.percent() <= 0 || s.percent() > 100) {
                    throw bad("SHARE_INVALID: part entre 1 et 100 %.");
                }
                total += s.percent();
                clean.add(new Share(payer, s.percent(), s.billingPartyId()));
            }
            if (total != 100) {
                throw bad("SHARES_NOT_100: les parts doivent faire 100 %.");
            }
            return clean;
        }
        if (mandate == null) {
            // Sans mandat Atlas, le payeur est le client du dossier : le propriétaire pour un
            // mandat papier ou verbal, sinon l'acquéreur ou le locataire.
            String type = dossier.getCaseType() == null ? "" : dossier.getCaseType();
            String client = type.startsWith("CRM_MANDATE") ? "SELLER" : "BUYER";
            return List.of(new Share(client, 100, partyId));
        }
        String payer = mandate.getCommissionPayer();
        if ("SHARED".equals(payer)) {
            return List.of(new Share("SELLER", 50, partyId), new Share("BUYER", 50, null));
        }
        return List.of(new Share(payer != null && PAYERS.contains(payer) ? payer : null, 100, partyId));
    }

    /**
     * Honoraire HT du mandat, en centimes : pourcentage du prix final, ou forfait. La valeur du
     * mandat est lue hors taxes (à confirmer, voir SF-25 § 14).
     */
    private static long commissionHt(MandateEntity mandate, Long salePriceCents) {
        if (mandate == null || mandate.getCommissionValue() == null) {
            return 0;
        }
        if ("PERCENT".equals(mandate.getCommissionKind())) {
            if (salePriceCents == null) {
                throw bad("SALE_PRICE_REQUIRED: saisissez le prix final, base des honoraires.");
            }
            return FeeAmounts.percentOf(salePriceCents, mandate.getCommissionValue());
        }
        return FeeAmounts.cents(mandate.getCommissionValue());
    }

    private static boolean rental(Dossier dossier) {
        String type = dossier.getCaseType() == null ? "" : dossier.getCaseType();
        return type.contains("RENT") || type.contains("LOCATION");
    }

    private static FeeKind feeKind(MandateEntity mandate, Dossier dossier) {
        if (!"PERCENT".equals(mandate.getCommissionKind())) {
            return FeeKind.FLAT_FEE;
        }
        return rental(dossier) ? FeeKind.RENTAL_COMMISSION : FeeKind.SALE_COMMISSION;
    }

    private static String label(
            MandateEntity mandate, Dossier dossier, Share share, boolean split) {
        StringBuilder s = new StringBuilder("Honoraires d'agence");
        if ("PERCENT".equals(mandate.getCommissionKind())) {
            s.append(" : ")
                    .append(
                            mandate.getCommissionValue()
                                    .stripTrailingZeros()
                                    .toPlainString()
                                    .replace('.', ','))
                    .append(rental(dossier) ? " % du loyer" : " % du prix de vente");
        } else {
            s.append(" : forfait");
        }
        if (split) {
            s.append(" (part ")
                    .append("SELLER".equals(share.payer()) ? "vendeur" : "acquéreur")
                    .append(", ")
                    .append(share.percent())
                    .append(" %)");
        }
        return s.toString();
    }

    private static List<FeeInvoiceLine> lines(List<LineInput> in) {
        List<FeeInvoiceLine> out = new ArrayList<>();
        for (LineInput l : in) {
            if (l == null || l.unitHtCents() == null || l.tvaRate() == null) {
                throw bad("LINE_INCOMPLETE: chaque ligne a un montant HT et un taux de TVA.");
            }
            try {
                out.add(
                        new FeeInvoiceLine(
                                l.label(),
                                l.feeKind(),
                                l.quantity() == null ? 1 : l.quantity(),
                                l.unitHtCents(),
                                l.tvaRate(),
                                null));
            } catch (IllegalArgumentException e) {
                throw bad(e.getMessage());
            }
        }
        return out;
    }

    static ResponseStatusException bad(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
