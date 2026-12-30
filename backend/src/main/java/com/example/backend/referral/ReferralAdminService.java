package com.example.backend.referral;

import com.example.backend.billing.AgencySubscriptionEntity;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.Plan;
import com.example.backend.billing.SubscriptionAccess;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.billing.SubscriptionStatus;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.repository.OrganizationRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Back-office du parrainage (SF-14, super-administrateur) : attributions, partenaires, récompenses
 * et versements. Aucun argent ne part d'ici : un versement est préparé, puis marqué payé une fois
 * le virement fait à la main, avec sa référence.
 */
@Service
public class ReferralAdminService {

    static final Pattern QUARTER = Pattern.compile("^(\\d{4})-T([1-4])$");

    public record AttributionRow(
            Long id,
            Long partnerId,
            String partnerName,
            Referral.PartnerType partnerType,
            Referral.AttributionSource source,
            Referral.AttributionStatus status,
            String reason,
            List<String> signals,
            Long dossierId,
            String leadName,
            String leadEmail,
            String leadPhone,
            String referredOrgId,
            String referredOrgName,
            LocalDateTime firstClickAt,
            int paidMonths,
            LocalDateTime annualPaidAt,
            LocalDateTime qualifiedAt,
            String validatedBy,
            LocalDateTime validatedAt,
            String proof,
            LocalDateTime createdAt,
            Long rewardId,
            Referral.RewardStatus rewardStatus) {}

    public record PartnerRow(
            Long id,
            Referral.PartnerType type,
            String orgId,
            String companyName,
            Referral.LegalStatus legalStatus,
            String ice,
            String rc,
            String contactName,
            String contactEmail,
            String contactPhone,
            String city,
            String pitch,
            Referral.PartnerStatus status,
            String statusReason,
            LocalDate contractDate,
            LocalDateTime consentAt,
            String code,
            String link,
            int attributions,
            LocalDateTime createdAt) {}

    public record RewardRow(
            Long id,
            Long attributionId,
            Long partnerId,
            String partnerName,
            Referral.RewardType type,
            long amountHtCents,
            String plan,
            Referral.RewardStatus status,
            Long invoiceId,
            Long payoutId,
            Long deductedPayoutId,
            LocalDateTime acquiredAt,
            LocalDateTime appliedAt,
            String reason) {}

    public record PayoutRow(
            Long id,
            Long partnerId,
            String partnerName,
            Referral.LegalStatus legalStatus,
            String quarter,
            long totalHtCents,
            long tvaCents,
            long totalTtcCents,
            Referral.PayoutStatus status,
            String invoiceReference,
            LocalDateTime paidAt) {}

    public record PayoutRun(String quarter, List<PayoutRow> payouts, String message) {}

    /** Déclaration ou réclamation saisie par l'équipe (R-PAR-02). */
    public record Declaration(
            Long partnerId,
            Referral.AttributionSource source,
            Long dossierId,
            String orgId,
            String proof) {}

    public record LinkRequest(String orgId) {}

    public record ReasonRequest(String motif) {}

    public record PartnerUpdate(
            Referral.PartnerStatus status, String reason, LocalDate contractDate) {}

    public record PartnerCreate(
            String companyName,
            Referral.LegalStatus legalStatus,
            String ice,
            String rc,
            String contactName,
            String email,
            String phone,
            String city,
            String pitch) {}

    public record PayoutRequest(String trimestre) {}

    public record PaidRequest(String reference, LocalDate paidOn) {}

    private final ReferralPartnerRepository partners;
    private final ReferralCodeRepository codes;
    private final ReferralAttributionRepository attributions;
    private final ReferralRewardRepository rewards;
    private final ReferralPayoutRepository payouts;
    private final ReferralAttributionService attributionService;
    private final OrganizationRepository organizations;
    private final AgencySubscriptionRepository subscriptions;
    private final ReferralSettings settings;
    private final ApplicationEventPublisher events;
    private final SubscriptionService subscriptionService;

    public ReferralAdminService(
            ReferralPartnerRepository partners,
            ReferralCodeRepository codes,
            ReferralAttributionRepository attributions,
            ReferralRewardRepository rewards,
            ReferralPayoutRepository payouts,
            ReferralAttributionService attributionService,
            OrganizationRepository organizations,
            AgencySubscriptionRepository subscriptions,
            ReferralSettings settings,
            ApplicationEventPublisher events,
            SubscriptionService subscriptionService) {
        this.partners = partners;
        this.codes = codes;
        this.attributions = attributions;
        this.rewards = rewards;
        this.payouts = payouts;
        this.attributionService = attributionService;
        this.organizations = organizations;
        this.subscriptions = subscriptions;
        this.settings = settings;
        this.events = events;
        this.subscriptionService = subscriptionService;
    }

