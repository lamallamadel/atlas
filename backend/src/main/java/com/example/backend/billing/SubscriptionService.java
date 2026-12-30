package com.example.backend.billing;

import com.example.backend.branding.AgencyBrandService;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.referral.ReferralCreditService;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.TeamDirectoryService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Abonnement des agences (lot 5) : essai de 14 jours, offre par utilisateur en quatre niveaux
 * (Essentiel, Agence, Premium, Réseau ; grille du 2026-12-29), paiement par carte (Stripe) ou par
 * virement sur facture, délai de grâce puis lecture seule. L'agence ne perd jamais ses données, et
 * ses annonces restent en ligne.
 */
@Service
public class SubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);

    /** Stripe exige une fin d'essai au moins 48 h après la création de la page de paiement. */
    static final long STRIPE_MIN_TRIAL_HOURS = 49;

    /** Un niveau tel que l'écran Abonnement le présente : prix par utilisateur et quotas. */
    public record PlanOffer(
            Plan plan,
            String label,
            long seatMonthlyHtCents,
            long seatAnnualMonthlyHtCents,
            PlanLimits limits) {}

    public record OpenInvoice(
            Long id,
            String number,
            long amountTtcCents,
            LocalDateTime dueAt,
            PaymentMethod method,
            LocalDateTime periodStart) {}

    public record TransferDetails(String holder, String bankName, String rib, String swift) {}

    public record InvoiceRow(
            Long id,
            String number,
            InvoiceStatus status,
            String planLabel,
            BillingPeriod period,
            LocalDateTime periodStart,
            LocalDateTime periodEnd,
            long amountTtcCents,
            PaymentMethod method,
            LocalDateTime issuedAt,
            LocalDateTime dueAt,
            LocalDateTime paidAt) {}

    /**
     * Écran Abonnement.
     *
     * @param members membres actifs connus (null si l'annuaire n'est pas joignable)
     */
    public record View(
            SubscriptionAccess.State state,
            Plan plan,
            BillingPeriod period,
            PaymentMethod method,
            /** Utilisateurs payés ; null sans offre ou avec un accès offert. */
            Integer seats,
            Integer members,
            LocalDateTime trialEndsAt,
            LocalDateTime paidUntil,
            LocalDateTime coveredUntil,
            LocalDateTime readOnlyFrom,
            boolean cancelAtPeriodEnd,
            OpenInvoice openInvoice,
            TransferDetails transfer,
            boolean cardAvailable,
            boolean transferAvailable,
            boolean canManage,
            List<PlanOffer> plans,
            int annualDiscountPercent,
            int tvaPercent,
            int graceDays,
            /** Offre fondateur ouverte : choisir maintenant donne droit au prix fondateur. */
            boolean founderOfferOpen,
            /** Fin du prix fondateur de l'agence, null si elle n'y a pas droit. */
            LocalDateTime founderUntil,
            int founderDiscountPercent,
            /** Places du prix fondateur encore libres, sur {@link Plan#FOUNDER_MAX_AGENCIES}. */
            int founderPlacesLeft) {}

    /** Choix d'une offre : niveau, durée, nombre d'utilisateurs payés, moyen de paiement. */
    public record Choice(Plan plan, BillingPeriod period, Integer seats, PaymentMethod method) {}

    /** Réponse au choix d'une offre : écran à jour, ou page de paiement Stripe à ouvrir. */
    public record ChoiceResult(View view, String checkoutUrl) {}

    /** Ligne de l'écran plateforme. */
    public record PlatformRow(
            String orgId,
            String agencyName,
            SubscriptionAccess.State state,
            SubscriptionStatus status,
            Plan plan,
            BillingPeriod period,
            PaymentMethod method,
            LocalDateTime coveredUntil,
            boolean cancelAtPeriodEnd,
            OpenInvoice openInvoice) {}

    private final AgencySubscriptionRepository subscriptions;
    private final AgencyInvoiceRepository invoices;
    private final InvoiceService invoiceService;
    private final OrganizationRepository organizations;
    private final AgencyBrandService brands;
    private final TeamDirectoryService team;
    private final StripeClient stripe;
    private final BillingSettings settings;
    private final ApplicationEventPublisher events;
    private final ReferralCreditService referralCredits;
    private final FounderOffer founderOffer;
    private final AgencyPlan agencyPlan;
    private final java.time.Clock clock;

    public SubscriptionService(
            AgencySubscriptionRepository subscriptions,
            AgencyInvoiceRepository invoices,
            InvoiceService invoiceService,
            OrganizationRepository organizations,
            AgencyBrandService brands,
            TeamDirectoryService team,
            StripeClient stripe,
            BillingSettings settings,
            ApplicationEventPublisher events,
            ReferralCreditService referralCredits,
            FounderOffer founderOffer,
            AgencyPlan agencyPlan,
            Optional<java.time.Clock> clock) {
        this.subscriptions = subscriptions;
        this.invoices = invoices;
        this.invoiceService = invoiceService;
        this.organizations = organizations;
        this.brands = brands;
        this.team = team;
        this.stripe = stripe;
        this.settings = settings;
        this.events = events;
        this.referralCredits = referralCredits;
        this.founderOffer = founderOffer;
        this.agencyPlan = agencyPlan;
        this.clock = clock.orElse(java.time.Clock.systemDefaultZone());
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    // ── Accès ─────────────────────────────────────────────────────────────────

    /**
     * Accès de l'agence, sans rien écrire : une agence sans ligne d'abonnement (créée après la mise
     * en service) est en essai depuis la création de son organisation.
     */
    @Transactional(readOnly = true)
    public SubscriptionAccess access(String orgId) {
        if (orgId == null) {
            return SubscriptionAccess.complimentary();
        }
        Optional<AgencySubscriptionEntity> sub = subscriptions.findByOrgId(orgId);
        if (sub.isPresent()) {
            return access(sub.get());
        }
        if (settings.isComplimentaryOrg(orgId)) {
            return SubscriptionAccess.complimentary();
        }
        return organizations
                .findByOrgId(orgId)
                .filter(SubscriptionService::billable)
                .map(
                        o ->
                                SubscriptionAccess.of(
                                        SubscriptionStatus.TRIAL,
                                        trialEnd(o),
                                        null,
                                        now(),
                                        settings.graceDays()))
                // Organisation inconnue (tests, jeux de données) : rien à facturer.
                .orElse(SubscriptionAccess.complimentary());
    }

    /**
     * Agences seulement : ni les propriétaires particuliers, ni l'organisation de la plateforme.
     */
    static boolean billable(OrganizationEntity o) {
        return !o.isOwner() && !OrganizationEntity.TYPE_PLATFORM.equals(o.getOrgType());
    }

    SubscriptionAccess access(AgencySubscriptionEntity s) {
        return SubscriptionAccess.of(
                s.getStatus(), s.getTrialEndsAt(), s.getPaidUntil(), now(), settings.graceDays());
    }

    /** Refuse toute écriture à une agence en lecture seule (402). */
    public void requireWritable(String orgId) {
        if (!access(orgId).canWrite()) {
            throw readOnly();
        }
    }

    static ResponseStatusException readOnly() {
        return new ResponseStatusException(
                HttpStatus.PAYMENT_REQUIRED,
                "SUBSCRIPTION_READ_ONLY: votre agence est en lecture seule faute d'abonnement payé."
                        + " Vos données et vos annonces restent en ligne ; réglez l'abonnement"
                        + " (Paramètres → Abonnement) pour reprendre.");
    }

    /** Utilisateurs autorisés ; null = pas de limite (essai, accès offert). */
    @Transactional(readOnly = true)
    public Integer seatLimit(String orgId) {
        return subscriptions
                .findByOrgId(orgId)
                .filter(
                        s ->
                                s.getStatus() != SubscriptionStatus.COMPLIMENTARY
                                        && s.getPlan() != null)
                .map(AgencySubscriptionEntity::getSeats)
                .orElse(null);
    }

    /** État pour le bandeau : aucune écriture, aucun appel à l'annuaire. */
    public record StatusView(
            SubscriptionAccess.State state,
            LocalDateTime coveredUntil,
            LocalDateTime readOnlyFrom,
            boolean cancelAtPeriodEnd,
            boolean hasPlan) {}

    @Transactional(readOnly = true)
    public StatusView status(String orgId) {
        SubscriptionAccess a = access(orgId);
        Optional<AgencySubscriptionEntity> s = subscriptions.findByOrgId(orgId);
        return new StatusView(
                a.state(),
                a.coveredUntil(),
                a.readOnlyFrom(),
                s.map(AgencySubscriptionEntity::isCancelAtPeriodEnd).orElse(false),
                s.map(x -> x.getPlan() != null).orElse(false));
    }

    // ── Écran agence ──────────────────────────────────────────────────────────

    @Transactional
    public View view(String orgId) {
        return view(subscription(orgId));
    }

    @Transactional(readOnly = true)
    public List<InvoiceRow> invoiceRows(String orgId) {
        return invoices.findByOrgIdOrderByIssuedAtDescIdDesc(orgId).stream()
                .filter(i -> i.getStatus() != InvoiceStatus.VOID)
                .map(SubscriptionService::row)
                .toList();
    }

    @Transactional(readOnly = true)
    public AgencyInvoiceEntity invoice(String orgId, Long invoiceId) {
        return invoices.findById(invoiceId)
                .filter(i -> orgId == null || i.getOrgId().equals(orgId))
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Facture introuvable"));
    }

    /** Ligne existante, ou essai ouvert maintenant (14 jours depuis la création de l'agence). */
    AgencySubscriptionEntity subscription(String orgId) {
        return subscriptions
                .findByOrgId(orgId)
                .orElseGet(
                        () -> {
                            AgencySubscriptionEntity s = new AgencySubscriptionEntity();
                            s.setOrgId(orgId);
                            OrganizationEntity org = organizations.findByOrgId(orgId).orElse(null);
                            if (settings.isComplimentaryOrg(orgId)) {
                                s.setStatus(SubscriptionStatus.COMPLIMENTARY);
                                s.setTrialEndsAt(now());
                            } else {
                                s.setStatus(SubscriptionStatus.TRIAL);
                                s.setTrialEndsAt(
                                        org != null
                                                ? trialEnd(org)
                                                : now().plusDays(settings.trialDays()));
                            }
                            return subscriptions.save(s);
                        });
    }

    /** Ouvre l'essai d'une agence qui vient d'être créée par l'équipe Atlas. */
    @Transactional
    public void openTrial(String orgId) {
        subscription(orgId);
    }

    /** Ligne d'une agence dans le suivi de la plateforme ; null si elle n'est pas facturable. */
    @Transactional(readOnly = true)
    public PlatformRow platformRow(String orgId) {
        return platformRows().stream()
                .filter(r -> r.orgId().equals(orgId))
                .findFirst()
                .orElse(null);
    }

    private LocalDateTime trialEnd(OrganizationEntity org) {
        LocalDateTime start = org.getCreatedAt() != null ? org.getCreatedAt() : now();
        return start.plusDays(settings.trialDays());
    }

    View view(AgencySubscriptionEntity s) {
        SubscriptionAccess a = access(s);
        Integer members = null;
        try {
            TeamDirectoryService.Team t = team.team(s.getOrgId());
            if (t.authoritative()) {
                members = t.members().size();
            }
        } catch (RuntimeException e) {
            log.debug("Annuaire indisponible pour {} : {}", s.getOrgId(), e.getMessage());
        }
        OpenInvoice open = openInvoice(s.getOrgId());
        BillingSettings.Bank bank = settings.bank();
        boolean showTransfer =
                bank.configured() && open != null && open.method() == PaymentMethod.TRANSFER;
        int places = founderOffer.placesLeft();
        return new View(
                a.state(),
                s.getPlan(),
                s.getBillingPeriod(),
                s.getPaymentMethod(),
                s.getPlan() == null || s.getStatus() == SubscriptionStatus.COMPLIMENTARY
                        ? null
                        : s.getSeats(),
                members,
                s.getTrialEndsAt(),
                s.getPaidUntil(),
                a.coveredUntil(),
                a.readOnlyFrom(),
                s.isCancelAtPeriodEnd(),
                open,
                showTransfer
                        ? new TransferDetails(
                                bank.holder(), bank.bankName(), bank.rib(), bank.swift())
                        : null,
                settings.cardAvailable(),
                bank.configured(),
                AccessPolicy.isAdmin(),
                offers(),
                Plan.ANNUAL_DISCOUNT_PERCENT,
                Plan.TVA_PERCENT,
                settings.graceDays(),
                founderOfferOpenFor(s, places),
                s.getFounderUntil(),
                Plan.FOUNDER_DISCOUNT_PERCENT,
                places);
    }

    /** Choisir maintenant donnerait le prix fondateur à cette agence. */
    private boolean founderOfferOpenFor(AgencySubscriptionEntity s, int placesLeft) {
        return settings.founderOfferOpen() && s.getFounderUntil() == null && placesLeft > 0;
    }

    /** La période qui commence à {@code start} est au prix fondateur. */
    static boolean founderAt(AgencySubscriptionEntity s, LocalDateTime start) {
        return s.getFounderUntil() != null && start != null && start.isBefore(s.getFounderUntil());
    }

    /** Mois de prix fondateur qui restent à partir de {@code start} (arrondi au mois entamé). */
    static int founderMonthsLeft(AgencySubscriptionEntity s, LocalDateTime start) {
        if (!founderAt(s, start)) {
            return 0;
        }
        long months = java.time.temporal.ChronoUnit.MONTHS.between(start, s.getFounderUntil());
        if (start.plusMonths(months).isBefore(s.getFounderUntil())) {
            months++;
        }
        return (int) Math.min(Plan.FOUNDER_MONTHS, Math.max(1, months));
    }

    /** Début de la première période payée : fin de la couverture (essai), ou maintenant. */
    private LocalDateTime nextPeriodStart(AgencySubscriptionEntity s) {
        LocalDateTime now = now();
        LocalDateTime covered = access(s).coveredUntil();
        return covered == null || covered.isBefore(now) ? now : covered;
    }

    /**
     * Premier choix d'offre pendant l'offre fondateur : 12 mois à moitié prix à partir de la
     * première période payée, tant qu'il reste une des {@link Plan#FOUNDER_MAX_AGENCIES} places.
     * Une agence qui a déjà eu une offre, ou déjà un prix fondateur, n'en reçoit pas d'autre.
     */
    private void grantFounderIfOpen(AgencySubscriptionEntity s) {
        if (settings.founderOfferOpen()
                && s.getFounderUntil() == null
                && s.getPlan() == null
                && founderOffer.take()) {
            s.setFounderUntil(nextPeriodStart(s).plusMonths(Plan.FOUNDER_MONTHS));
            subscriptions.save(s);
        }
    }

    static List<PlanOffer> offers() {
        return Arrays.stream(Plan.values())
                .map(
                        p ->
                                new PlanOffer(
                                        p,
                                        p.label(),
                                        p.seatMonthlyCents(),
                                        p.seatAnnualMonthlyCents(),
                                        PlanLimits.of(p)))
                .toList();
    }

    private OpenInvoice openInvoice(String orgId) {
        return invoices.findByOrgIdAndStatus(orgId, InvoiceStatus.OPEN).stream()
                .min(java.util.Comparator.comparing(AgencyInvoiceEntity::getDueAt))
                .map(SubscriptionService::open)
                .orElse(null);
    }

    static OpenInvoice open(AgencyInvoiceEntity i) {
        return new OpenInvoice(
                i.getId(),
                i.getNumber(),
                i.getAmountTtcCents(),
                i.getDueAt(),
                i.getPaymentMethod(),
                i.getPeriodStart());
    }

    static InvoiceRow row(AgencyInvoiceEntity i) {
        return new InvoiceRow(
                i.getId(),
                i.getNumber(),
                i.getStatus(),
                i.getPlan().label(),
                i.getBillingPeriod(),
                i.getPeriodStart(),
                i.getPeriodEnd(),
                i.getAmountTtcCents(),
                i.getPaymentMethod(),
                i.getIssuedAt(),
                i.getDueAt(),
                i.getPaidAt());
    }

    // ── Choix de l'offre, résiliation ─────────────────────────────────────────

    @Transactional
    public ChoiceResult choose(String orgId, Choice choice) {
        requireAdmin();
        if (choice == null
                || choice.plan() == null
                || choice.period() == null
                || choice.method() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "CHOICE_INCOMPLETE: choisissez un niveau, une durée et un moyen de paiement.");
        }
        // Sans nombre d'utilisateurs : les membres actifs de l'agence, au moins un.
        int seats = choice.seats() != null ? choice.seats() : activeMembers(orgId);
        Pricing.Quote quote;
        try {
            quote = Pricing.quote(choice.plan(), choice.period(), seats);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        AgencySubscriptionEntity s = subscription(orgId);
        if (s.getStatus() == SubscriptionStatus.COMPLIMENTARY) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "COMPLIMENTARY: l'accès de votre agence est offert, rien à payer.");
        }
        requireSeats(orgId, seats);
        grantFounderIfOpen(s);
        return choice.method() == PaymentMethod.CARD
                ? chooseCard(s, quote)
                : chooseTransfer(s, quote);
    }

    private int activeMembers(String orgId) {
        try {
            TeamDirectoryService.Team t = team.team(orgId);
            if (t.authoritative()) {
                return Math.max(1, t.members().size());
            }
        } catch (RuntimeException e) {
            log.debug("Annuaire indisponible, un utilisateur par défaut : {}", e.getMessage());
        }
        return 1;
    }

    private void requireSeats(String orgId, int seats) {
        try {
            TeamDirectoryService.Team t = team.team(orgId);
            if (t.authoritative() && t.members().size() > seats) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "SEATS_TOO_FEW: votre agence compte "
                                + t.members().size()
                                + " membres actifs. Choisissez au moins "
                                + t.members().size()
                                + " utilisateurs, ou désactivez des comptes dans Équipe.");
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (RuntimeException e) {
            log.debug("Annuaire indisponible, nombre de membres non vérifié : {}", e.getMessage());
        }
    }

    private ChoiceResult chooseTransfer(AgencySubscriptionEntity s, Pricing.Quote quote) {
        if (!settings.bank().configured()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "TRANSFER_UNAVAILABLE: le paiement par virement n'est pas encore ouvert.");
        }
        stopStripeRenewal(s);
        apply(s, quote, PaymentMethod.TRANSFER);
        s.setCancelAtPeriodEnd(false);
        if (s.getStatus() != SubscriptionStatus.ACTIVE) {
            s.setStatus(SubscriptionStatus.ACTIVE);
        }
        voidOpenInvoices(s.getOrgId());
        issueNextTransferInvoice(s, true);
        subscriptions.save(s);
        return new ChoiceResult(view(s), null);
    }

    /**
     * Facture de la prochaine période : elle commence à la fin de la couverture (essai ou période
     * payée), ou maintenant si l'agence n'est plus couverte. Échéance = début de la période ; le
     * délai de grâce court ensuite. {@code force} : émise même si l'échéance est lointaine.
     */
    private AgencyInvoiceEntity issueNextTransferInvoice(
            AgencySubscriptionEntity s, boolean force) {
        LocalDateTime now = now();
        LocalDateTime start = nextPeriodStart(s);
        if (!force && start.isAfter(now.plusDays(settings.renewalNoticeDays()))) {
            return null;
        }
        Pricing.Quote base =
                Pricing.quote(
                        s.getPlan(),
                        s.getBillingPeriod(),
                        Math.max(1, s.getSeats()),
                        founderAt(s, start));
        // Mois offerts du parrainage (SF-14) : lignes négatives, TVA recalculée.
        ReferralCreditService.Applied credits = referralCredits.forInvoice(s.getOrgId(), base);
        Pricing.Quote quote = credits.quote();
        // Plus couverte : une semaine pour payer (l'accès reste en lecture seule jusqu'au
        // paiement).
        LocalDateTime due = start.equals(now) ? now.plusDays(7) : start;
        AgencyInvoiceEntity invoice =
                invoiceService.issue(s.getOrgId(), quote, PaymentMethod.TRANSFER, start, due, now);
        referralCredits.markApplied(credits, invoice.getId());
        events.publishEvent(
                AgencyAlert.of(
                        s.getOrgId(),
                        "Facture " + invoice.getNumber() + " à régler",
                        "Abonnement Atlas "
                                + quote.plan().label()
                                + " : "
                                + InvoiceService.money(invoice.getAmountTtcCents())
                                + " TTC par virement avant le "
                                + invoice.getDueAt()
                                        .toLocalDate()
                                        .format(
                                                java.time.format.DateTimeFormatter.ofPattern(
                                                        "dd/MM/yyyy"))
                                + ".",
                        "/pro/parametres/abonnement"));
        return invoice;
    }

    private ChoiceResult chooseCard(AgencySubscriptionEntity s, Pricing.Quote quote) {
        if (!settings.cardAvailable()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "CARD_UNAVAILABLE: le paiement par carte n'est pas encore ouvert.");
        }
        if (s.getStripeCustomerId() == null) {
            var brand = brands.brand(s.getOrgId()).orElse(null);
            s.setStripeCustomerId(
                    stripe.createCustomer(
                            brand != null ? brand.email() : null,
                            brand != null ? brand.name() : s.getOrgId(),
                            s.getOrgId()));
            subscriptions.save(s);
        }
        Map<String, String> p = new LinkedHashMap<>();
        p.put("mode", "subscription");
        p.put("customer", s.getStripeCustomerId());
        p.put("client_reference_id", s.getOrgId());
        p.put("locale", "fr");
        p.put("line_items[0][quantity]", "1");
        p.put("line_items[0][price_data][currency]", settings.stripeCurrency());
        p.put("line_items[0][price_data][unit_amount]", String.valueOf(quote.ttcCents()));
        p.put(
                "line_items[0][price_data][recurring][interval]",
                quote.period() == BillingPeriod.ANNUAL ? "year" : "month");
        p.put(
                "line_items[0][price_data][product_data][name]",
                "Atlas "
                        + quote.plan().label()
                        + " — "
                        + quote.seats()
                        + (quote.seats() > 1 ? " utilisateurs" : " utilisateur")
                        + " (TTC)");
        Map<String, String> metadata =
                Map.of(
                        "org_id", s.getOrgId(),
                        "plan", quote.plan().name(),
                        "period", quote.period().name(),
                        "seats", String.valueOf(quote.seats()));
        metadata.forEach(
                (k, v) -> {
                    p.put("metadata[" + k + "]", v);
                    p.put("subscription_data[metadata][" + k + "]", v);
                });
        // Déjà couverte (essai, virement payé) : la carte est enregistrée maintenant, le premier
        // prélèvement a lieu à la fin de la couverture.
        LocalDateTime covered = access(s).coveredUntil();
        if (covered != null && covered.isAfter(now().plusHours(STRIPE_MIN_TRIAL_HOURS))) {
            p.put("subscription_data[trial_end]", String.valueOf(covered.toEpochSecond(offset())));
        }
        // Prix fondateur : le prix Stripe reste le prix public, un coupon retire la remise sur les
        // prélèvements mensuels qui restent dans les 12 mois, ou sur la première année.
        int founderMonths = founderMonthsLeft(s, nextPeriodStart(s));
        if (founderMonths > 0) {
            p.put(
                    "discounts[0][coupon]",
                    stripe.createFounderCoupon(
                            Plan.FOUNDER_DISCOUNT_PERCENT,
                            quote.period() == BillingPeriod.ANNUAL ? null : founderMonths));
        }
        String base = settings.publicBaseUrl();
        p.put("success_url", base + "/pro/parametres/abonnement?paiement=ok");
        p.put("cancel_url", base + "/pro/parametres/abonnement?paiement=annule");
        StripeClient.CheckoutSession session = stripe.createCheckout(p);
        return new ChoiceResult(view(s), session.url());
    }

    private static ZoneOffset offset() {
        return java.time.ZoneId.systemDefault().getRules().getOffset(java.time.Instant.now());
    }

    private void apply(AgencySubscriptionEntity s, Pricing.Quote quote, PaymentMethod method) {
        s.setPlan(quote.plan());
        s.setBillingPeriod(quote.period());
        s.setSeats(quote.seats());
        s.setExtraUsers(0);
        s.setPaymentMethod(method);
        agencyPlan.forget(s.getOrgId());
    }

    private void stopStripeRenewal(AgencySubscriptionEntity s) {
        if (s.getStripeSubscriptionId() != null && settings.cardAvailable()) {
            stripe.setCancelAtPeriodEnd(s.getStripeSubscriptionId(), true);
        }
        s.setStripeSubscriptionId(null);
    }

    private void voidOpenInvoices(String orgId) {
        for (AgencyInvoiceEntity i : invoices.findByOrgIdAndStatus(orgId, InvoiceStatus.OPEN)) {
            i.setStatus(InvoiceStatus.VOID);
            invoices.save(i);
            referralCredits.release(i.getId());
        }
    }

    /** Résiliation à la fin de la période couverte ; les factures à venir sont annulées. */
    @Transactional
    public View cancel(String orgId) {
        requireAdmin();
        AgencySubscriptionEntity s = subscription(orgId);
        if (s.getPlan() == null || s.getStatus() == SubscriptionStatus.COMPLIMENTARY) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "NOTHING_TO_CANCEL: aucun abonnement en cours.");
        }
        if (s.getStripeSubscriptionId() != null) {
            stripe.setCancelAtPeriodEnd(s.getStripeSubscriptionId(), true);
        }
        voidOpenInvoices(orgId);
        s.setCancelAtPeriodEnd(true);
        s.setStatus(SubscriptionStatus.CANCELLED);
        subscriptions.save(s);
        return view(s);
    }

    /** Annule la résiliation tant que la période n'est pas finie. */
    @Transactional
    public View resume(String orgId) {
        requireAdmin();
        AgencySubscriptionEntity s = subscription(orgId);
        if (s.getStatus() != SubscriptionStatus.CANCELLED || s.getPlan() == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "NOT_CANCELLED: l'abonnement n'est pas résilié.");
        }
        if (s.getStripeSubscriptionId() != null) {
            stripe.setCancelAtPeriodEnd(s.getStripeSubscriptionId(), false);
        }
        s.setCancelAtPeriodEnd(false);
        s.setStatus(SubscriptionStatus.ACTIVE);
        if (s.getPaymentMethod() == PaymentMethod.TRANSFER) {
            issueNextTransferInvoice(s, true);
        }
        subscriptions.save(s);
        return view(s);
    }

    private static void requireAdmin() {
        if (!AccessPolicy.isAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "ADMIN_ONLY: seul l'administrateur de l'agence gère l'abonnement.");
        }
    }

    // ── Plateforme ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<PlatformRow> platformRows() {
        Map<String, AgencySubscriptionEntity> byOrg =
                subscriptions.findAllByOrderByOrgIdAsc().stream()
                        .collect(
                                Collectors.toMap(
                                        AgencySubscriptionEntity::getOrgId,
                                        Function.identity(),
                                        (a, b) -> a,
                                        LinkedHashMap::new));
        // Toutes les agences, même celles qui n'ont jamais ouvert l'écran Abonnement.
        java.util.Set<String> orgIds = new java.util.TreeSet<>(byOrg.keySet());
        organizations.findAll().stream()
                .filter(SubscriptionService::billable)
                .map(OrganizationEntity::getOrgId)
                .forEach(orgIds::add);
        Map<String, String> names =
                brands.brands(orgIds).entrySet().stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().name()));
        Map<String, AgencyInvoiceEntity> open =
                invoices.findByStatusOrderByDueAtAsc(InvoiceStatus.OPEN).stream()
                        .collect(
                                Collectors.toMap(
                                        AgencyInvoiceEntity::getOrgId,
                                        Function.identity(),
                                        (a, b) -> a));
        List<PlatformRow> rows = new ArrayList<>();
        for (String orgId : orgIds) {
            AgencySubscriptionEntity s = byOrg.get(orgId);
            SubscriptionAccess a = s != null ? access(s) : access(orgId);
            AgencyInvoiceEntity i = open.get(orgId);
            SubscriptionStatus status =
                    s != null
                            ? s.getStatus()
                            : a.state() == SubscriptionAccess.State.COMPLIMENTARY
                                    ? SubscriptionStatus.COMPLIMENTARY
                                    : SubscriptionStatus.TRIAL;
            rows.add(
                    new PlatformRow(
                            orgId,
                            names.getOrDefault(orgId, orgId),
                            a.state(),
                            status,
                            s == null ? null : s.getPlan(),
                            s == null ? null : s.getBillingPeriod(),
                            s == null ? null : s.getPaymentMethod(),
                            a.coveredUntil(),
                            s != null && s.isCancelAtPeriodEnd(),
                            i == null ? null : open(i)));
        }
        return rows;
    }

    /** Virement reçu : la facture est payée et la période couverte. */
    @Transactional
    public PlatformRow markPaid(Long invoiceId, String reference, java.time.LocalDate paidOn) {
        AgencyInvoiceEntity i = invoice(null, invoiceId);
        if (i.getStatus() != InvoiceStatus.OPEN) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "INVOICE_NOT_OPEN: cette facture n'est pas à payer.");
        }
        String ref = reference == null ? null : reference.trim();
        if (ref == null || ref.isEmpty() || ref.length() > 128) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "REFERENCE_REQUIRED: indiquez la référence du virement reçu.");
        }
        LocalDateTime paidAt = paidOn == null ? now() : paidOn.atStartOfDay();
        if (paidAt.isAfter(now())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "PAID_IN_FUTURE: la date de réception est dans le futur.");
        }
        i.setStatus(InvoiceStatus.PAID);
        i.setPaidAt(paidAt);
        i.setPaymentReference(ref);
        invoices.save(i);
        AgencySubscriptionEntity s = subscription(i.getOrgId());
        cover(s, i.getPeriodEnd());
        if (s.getStatus() == SubscriptionStatus.TRIAL) {
            s.setStatus(SubscriptionStatus.ACTIVE);
        }
        subscriptions.save(s);
        events.publishEvent(
                new InvoicePaidEvent(
                        i.getOrgId(),
                        i.getId(),
                        i.getBillingPeriod(),
                        i.getAmountHtCents(),
                        paidAt));
        events.publishEvent(
                AgencyAlert.of(
                        s.getOrgId(),
                        "Paiement reçu",
                        "Votre virement pour la facture " + i.getNumber() + " est arrivé. Merci !",
                        "/pro/parametres/abonnement"));
        return platformRows().stream()
                .filter(r -> r.orgId().equals(s.getOrgId()))
                .findFirst()
                .orElseThrow();
    }

    private static void cover(AgencySubscriptionEntity s, LocalDateTime until) {
        if (s.getPaidUntil() == null || until.isAfter(s.getPaidUntil())) {
            s.setPaidUntil(until);
        }
    }

    @Transactional
    public PlatformRow setComplimentary(String orgId, boolean complimentary) {
        AgencySubscriptionEntity s = subscription(orgId);
        if (complimentary) {
            stopStripeRenewal(s);
            voidOpenInvoices(orgId);
            s.setStatus(SubscriptionStatus.COMPLIMENTARY);
        } else if (s.getStatus() == SubscriptionStatus.COMPLIMENTARY) {
            // Fin de l'accès offert : nouvel essai, pour laisser le temps de choisir une offre.
            s.setStatus(
                    s.getPlan() != null && s.getPaidUntil() != null
                            ? SubscriptionStatus.ACTIVE
                            : SubscriptionStatus.TRIAL);
            LocalDateTime trial = now().plusDays(settings.trialDays());
            if (s.getTrialEndsAt() == null || s.getTrialEndsAt().isBefore(trial)) {
                s.setTrialEndsAt(trial);
            }
        }
        subscriptions.save(s);
        return platformRows().stream()
                .filter(r -> r.orgId().equals(orgId))
                .findFirst()
                .orElseThrow();
    }

    // ── Stripe ────────────────────────────────────────────────────────────────

    /** Page de paiement validée : l'offre choisie s'applique, la carte prend le relais. */
    @Transactional
    public void onCheckoutCompleted(
            String orgId, String customerId, String subscriptionId, Map<String, String> metadata) {
        if (orgId == null) {
            return;
        }
        AgencySubscriptionEntity s = subscription(orgId);
        Plan plan = parse(Plan.class, metadata.get("plan"));
        BillingPeriod period = parse(BillingPeriod.class, metadata.get("period"));
        if (plan == null || period == null) {
            log.warn("Paiement Stripe de {} sans offre dans les métadonnées", orgId);
            return;
        }
        // Pages de paiement ouvertes avant la grille par utilisateur : pas de « seats », l'agence
        // garde son nombre d'utilisateurs, au moins un.
        int seats = parseInt(metadata.get("seats"));
        if (seats < 1) {
            seats = Math.max(1, s.getSeats());
        }
        String previous = s.getStripeSubscriptionId();
        if (previous != null && !previous.equals(subscriptionId)) {
            // Changement d'offre : l'ancien abonnement s'arrête à la fin de sa période.
            stripe.setCancelAtPeriodEnd(previous, true);
        }
        voidOpenInvoices(orgId);
        apply(s, Pricing.quote(plan, period, Math.min(seats, Plan.MAX_SEATS)), PaymentMethod.CARD);
        s.setStripeCustomerId(customerId != null ? customerId : s.getStripeCustomerId());
        s.setStripeSubscriptionId(subscriptionId);
        s.setCancelAtPeriodEnd(false);
        s.setStatus(SubscriptionStatus.ACTIVE);
        subscriptions.save(s);
    }

    /**
     * Brouillon de renouvellement par carte (SF-14) : les mois offerts du parrainage sont crédités
     * sur le solde client Stripe, que Stripe déduit de cette facture quand il la finalise (après
     * remise fondateur et TVA). Rejouable : clé d'idempotence par facture Stripe, et les mois
     * crédités ne sont plus « acquis ».
     */
    @Transactional
    public void onInvoiceCreated(
            String stripeInvoiceId,
            String subscriptionId,
            String billingReason,
            String status,
            LocalDateTime periodStart) {
        if (!"subscription_cycle".equals(billingReason) || !"draft".equals(status)) {
            return;
        }
        AgencySubscriptionEntity s =
                subscriptions.findByStripeSubscriptionId(subscriptionId).orElse(null);
        if (s == null || s.getPlan() == null || s.getStripeCustomerId() == null) {
            return;
        }
        Pricing.Quote base =
                Pricing.quote(
                        s.getPlan(),
                        s.getBillingPeriod(),
                        Math.max(1, s.getSeats()),
                        founderAt(s, periodStart));
        ReferralCreditService.Applied credits = referralCredits.forInvoice(s.getOrgId(), base);
        long creditTtc = base.ttcCents() - credits.quote().ttcCents();
        if (credits.isEmpty() || creditTtc <= 0) {
            return;
        }
        int months = credits.rewardIds().size();
        stripe.creditCustomerBalance(
                s.getStripeCustomerId(),
                creditTtc,
                months == 1
                        ? "Mois offert, parrainage Atlas Immobilier"
                        : months + " mois offerts, parrainage Atlas Immobilier",
                "atlas-referral-" + stripeInvoiceId);
        referralCredits.markApplied(credits, null);
    }

    /** Prélèvement réussi : facture Atlas payée, période couverte. Rejouable sans doublon. */
    @Transactional
    public void onInvoicePaid(
            String stripeInvoiceId,
            String subscriptionId,
            long amountPaidCents,
            LocalDateTime periodStart,
            LocalDateTime periodEnd) {
        if (invoices.findByStripeInvoiceId(stripeInvoiceId).isPresent()) {
            return;
        }
        AgencySubscriptionEntity s =
                subscriptions.findByStripeSubscriptionId(subscriptionId).orElse(null);
        if (s == null || s.getPlan() == null) {
            log.warn("Facture Stripe payée pour un abonnement inconnu");
            return;
        }
        Pricing.Quote base =
                Pricing.quote(
                        s.getPlan(),
                        s.getBillingPeriod(),
                        Math.max(1, s.getSeats()),
                        founderAt(s, periodStart));
        // Mois offerts crédités sur le solde Stripe au brouillon : cette facture les consomme.
        ReferralCreditService.Applied credited =
                referralCredits.creditedAwaitingInvoice(s.getOrgId(), base);
        // Facture à 0 sans mois offert (début d'essai) : rien à enregistrer.
        if (amountPaidCents <= 0 && credited.isEmpty()) {
            return;
        }
        Pricing.Quote quote = credited.quote();
        LocalDateTime now = now();
        AgencyInvoiceEntity i =
                invoiceService.issue(
                        s.getOrgId(), quote, PaymentMethod.CARD, periodStart, periodStart, now);
        i.setPeriodEnd(periodEnd);
        i.setStatus(InvoiceStatus.PAID);
        i.setPaidAt(now);
        i.setStripeInvoiceId(stripeInvoiceId);
        i.setPaymentReference(stripeInvoiceId);
        invoices.save(i);
        referralCredits.attachInvoice(credited, i.getId());
        cover(s, periodEnd);
        subscriptions.save(s);
        events.publishEvent(
                new InvoicePaidEvent(
                        s.getOrgId(), i.getId(), i.getBillingPeriod(), i.getAmountHtCents(), now));
    }

    @Transactional
    public void onPaymentFailed(String subscriptionId) {
        subscriptions
                .findByStripeSubscriptionId(subscriptionId)
                .ifPresent(
                        s ->
                                events.publishEvent(
                                        AgencyAlert.of(
                                                s.getOrgId(),
                                                "Paiement par carte refusé",
                                                "Le prélèvement de l'abonnement Atlas a échoué. Mettez à jour votre carte"
                                                        + " ou passez au virement dans Paramètres → Abonnement.",
                                                "/pro/parametres/abonnement")));
    }

    @Transactional
    public void onSubscriptionDeleted(String subscriptionId) {
        subscriptions
                .findByStripeSubscriptionId(subscriptionId)
                .ifPresent(
                        s -> {
                            s.setStripeSubscriptionId(null);
                            s.setStatus(SubscriptionStatus.CANCELLED);
                            s.setCancelAtPeriodEnd(true);
                            subscriptions.save(s);
                        });
    }

    // ── Tâche quotidienne ─────────────────────────────────────────────────────

    /**
     * Renouvellement par virement (facture émise quelques jours avant la fin de la période) et avis
     * aux administrateurs : fin d'essai proche, paiement attendu, passage en lecture seule. Chaque
     * avis n'est envoyé qu'une fois.
     */
    @Transactional
    public int dailyRun() {
        int sent = 0;
        LocalDateTime now = now();
        Map<String, Boolean> hasOpen = new HashMap<>();
        invoices.findByStatusOrderByDueAtAsc(InvoiceStatus.OPEN)
                .forEach(i -> hasOpen.put(i.getOrgId(), true));
        for (AgencySubscriptionEntity s : subscriptions.findAllByOrderByOrgIdAsc()) {
            SubscriptionAccess a = access(s);
            if (s.getStatus() == SubscriptionStatus.ACTIVE
                    && s.getPaymentMethod() == PaymentMethod.TRANSFER
                    && s.getPlan() != null
                    && !hasOpen.containsKey(s.getOrgId())) {
                if (issueNextTransferInvoice(s, false) != null) {
                    sent++;
                }
            }
            String notice = notice(s, a, now);
            if (notice != null && !notice.equals(s.getLastNotice())) {
                s.setLastNotice(notice);
                subscriptions.save(s);
                events.publishEvent(
                        alert(s.getOrgId(), notice.substring(0, notice.indexOf(':')), a));
                sent++;
            }
        }
        return sent;
    }

    /** Avis du jour (clé « type:date de référence »), ou null. */
    static String notice(AgencySubscriptionEntity s, SubscriptionAccess a, LocalDateTime now) {
        String ref = a.coveredUntil() == null ? "" : a.coveredUntil().toLocalDate().toString();
        return switch (a.state()) {
            case TRIAL ->
                    s.getPlan() == null
                                    && a.coveredUntil() != null
                                    && !now.plusDays(3).isBefore(a.coveredUntil())
                            ? "TRIAL_ENDING:" + ref
                            : null;
            case PAYMENT_DUE -> "PAYMENT_DUE:" + ref;
            case READ_ONLY -> "READ_ONLY:" + ref;
            default -> null;
        };
    }

    private static AgencyAlert alert(String orgId, String type, SubscriptionAccess a) {
        String until =
                a.readOnlyFrom() == null
                        ? ""
                        : a.readOnlyFrom()
                                .toLocalDate()
                                .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        return switch (type) {
            case "TRIAL_ENDING" ->
                    AgencyAlert.of(
                            orgId,
                            "Fin de l'essai Atlas dans 3 jours",
                            "Choisissez votre offre pour continuer sans interruption.",
                            "/pro/parametres/abonnement");
            case "PAYMENT_DUE" ->
                    AgencyAlert.of(
                            orgId,
                            "Abonnement Atlas à régler",
                            "Sans paiement, votre agence passera en lecture seule le "
                                    + until
                                    + ".",
                            "/pro/parametres/abonnement");
            default ->
                    AgencyAlert.of(
                            orgId,
                            "Agence en lecture seule",
                            "Vos données et vos annonces restent en ligne, mais rien ne peut être créé ni"
                                    + " modifié avant le règlement de l'abonnement.",
                            "/pro/parametres/abonnement");
        };
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String v) {
        try {
            return v == null ? null : Enum.valueOf(type, v);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static int parseInt(String v) {
        try {
            return v == null ? 0 : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