    // ── Attributions ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AttributionRow> attributions(Referral.AttributionStatus status) {
        List<ReferralAttributionEntity> list =
                status == null
                        ? attributions.findAllByOrderByCreatedAtDesc()
                        : attributions.findByStatusOrderByCreatedAtDesc(status);
        return attributionRows(list);
    }

    private List<AttributionRow> attributionRows(List<ReferralAttributionEntity> list) {
        Map<Long, ReferralPartnerEntity> byPartner = new HashMap<>();
        Map<String, String> orgNames = new HashMap<>();
        Map<Long, ReferralRewardEntity> byAttribution =
                rewards
                        .findByAttributionIdIn(
                                list.stream().map(ReferralAttributionEntity::getId).toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        ReferralRewardEntity::getAttributionId,
                                        Function.identity(),
                                        (a, b) -> a));
        List<AttributionRow> rows = new ArrayList<>();
        for (ReferralAttributionEntity a : list) {
            ReferralPartnerEntity p =
                    byPartner.computeIfAbsent(
                            a.getPartnerId(), id -> partners.findById(id).orElse(null));
            String orgName =
                    a.getReferredOrgId() == null
                            ? null
                            : orgNames.computeIfAbsent(
                                    a.getReferredOrgId(),
                                    id ->
                                            organizations
                                                    .findByOrgId(id)
                                                    .map(OrganizationEntity::getDisplayName)
                                                    .orElse(id));
            ReferralRewardEntity r = byAttribution.get(a.getId());
            rows.add(
                    new AttributionRow(
                            a.getId(),
                            a.getPartnerId(),
                            p != null ? p.getCompanyName() : null,
                            p != null ? p.getType() : null,
                            a.getSource(),
                            a.getStatus(),
                            a.getReason(),
                            a.getSignals() == null || a.getSignals().isBlank()
                                    ? List.of()
                                    : Arrays.asList(a.getSignals().split(",")),
                            a.getDossierId(),
                            a.getLeadName(),
                            a.getLeadEmail(),
                            a.getLeadPhone(),
                            a.getReferredOrgId(),
                            orgName,
                            a.getFirstClickAt(),
                            a.getPaidMonths(),
                            a.getAnnualPaidAt(),
                            a.getQualifiedAt(),
                            a.getValidatedBy(),
                            a.getValidatedAt(),
                            a.getProof(),
                            a.getCreatedAt(),
                            r != null ? r.getId() : null,
                            r != null ? r.getStatus() : null));
        }
        return rows;
    }

    private AttributionRow row(ReferralAttributionEntity a) {
        return attributionRows(List.of(a)).get(0);
    }

    private ReferralAttributionEntity attribution(Long id) {
        return attributions
                .findById(id)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "ATTRIBUTION_NOT_FOUND: attribution introuvable."));
    }

    /** Demandes de démo de la plateforme, pour rattacher une déclaration. */
    @Transactional(readOnly = true)
    public List<ReferralAttributionService.DemoRequest> demoRequests(String query) {
        return attributionService.demoRequests(query);
    }

    /**
     * Déclaration (recommandation signalée hors lien) ou réclamation (agence déjà créée, moins de
     * {@code claim-days} jours). Une preuve est obligatoire ; le premier parrain enregistré reste
     * retenu.
     */
    @Transactional
    public AttributionRow declare(Declaration d, String actor) {
        if (d == null || d.partnerId() == null) {
            throw bad("PARTNER_REQUIRED: choisissez le recommandant.");
        }
        Referral.AttributionSource source =
                d.source() == null ? Referral.AttributionSource.DECLARATION : d.source();
        if (source != Referral.AttributionSource.DECLARATION
                && source != Referral.AttributionSource.RECLAMATION) {
            throw bad(
                    "SOURCE_INVALID: une saisie manuelle est une déclaration ou une réclamation.");
        }
        String proof = ReferralService.trim(d.proof(), 2000);
        if (proof == null) {
            throw bad("PROOF_REQUIRED: indiquez la preuve (message, e-mail, échange).");
        }
        String orgId = ReferralService.trim(d.orgId(), 64);
        if (d.dossierId() == null && orgId == null) {
            throw bad("TARGET_REQUIRED: choisissez une demande de démo ou une agence.");
        }
        if (source == Referral.AttributionSource.RECLAMATION && orgId == null) {
            throw bad("ORG_REQUIRED: une réclamation porte sur une agence déjà créée.");
        }
        ReferralPartnerEntity partner =
                partners.findById(d.partnerId())
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "PARTNER_NOT_FOUND: recommandant introuvable."));
        if (partner.getStatus() != Referral.PartnerStatus.ACTIF) {
            throw conflict("PARTNER_INACTIVE: ce recommandant n'est pas actif.");
        }
        Optional<ReferralAttributionService.DemoRequest> demo = Optional.empty();
        if (d.dossierId() != null) {
            demo = attributionService.demoRequest(d.dossierId());
            if (demo.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "DEMO_NOT_FOUND: demande de démo introuvable.");
            }
            attributions.findByDossierId(d.dossierId()).stream()
                    .filter(a -> ReferralAttributionService.LIVE.contains(a.getStatus()))
                    .findFirst()
                    .ifPresent(
                            a -> {
                                throw conflict(
                                        "ALREADY_REFERRED: cette demande a déjà un parrain : "
                                                + attributionService.partnerName(a.getPartnerId())
                                                + ". Le premier parrain enregistré est retenu.");
                            });
        }
        OrganizationEntity org = null;
        if (orgId != null) {
            org =
                    organizations
                            .findByOrgId(orgId)
                            .filter(ReferralAttributionService::isAgency)
                            .orElseThrow(
                                    () ->
                                            new ResponseStatusException(
                                                    HttpStatus.NOT_FOUND,
                                                    "AGENCY_NOT_FOUND: agence introuvable."));
            attributions.findByReferredOrgId(orgId).stream()
                    .filter(a -> ReferralAttributionService.LIVE.contains(a.getStatus()))
                    .findFirst()
                    .ifPresent(
                            a -> {
                                throw conflict(
                                        "ALREADY_REFERRED: cette agence a déjà un parrain : "
                                                + attributionService.partnerName(a.getPartnerId())
                                                + ". Le premier parrain enregistré est retenu.");
                            });
            if (source == Referral.AttributionSource.RECLAMATION
                    && org.getCreatedAt() != null
                    && org.getCreatedAt()
                            .isBefore(LocalDateTime.now().minusDays(settings.claimDays()))) {
                throw conflict(
                        "CLAIM_TOO_LATE: réclamation hors délai : l'agence a été créée il y a plus"
                                + " de "
                                + settings.claimDays()
                                + " jours.");
            }
        }
        ReferralAttributionEntity a = new ReferralAttributionEntity();
        a.setPartnerId(partner.getId());
        a.setSource(source);
        a.setProof(proof);
        a.setStatus(Referral.AttributionStatus.EN_ATTENTE);
        a.setValidatedBy(actor);
        LocalDateTime firstClick = LocalDateTime.now();
        if (demo.isPresent()) {
            ReferralAttributionService.DemoRequest r = demo.get();
            a.setDossierId(r.id());
            a.setLeadName(r.leadName());
            a.setLeadEmail(r.leadEmail());
            a.setLeadPhone(r.leadPhone());
            if (r.createdAt() != null && r.createdAt().isBefore(firstClick)) {
                firstClick = r.createdAt();
            }
        } else if (org != null) {
            a.setLeadName(org.getDisplayName());
            a.setLeadEmail(org.getContactEmail());
            a.setLeadPhone(org.getContactPhone());
        }
        if (org != null && org.getCreatedAt() != null && org.getCreatedAt().isBefore(firstClick)) {
            firstClick = org.getCreatedAt();
        }
        a.setFirstClickAt(firstClick);
        boolean demoBefore =
                demo.isPresent()
                        && ReferralAttributionService.DEMO_SCHEDULED_OR_LATER.contains(
                                demo.get().statusCode());
        if (org == null) {
            // Sans agence, on contrôle déjà la démo ; avec une agence, le rattachement contrôle
            // tout (sinon l'agence réclamée serait vue comme « déjà cliente » d'elle-même).
            List<Referral.Signal> signals = attributionService.signalsBeforeAgency(a, partner);
            if (demoBefore) {
                signals.add(Referral.Signal.DEMO_ANTERIEURE);
            }
            attributionService.applySignals(a, partner, signals);
        }
        a = attributions.save(a);
        if (org != null) {
            a = attributionService.link(a, org.getOrgId());
            // Le rattachement recalcule les signaux : la démo déjà planifiée reste signalée.
            String s = a.getSignals();
            if (demoBefore && (s == null || !s.contains(Referral.Signal.DEMO_ANTERIEURE.name()))) {
                a.setSignals(
                        s == null
                                ? Referral.Signal.DEMO_ANTERIEURE.name()
                                : s + "," + Referral.Signal.DEMO_ANTERIEURE.name());
            }
        }
        return row(attributions.save(a));
    }

    /** Rattache une attribution en attente à l'agence créée. */
    @Transactional
    public AttributionRow linkAgency(Long id, LinkRequest body) {
        ReferralAttributionEntity a = attribution(id);
        String orgId = body == null ? null : ReferralService.trim(body.orgId(), 64);
        if (orgId == null) {
            throw bad("ORG_REQUIRED: choisissez l'agence.");
        }
        if (a.getStatus() != Referral.AttributionStatus.EN_ATTENTE) {
            throw conflict("NOT_PENDING: seule une attribution en attente peut être rattachée.");
        }
        if (a.getReferredOrgId() != null && !a.getReferredOrgId().equals(orgId)) {
            throw conflict("ALREADY_LINKED: cette attribution est déjà rattachée à une agence.");
        }
        return row(attributionService.link(a, orgId));
    }

    /**
     * Valide une attribution qualifiée : un mois offert pour un client, une prime pour un
     * partenaire (R-PAR-05, R-PAR-06). Rien n'est payé ici.
     */
    @Transactional
    public AttributionRow validate(Long id, String actor) {
        ReferralAttributionEntity a = attribution(id);
        if (a.getStatus() != Referral.AttributionStatus.QUALIFIEE) {
            throw conflict(
                    "NOT_QUALIFIED: l'agence filleule n'a pas encore payé "
                            + settings.monthlyQualifyPayments()
                            + " mois ou une année.");
        }
        if (rewards.findByAttributionId(a.getId()).isPresent()) {
            throw conflict("ALREADY_VALIDATED: cette attribution a déjà une récompense.");
        }
        ReferralPartnerEntity partner = partners.findById(a.getPartnerId()).orElseThrow();
        if (partner.getStatus() != Referral.PartnerStatus.ACTIF) {
            throw conflict("PARTNER_INACTIVE: le recommandant n'est pas actif.");
        }
        LocalDateTime now = LocalDateTime.now();
        ReferralRewardEntity r = new ReferralRewardEntity();
        r.setAttributionId(a.getId());
        r.setPartnerId(partner.getId());
        r.setStatus(Referral.RewardStatus.ACQUISE);
        r.setAcquiredAt(now);
        if (partner.getType() == Referral.PartnerType.CLIENT) {
            // Montant indicatif : le montant réel est fixé sur la facture où le mois s'applique.
            Optional<Plan> plan =
                    Optional.ofNullable(partner.getOrgId())
                            .flatMap(subscriptions::findByOrgId)
                            .map(AgencySubscriptionEntity::getPlan);
            r.setType(Referral.RewardType.AVOIR);
            r.setPlan(plan.map(Plan::name).orElse(null));
            r.setAmountHtCents(
                    Optional.ofNullable(partner.getOrgId())
                            .flatMap(subscriptions::findByOrgId)
                            .filter(sub -> sub.getPlan() != null)
                            .map(ReferralAdminService::monthHtCents)
                            .orElse(0L));
        } else {
            AgencySubscriptionEntity referred =
                    Optional.ofNullable(a.getReferredOrgId())
                            .flatMap(subscriptions::findByOrgId)
                            .filter(sub -> sub.getPlan() != null)
                            .orElseThrow(
                                    () ->
                                            conflict(
                                                    "NO_PLAN: l'agence filleule n'a pas d'offre"
                                                            + " payée."));
            r.setType(Referral.RewardType.PRIME);
            r.setPlan(referred.getPlan().name());
            r.setAmountHtCents(monthHtCents(referred));
        }
        rewards.save(r);
        a.setValidatedBy(actor);
        a.setValidatedAt(now);
        attributions.save(a);
        if (partner.getType() == Referral.PartnerType.CLIENT && partner.getOrgId() != null) {
            events.publishEvent(
                    AgencyAlert.of(
                            partner.getOrgId(),
                            "Un mois offert grâce à votre recommandation",
                            "Une agence que vous avez recommandée est devenue cliente. Un mois"
                                    + " d'abonnement vous est offert : il sera déduit de votre"
                                    + " prochaine facture.",
                            "/pro/parametres/parrainage"));
        } else if (partner.getContactEmail() != null) {
            events.publishEvent(
                    ReferralService.ReferralMail.of(
                            partner.getContactEmail(),
                            "Une prime de recommandation vous est acquise",
                            "Une agence que vous avez recommandée est devenue cliente. Votre prime"
                                    + " est acquise ; elle sera versée avec le prochain versement"
                                    + " trimestriel, sur facture.",
                            settings.publicBaseUrl() + "/biz/partenaires"));
        }
        return row(a);
    }

    @Transactional
    public AttributionRow reject(Long id, ReasonRequest body, String actor) {
        ReferralAttributionEntity a = attribution(id);
        String motif = body == null ? null : ReferralService.trim(body.motif(), 255);
        if (motif == null) {
            throw bad("REASON_REQUIRED: indiquez le motif.");
        }
        if (!ReferralAttributionService.LIVE.contains(a.getStatus())) {
            throw conflict("NOT_PENDING: cette attribution est déjà close.");
        }
        if (rewards.findByAttributionId(a.getId()).isPresent()) {
            throw conflict(
                    "ALREADY_VALIDATED: une récompense existe ; reprenez-la plutôt que de rejeter.");
        }
        a.setStatus(Referral.AttributionStatus.REJETEE);
        a.setReason(motif);
        a.setValidatedBy(actor);
        a.setValidatedAt(LocalDateTime.now());
        return row(attributions.save(a));
    }

    // ── Partenaires ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<PartnerRow> partners(Referral.PartnerType type) {
        List<ReferralPartnerEntity> list =
                type == null
                        ? partners.findAllByOrderByCreatedAtDesc()
                        : partners.findByTypeOrderByCreatedAtDesc(type);
        return list.stream().map(this::partnerRow).toList();
    }

    private PartnerRow partnerRow(ReferralPartnerEntity p) {
        Optional<ReferralCodeEntity> code =
                codes.findByPartnerIdOrderByCreatedAtDesc(p.getId()).stream()
                        .filter(ReferralCodeEntity::isActive)
                        .findFirst();
        return new PartnerRow(
                p.getId(),
                p.getType(),
                p.getOrgId(),
                p.getCompanyName(),
                p.getLegalStatus(),
                p.getIce(),
                p.getRc(),
                p.getContactName(),
                p.getContactEmail(),
                p.getContactPhone(),
                p.getCity(),
                p.getPitch(),
                p.getStatus(),
                p.getStatusReason(),
                p.getContractDate(),
                p.getConsentAt(),
                code.map(ReferralCodeEntity::getCode).orElse(null),
                code.map(c -> settings.link(c.getCode())).orElse(null),
                attributions.findByPartnerIdOrderByCreatedAtDesc(p.getId()).size(),
                p.getCreatedAt());
    }

    private ReferralPartnerEntity partner(Long id) {
        return partners.findById(id)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "PARTNER_NOT_FOUND: recommandant introuvable."));
    }

    /** Partenaire saisi par l'équipe (rencontré hors du site) : candidat à étudier. */
    @Transactional
    public PartnerRow createPartner(PartnerCreate c) {
        String company = c == null ? null : ReferralService.trim(c.companyName(), 255);
        if (company == null || c.legalStatus() == null) {
            throw bad("FIELDS_REQUIRED: raison sociale et statut sont obligatoires.");
        }
        if (c.legalStatus() == Referral.LegalStatus.PARTICULIER) {
            throw bad(
                    "STATUS_NOT_ACCEPTED: un particulier sans statut ne peut pas être partenaire.");
        }
        ReferralPartnerEntity p = new ReferralPartnerEntity();
        p.setType(Referral.PartnerType.PARTENAIRE);
        p.setCompanyName(company);
        p.setLegalStatus(c.legalStatus());
        p.setIce(ReferralService.partnerIce(c.ice()));
        p.setRc(ReferralService.trim(c.rc(), 64));
        p.setContactName(ReferralService.trim(c.contactName(), 255));
        p.setContactEmail(ReferralService.trim(c.email(), 255));
        p.setContactPhone(ReferralService.trim(c.phone(), 50));
        p.setCity(ReferralService.trim(c.city(), 100));
        p.setPitch(ReferralService.trim(c.pitch(), 2000));
        p.setStatus(Referral.PartnerStatus.CANDIDAT);
        p.setShowName(true);
        return partnerRow(partners.save(p));
    }

    /**
     * Change le statut d'un recommandant : accepter (date du contrat obligatoire, un code est
     * créé), refuser, suspendre (motif obligatoire), réactiver ou clore (codes désactivés).
     */
    @Transactional
    public PartnerRow updatePartner(Long id, PartnerUpdate u) {
        ReferralPartnerEntity p = partner(id);
        if (u == null) {
            throw bad("FIELDS_REQUIRED: rien à changer.");
        }
        if (u.contractDate() != null) {
            p.setContractDate(u.contractDate());
        }
        Referral.PartnerStatus to = u.status();
        String reason = ReferralService.trim(u.reason(), 255);
        if (to == null || to == p.getStatus()) {
            if (reason != null) {
                p.setStatusReason(reason);
            }
            return partnerRow(partners.save(p));
        }
        Referral.PartnerStatus from = p.getStatus();
        boolean client = p.getType() == Referral.PartnerType.CLIENT;
        boolean allowed =
                switch (to) {
                    case ACTIF ->
                            !client && from == Referral.PartnerStatus.CANDIDAT
                                    || from == Referral.PartnerStatus.SUSPENDU;
                    case REFUSE -> !client && from == Referral.PartnerStatus.CANDIDAT;
                    case SUSPENDU -> from == Referral.PartnerStatus.ACTIF;
                    case CLOS ->
                            !client
                                    && (from == Referral.PartnerStatus.ACTIF
                                            || from == Referral.PartnerStatus.SUSPENDU);
                    case CANDIDAT -> false;
                };
        if (!allowed) {
            throw conflict(
                    "TRANSITION_INVALID: passage de "
                            + from.name().toLowerCase(Locale.ROOT)
                            + " à "
                            + to.name().toLowerCase(Locale.ROOT)
                            + " impossible.");
        }
        if (to == Referral.PartnerStatus.ACTIF
                && from == Referral.PartnerStatus.CANDIDAT
                && p.getContractDate() == null) {
            throw bad("CONTRACT_REQUIRED: indiquez la date du contrat signé.");
        }
        if (to == Referral.PartnerStatus.ACTIF && from == Referral.PartnerStatus.CANDIDAT) {
            ReferralService.partnerIce(p.getIce());
        }
        if (to == Referral.PartnerStatus.SUSPENDU && reason == null) {
            throw bad("REASON_REQUIRED: indiquez le motif de la suspension.");
        }
        p.setStatus(to);
        p.setStatusReason(reason);
        partners.save(p);
        if (to == Referral.PartnerStatus.ACTIF && from == Referral.PartnerStatus.CANDIDAT) {
            ReferralCodeEntity code =
                    codes.findByPartnerIdOrderByCreatedAtDesc(p.getId()).stream()
                            .filter(ReferralCodeEntity::isActive)
                            .findFirst()
                            .orElseGet(() -> attributionService.createCode(p.getId()));
            mail(
                    p,
                    "Bienvenue dans le programme partenaires",
                    "Votre candidature au programme partenaires d'Atlas Immobilier est acceptée."
                            + " Votre code est "
                            + code.getCode()
                            + " ; votre lien à partager : "
                            + settings.link(code.getCode()));
        } else if (to == Referral.PartnerStatus.REFUSE) {
            mail(
                    p,
                    "Votre candidature au programme partenaires",
                    "Merci pour votre intérêt. Nous ne pouvons pas retenir votre candidature au"
                            + " programme partenaires d'Atlas Immobilier pour le moment.");
        } else if (to == Referral.PartnerStatus.CLOS) {
            for (ReferralCodeEntity c : codes.findByPartnerIdOrderByCreatedAtDesc(p.getId())) {
                c.setActive(false);
                c.setValidUntil(null);
                codes.save(c);
            }
        }
        return partnerRow(p);
    }

    private void mail(ReferralPartnerEntity p, String subject, String text) {
        if (p.getContactEmail() != null) {
            events.publishEvent(
                    ReferralService.ReferralMail.of(
                            p.getContactEmail(),
                            subject,
                            text,
                            settings.publicBaseUrl() + "/biz/partenaires"));
        }
    }

    // ── Récompenses ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<RewardRow> rewards(Referral.RewardType type) {
        List<ReferralRewardEntity> list =
                type == null
                        ? rewards.findAllByOrderByCreatedAtDesc()
                        : rewards.findByTypeOrderByCreatedAtDesc(type);
        Map<Long, String> names = new HashMap<>();
        return list.stream()
                .map(
                        r ->
                                rewardRow(
                                        r,
                                        names.computeIfAbsent(
                                                r.getPartnerId(), attributionService::partnerName)))
                .toList();
    }

    private static RewardRow rewardRow(ReferralRewardEntity r, String partnerName) {
        return new RewardRow(
                r.getId(),
                r.getAttributionId(),
                r.getPartnerId(),
                partnerName,
                r.getType(),
                r.getAmountHtCents(),
                r.getPlan(),
                r.getStatus(),
                r.getInvoiceId(),
                r.getPayoutId(),
                r.getDeductedPayoutId(),
                r.getAcquiredAt(),
                r.getAppliedAt(),
                r.getReason());
    }

    /**
     * Reprise d'une récompense (résiliation ou remboursement dans les {@code clawback-days} jours).
     * Une prime déjà versée est déduite du prochain versement.
     */
    @Transactional
    public RewardRow reclaim(Long id, ReasonRequest body) {
        ReferralRewardEntity r =
                rewards.findById(id)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "REWARD_NOT_FOUND: récompense introuvable."));
        String motif = body == null ? null : ReferralService.trim(body.motif(), 255);
        if (motif == null) {
            throw bad("REASON_REQUIRED: indiquez le motif.");
        }
        if (r.getStatus() == Referral.RewardStatus.REPRISE) {
            throw conflict("ALREADY_RECLAIMED: cette récompense est déjà reprise.");
        }
        if (r.getType() == Referral.RewardType.AVOIR
                && r.getStatus() == Referral.RewardStatus.VERSEE) {
            // Déjà déduit d'une facture : le reprendre rouvrirait une place sous le plafond
            // (appliedSince ne compte que les VERSEE) sans que la facture soit corrigée.
            throw conflict(
                    "CREDIT_ALREADY_APPLIED: ce mois a déjà été déduit d'une facture, il ne peut"
                            + " plus être repris.");
        }
        if (r.getAcquiredAt() != null
                && r.getAcquiredAt()
                        .isBefore(LocalDateTime.now().minusDays(settings.clawbackDays()))) {
            throw conflict(
                    "CLAWBACK_TOO_LATE: la récompense est acquise depuis plus de "
                            + settings.clawbackDays()
                            + " jours.");
        }
        takeBack(r, motif);
        return rewardRow(r, attributionService.partnerName(r.getPartnerId()));
    }

    /**
     * Reprend une récompense : une prime d'un versement préparé en sort (le versement disparaît
     * s'il passe sous le seuil), une prime déjà versée sera déduite du versement suivant. Le
     * recommandant est prévenu (spec 9.9, « Récompense reprise »).
     */
    private void takeBack(ReferralRewardEntity r, String motif) {
        if (r.getStatus() == Referral.RewardStatus.ACQUISE && r.getPayoutId() != null) {
            // Prime incluse dans un versement préparé, pas encore payé : elle en sort.
            ReferralPayoutEntity payout = payouts.findById(r.getPayoutId()).orElse(null);
            if (payout != null && payout.getStatus() == Referral.PayoutStatus.PREPARE) {
                r.setPayoutId(null);
                long total = payout.getTotalHtCents() - r.getAmountHtCents();
                if (total < settings.payoutThresholdCents()) {
                    dissolve(payout);
                } else {
                    payout.setTotalHtCents(total);
                    payout.setTvaCents(tva(total, partner(payout.getPartnerId())));
                    payouts.save(payout);
                }
            }
        }
        r.setStatus(Referral.RewardStatus.REPRISE);
        r.setReason(motif);
        rewards.save(r);
        r.setStatus(Referral.RewardStatus.REPRISE);
        r.setReason(motif);
        rewards.save(r);
        notifyReclaimed(r, motif);
    }

    private void notifyReclaimed(ReferralRewardEntity r, String motif) {
        ReferralPartnerEntity partner = partners.findById(r.getPartnerId()).orElse(null);
        if (partner == null) {
            return;
        }
        String agency =
                attributions
                        .findById(r.getAttributionId())
                        .map(ReferralAttributionEntity::getReferredOrgId)
                        .flatMap(organizations::findByOrgId)
                        .map(OrganizationEntity::getDisplayName)
                        .orElse("l'agence recommandée");
        String subject = "Votre récompense de parrainage a été annulée";
        if (partner.getType() == Referral.PartnerType.CLIENT) {
            if (partner.getOrgId() != null) {
                events.publishEvent(
                        AgencyAlert.of(
                                partner.getOrgId(),
                                subject,
                                "Le mois offert pour votre recommandation de "
                                        + agency
                                        + " est annulé ("
                                        + motif
                                        + "). Il ne sera pas déduit de votre prochaine facture.",
                                "/pro/parametres/parrainage"));
            }
        } else if (partner.getContactEmail() != null) {
            String effect =
                    r.getPayoutId() != null
                            ? " Elle a déjà été versée : son montant sera déduit de votre prochain"
                                    + " versement."
                            : " Elle ne sera pas versée.";
            events.publishEvent(
                    ReferralService.ReferralMail.of(
                            partner.getContactEmail(),
                            subject,
                            "Votre prime pour la recommandation de "
                                    + agency
                                    + " est annulée ("
                                    + motif
                                    + ")."
                                    + effect,
                            settings.publicBaseUrl() + "/biz/partenaires"));
        }
    }

    /** Motif d'une reprise automatique (EX-PAR-012). */
    static final String UNPAID_REASON = "Impayé de l'agence recommandée";

    /**
     * Reprise automatique (EX-PAR-012, R-PAR-09) : une agence filleule passée en lecture seule
     * faute de paiement dans les {@code clawback-days} jours qui suivent sa qualification. Sans
     * récompense, l'attribution est annulée ; une récompense acquise ou une prime déjà versée est
     * reprise ; un mois offert déjà déduit d'une facture est gardé. Un remboursement n'existe pas
     * dans la facturation d'Atlas (il se fait hors de l'application) : l'équipe le reprend à la
     * main. Renvoie le nombre d'attributions annulées.
     */
    @Transactional
    public int reclaimUnpaid() {
        if (!settings.enabled()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        int changed = 0;
        for (ReferralAttributionEntity a :
                attributions.findByStatusOrderByCreatedAtDesc(
                        Referral.AttributionStatus.QUALIFIEE)) {
            if (a.getReferredOrgId() == null
                    || a.getQualifiedAt() == null
                    || a.getQualifiedAt().plusDays(settings.clawbackDays()).isBefore(now)
                    || !unpaid(a.getReferredOrgId())) {
                continue;
            }
            ReferralRewardEntity reward = rewards.findByAttributionId(a.getId()).orElse(null);
            if (reward != null
                    && (reward.getStatus() == Referral.RewardStatus.REPRISE
                            || (reward.getType() == Referral.RewardType.AVOIR
                                    && reward.getStatus() == Referral.RewardStatus.VERSEE))) {
                continue;
            }
            if (reward != null) {
                takeBack(reward, UNPAID_REASON);
            }
            a.setStatus(Referral.AttributionStatus.ANNULEE);
            a.setReason(UNPAID_REASON);
            attributions.save(a);
            changed++;
        }
        return changed;
    }

    /** Lecture seule faute de paiement ; une résiliation n'est pas un impayé. */
    private boolean unpaid(String orgId) {
        SubscriptionStatus status =
                subscriptions
                        .findByOrgId(orgId)
                        .map(AgencySubscriptionEntity::getStatus)
                        .orElse(null);
        return status == SubscriptionStatus.ACTIVE
                && subscriptionService.access(orgId).state() == SubscriptionAccess.State.READ_ONLY;
    }

    /**
     * Versement préparé passé sous le seuil après une reprise : il est supprimé et ses primes (et
     * déductions) libérées, pour être reprises au prochain trimestre préparé ; la ligne unique
     * (partenaire, trimestre) ne bloque plus une nouvelle préparation.
     */
    private void dissolve(ReferralPayoutEntity payout) {
        for (ReferralRewardEntity other : rewards.findByPayoutId(payout.getId())) {
            other.setPayoutId(null);
            rewards.save(other);
        }
        for (ReferralRewardEntity deduction : rewards.findByDeductedPayoutId(payout.getId())) {
            deduction.setDeductedPayoutId(null);
            rewards.save(deduction);
        }
        payouts.delete(payout);
    }

    // ── Versements trimestriels (R-PAR-07) ───────────────────────────────────

    @Transactional(readOnly = true)
    public List<PayoutRow> payouts(String quarter) {
        List<ReferralPayoutEntity> list =
                quarter == null || quarter.isBlank()
                        ? payouts.findAll().stream()
                                .sorted(
                                        Comparator.comparing(ReferralPayoutEntity::getId)
                                                .reversed())
                                .toList()
                        : payouts.findByQuarterOrderByIdAsc(normalizeQuarter(quarter));
        return list.stream().map(this::payoutRow).toList();
    }

    private PayoutRow payoutRow(ReferralPayoutEntity p) {
        ReferralPartnerEntity partner = partners.findById(p.getPartnerId()).orElse(null);
        return new PayoutRow(
                p.getId(),
                p.getPartnerId(),
                partner != null ? partner.getCompanyName() : null,
                partner != null ? partner.getLegalStatus() : null,
                p.getQuarter(),
                p.getTotalHtCents(),
                p.getTvaCents(),
                p.getTotalHtCents() + p.getTvaCents(),
                p.getStatus(),
                p.getInvoiceReference(),
                p.getPaidAt());
    }

    static String normalizeQuarter(String raw) {
        String q = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT).replace('Q', 'T');
        if (!QUARTER.matcher(q).matches()) {
            throw bad("QUARTER_INVALID: trimestre attendu sous la forme 2027-T1.");
        }
        return q;
    }

    /** Dernier jour du trimestre, inclus. */
    static LocalDateTime quarterEnd(String quarter) {
        Matcher m = QUARTER.matcher(quarter);
        if (!m.matches()) {
            throw bad("QUARTER_INVALID: trimestre attendu sous la forme 2027-T1.");
        }
        int year = Integer.parseInt(m.group(1));
        int q = Integer.parseInt(m.group(2));
        return LocalDate.of(year, q * 3, 1).plusMonths(1).atStartOfDay();
    }

    private long tva(long ht, ReferralPartnerEntity partner) {
        return Math.max(0, ht) * settings.tvaPercent(partner.getLegalStatus()) / 100;
    }

    /**
     * Prépare les versements du trimestre : primes acquises jusqu'à la fin du trimestre, moins les
     * primes déjà versées puis reprises, pour chaque partenaire qui atteint le seuil. Le reste est
     * reporté au trimestre suivant.
     */
    @Transactional
    public PayoutRun preparePayouts(PayoutRequest body) {
        String quarter = normalizeQuarter(body == null ? null : body.trimestre());
        LocalDateTime end = quarterEnd(quarter);
        List<PayoutRow> created = new ArrayList<>();
        for (ReferralPartnerEntity p :
                partners.findByTypeOrderByCreatedAtDesc(Referral.PartnerType.PARTENAIRE)) {
            if (payouts.findByPartnerIdAndQuarter(p.getId(), quarter).isPresent()) {
                continue;
            }
            List<ReferralRewardEntity> due = new ArrayList<>();
            List<ReferralRewardEntity> deductions = new ArrayList<>();
            long total = 0;
            for (ReferralRewardEntity r : rewards.findByPartnerIdOrderByCreatedAtAsc(p.getId())) {
                if (r.getType() != Referral.RewardType.PRIME) {
                    continue;
                }
                if (r.getStatus() == Referral.RewardStatus.ACQUISE
                        && r.getPayoutId() == null
                        && r.getAcquiredAt() != null
                        && r.getAcquiredAt().isBefore(end)) {
                    due.add(r);
                    total += r.getAmountHtCents();
                } else if (r.getStatus() == Referral.RewardStatus.REPRISE
                        && r.getPayoutId() != null
                        && r.getDeductedPayoutId() == null) {
                    deductions.add(r);
                    total -= r.getAmountHtCents();
                }
            }
            if (due.isEmpty() || total < settings.payoutThresholdCents()) {
                continue;
            }
            ReferralPayoutEntity payout = new ReferralPayoutEntity();
            payout.setPartnerId(p.getId());
            payout.setQuarter(quarter);
            payout.setTotalHtCents(total);
            payout.setTvaCents(tva(total, p));
            payout.setStatus(Referral.PayoutStatus.PREPARE);
            payout = payouts.save(payout);
            for (ReferralRewardEntity r : due) {
                r.setPayoutId(payout.getId());
                rewards.save(r);
            }
            for (ReferralRewardEntity r : deductions) {
                r.setDeductedPayoutId(payout.getId());
                rewards.save(r);
            }
            created.add(payoutRow(payout));
        }
        return new PayoutRun(
                quarter,
                created,
                created.isEmpty()
                        ? "Aucun partenaire n'atteint le seuil ce trimestre."
                        : created.size() + " versement(s) préparé(s).");
    }

    /** Virement fait à la main : référence de la facture du partenaire et date obligatoires. */
    @Transactional
    public PayoutRow markPaid(Long id, PaidRequest body) {
        ReferralPayoutEntity p =
                payouts.findById(id)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "PAYOUT_NOT_FOUND: versement introuvable."));
        String reference = body == null ? null : ReferralService.trim(body.reference(), 100);
        if (reference == null || body.paidOn() == null) {
            throw bad(
                    "FIELDS_REQUIRED: référence de la facture du partenaire et date du virement.");
        }
        if (p.getStatus() != Referral.PayoutStatus.PREPARE) {
            throw conflict("ALREADY_PAID: ce versement est déjà marqué payé.");
        }
        LocalDateTime paidAt = body.paidOn().atStartOfDay();
        p.setStatus(Referral.PayoutStatus.VERSE);
        p.setInvoiceReference(reference);
        p.setPaidAt(paidAt);
        payouts.save(p);
        for (ReferralRewardEntity r : rewards.findByPayoutId(p.getId())) {
            if (r.getStatus() == Referral.RewardStatus.ACQUISE) {
                r.setStatus(Referral.RewardStatus.VERSEE);
                r.setAppliedAt(paidAt);
                rewards.save(r);
            }
        }
        return payoutRow(p);
    }

    /** Export comptable du trimestre (séparateur point-virgule, montants en dirhams). */
    @Transactional(readOnly = true)
    public String exportCsv(String quarter) {
        String q = normalizeQuarter(quarter);
        StringBuilder csv =
                new StringBuilder(
                        "Partenaire;Statut;ICE;Trimestre;Montant HT (MAD);TVA (MAD);Montant TTC"
                                + " (MAD);Etat;Reference facture;Paye le\n");
        for (ReferralPayoutEntity p : payouts.findByQuarterOrderByIdAsc(q)) {
            ReferralPartnerEntity partner = partners.findById(p.getPartnerId()).orElse(null);
            csv.append(cell(partner != null ? partner.getCompanyName() : null))
                    .append(';')
                    .append(
                            cell(
                                    partner != null && partner.getLegalStatus() != null
                                            ? partner.getLegalStatus().name()
                                            : null))
                    .append(';')
                    .append(cell(partner != null ? partner.getIce() : null))
                    .append(';')
                    .append(p.getQuarter())
                    .append(';')
                    .append(mad(p.getTotalHtCents()))
                    .append(';')
                    .append(mad(p.getTvaCents()))
                    .append(';')
                    .append(mad(p.getTotalHtCents() + p.getTvaCents()))
                    .append(';')
                    .append(p.getStatus().name())
                    .append(';')
                    .append(cell(p.getInvoiceReference()))
                    .append(';')
                    .append(p.getPaidAt() != null ? p.getPaidAt().toLocalDate().toString() : "")
                    .append('\n');
        }
        return csv.toString();
    }

    static String mad(long cents) {
        long abs = Math.abs(cents);
        return (cents < 0 ? "-" : "") + (abs / 100) + "," + String.format("%02d", abs % 100);
    }

    /** Cellule CSV : guillemets si besoin, et neutralise les formules (=, +, -, @). */
    static String cell(String v) {
        if (v == null) {
            return "";
        }
        String s = v;
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.contains(";") || s.contains("\"") || s.contains("\n")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    public List<ReferralSettings.Rule> rules() {
        return settings.rules();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    /** Un mois de l'abonnement au prix public : prix par utilisateur × utilisateurs payés. */
    static long monthHtCents(AgencySubscriptionEntity s) {
        return s.getPlan().seatMonthlyCents() * Math.max(1, s.getSeats());
    }
}
