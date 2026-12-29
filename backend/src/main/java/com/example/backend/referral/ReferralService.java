package com.example.backend.referral;

import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.SubscriptionAccess;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.billing.SubscriptionStatus;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.owner.PlatformAlert;
import com.example.backend.repository.OrganizationRepository;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Parrainage côté agence et côté public (SF-14) : page Paramètres → Parrainage, bandeau de
 * l'abonnement, vérification d'un code, candidature d'un partenaire. Rien n'est jamais envoyé à une
 * adresse ou un numéro saisi par un parrain (R-PAR-12) : le parrain partage lui-même son lien.
 */
@Service
public class ReferralService {

    /** État d'un filleul tel que l'agence qui parraine le voit (spec 9.1). */
    public enum RefereeState {
        DEMANDE_RECUE,
        EN_ESSAI,
        CLIENTE_EN_VERIFICATION,
        MOIS_GAGNE,
        MOIS_APPLIQUE,
        NON_RETENUE
    }

    /** Un filleul : nom seulement une fois l'agence créée, aucune donnée de facturation. */
    public record Referee(
            String agencyName,
            LocalDateTime requestedAt,
            RefereeState state,
            LocalDateTime appliedAt) {}

    public record Counters(
            int recommended, int clients, int monthsEarned, int monthsLeftToApply) {}

    /** Page Parrainage. {@code canManage} : l'administrateur peut changer de code. */
    public record MeView(
            String code,
            String link,
            boolean canManage,
            boolean showName,
            Counters counters,
            boolean capReached,
            int creditCap,
            boolean subscriptionInactive,
            int refereeTrialDays,
            List<Referee> referees) {}

    /** Bandeau de l'écran Abonnement. */
    public record SubscriptionInfo(
            int pendingCredits,
            boolean capReached,
            boolean referralTrial,
            String referredBy,
            LocalDateTime trialEndsAt) {}

    public record CodeCheck(boolean valide, Referral.PartnerType type) {}

    public record Application(
            String companyName,
            Referral.LegalStatus legalStatus,
            String ice,
            String contactName,
            String email,
            String phone,
            String city,
            String pitch,
            Boolean consent) {}

    public record ApplicationResult(Referral.PartnerStatus status) {}

    public static final String PARTNER_CONSENT_TEXT =
            "J'accepte qu'Atlas Immobilier traite ces informations pour étudier ma candidature au"
                    + " programme partenaires et me répondre par e-mail ou par téléphone.";

    private final ReferralPartnerRepository partners;
    private final ReferralCodeRepository codes;
    private final ReferralAttributionRepository attributions;
    private final ReferralRewardRepository rewards;
    private final ReferralAttributionService attributionService;
    private final ReferralCreditService credits;
    private final SubscriptionService subscriptionService;
    private final AgencySubscriptionRepository subscriptions;
    private final OrganizationRepository organizations;
    private final ReferralSettings settings;
    private final ApplicationEventPublisher events;

    public ReferralService(
            ReferralPartnerRepository partners,
            ReferralCodeRepository codes,
            ReferralAttributionRepository attributions,
            ReferralRewardRepository rewards,
            ReferralAttributionService attributionService,
            ReferralCreditService credits,
            SubscriptionService subscriptionService,
            AgencySubscriptionRepository subscriptions,
            OrganizationRepository organizations,
            ReferralSettings settings,
            ApplicationEventPublisher events) {
        this.partners = partners;
        this.codes = codes;
        this.attributions = attributions;
        this.rewards = rewards;
        this.attributionService = attributionService;
        this.credits = credits;
        this.subscriptionService = subscriptionService;
        this.subscriptions = subscriptions;
        this.organizations = organizations;
        this.settings = settings;
        this.events = events;
    }

    /** Module désactivé : 404, comme si la route n'existait pas. */
    public void requireEnabled() {
        if (!settings.enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    // ── Agence qui parraine ──────────────────────────────────────────────────

    /**
     * Fiche « recommandant » de l'agence, créée à la première ouverture, avec son code. Deux
     * premières ouvertures simultanées (deux onglets, l'admin et un manager) sont mises en file
     * par le verrou sur la ligne de l'agence : la seconde trouve la fiche créée par la première.
     */
    @Transactional
    public ReferralPartnerEntity clientPartner(String orgId) {
        Optional<ReferralPartnerEntity> existing = partners.findByOrgId(orgId);
        if (existing.isPresent()) {
            organizations
                    .findByOrgId(orgId)
                    .filter(ReferralAttributionService::isAgency)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            return existing.get();
        }
        OrganizationEntity org =
                organizations
                        .lockByOrgId(orgId)
                        .filter(ReferralAttributionService::isAgency)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return partners.findByOrgId(orgId)
                .orElseGet(
                        () -> {
                            ReferralPartnerEntity p = new ReferralPartnerEntity();
                            p.setType(Referral.PartnerType.CLIENT);
                            p.setOrgId(orgId);
                            p.setCompanyName(
                                    org.getDisplayName() != null && !org.getDisplayName().isBlank()
                                            ? org.getDisplayName()
                                            : orgId);
                            p.setIce(org.getVerificationIce());
                            p.setRc(org.getVerificationRc());
                            p.setContactEmail(org.getContactEmail());
                            p.setContactPhone(org.getContactPhone());
                            p.setCity(org.getCity());
                            p.setStatus(Referral.PartnerStatus.ACTIF);
                            p.setShowName(true);
                            ReferralPartnerEntity saved = partners.save(p);
                            attributionService.createCode(saved.getId());
                            return saved;
                        });
    }

    @Transactional
    public MeView me(String orgId, boolean admin) {
        requireEnabled();
        ReferralPartnerEntity partner = clientPartner(orgId);
        ReferralCodeEntity code = currentCode(partner);
        List<ReferralAttributionEntity> list =
                attributions.findByPartnerIdOrderByCreatedAtDesc(partner.getId());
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
        List<Referee> referees =
                list.stream()
                        .map(a -> referee(a, byAttribution.get(a.getId())))
                        .sorted(Comparator.comparing(Referee::requestedAt).reversed())
                        .toList();
        int clients =
                (int)
                        referees.stream()
                                .filter(
                                        r ->
                                                r.state() == RefereeState.CLIENTE_EN_VERIFICATION
                                                        || r.state() == RefereeState.MOIS_GAGNE
                                                        || r.state() == RefereeState.MOIS_APPLIQUE)
                                .count();
        int earned =
                (int)
                        byAttribution.values().stream()
                                .filter(r -> r.getStatus() != Referral.RewardStatus.REPRISE)
                                .count();
        ReferralCreditService.Pending pending = credits.pending(orgId);
        SubscriptionService.StatusView status = subscriptionService.status(orgId);
        boolean inactive =
                status.state() == SubscriptionAccess.State.READ_ONLY
                        || status.cancelAtPeriodEnd();
        return new MeView(
                code.getCode(),
                settings.link(code.getCode()),
                admin,
                partner.isShowName(),
                new Counters(list.size(), clients, earned, pending.count()),
                pending.capReached(),
                pending.cap(),
                inactive,
                settings.refereeTrialDays(),
                referees);
    }

    private ReferralCodeEntity currentCode(ReferralPartnerEntity partner) {
        return codes.findByPartnerIdOrderByCreatedAtDesc(partner.getId()).stream()
                .filter(ReferralCodeEntity::isActive)
                .findFirst()
                .orElseGet(() -> attributionService.createCode(partner.getId()));
    }

    private Referee referee(ReferralAttributionEntity a, ReferralRewardEntity reward) {
        String name =
                Optional.ofNullable(a.getReferredOrgId())
                        .flatMap(organizations::findByOrgId)
                        .map(OrganizationEntity::getDisplayName)
                        .orElse(null);
        RefereeState state;
        if (a.getStatus() == Referral.AttributionStatus.REJETEE
                || a.getStatus() == Referral.AttributionStatus.ANNULEE
                || (reward != null && reward.getStatus() == Referral.RewardStatus.REPRISE)) {
            state = RefereeState.NON_RETENUE;
        } else if (reward != null && reward.getStatus() == Referral.RewardStatus.VERSEE) {
            state = RefereeState.MOIS_APPLIQUE;
        } else if (reward != null) {
            state = RefereeState.MOIS_GAGNE;
        } else if (a.getStatus() == Referral.AttributionStatus.QUALIFIEE) {
            state = RefereeState.CLIENTE_EN_VERIFICATION;
        } else if (a.getReferredOrgId() != null) {
            state = RefereeState.EN_ESSAI;
        } else {
            state = RefereeState.DEMANDE_RECUE;
        }
        return new Referee(
                name,
                a.getCreatedAt(),
                state,
                reward != null && state == RefereeState.MOIS_APPLIQUE ? reward.getAppliedAt() : null);
    }

    /** Nouveau code ; l'ancien reste valable {@code old-code-days} jours. */
    @Transactional
    public MeView regenerateCode(String orgId) {
        requireEnabled();
        ReferralPartnerEntity partner = clientPartner(orgId);
        LocalDateTime until = LocalDateTime.now().plusDays(settings.oldCodeDays());
        for (ReferralCodeEntity c : codes.findByPartnerIdOrderByCreatedAtDesc(partner.getId())) {
            if (c.isActive()) {
                c.setActive(false);
                c.setValidUntil(until);
                codes.save(c);
            }
        }
        attributionService.createCode(partner.getId());
        return me(orgId, true);
    }

    /** Afficher ou non le nom de l'agence à ses filleuls (spec 9.2). */
    @Transactional
    public MeView setShowName(String orgId, boolean showName) {
        requireEnabled();
        ReferralPartnerEntity partner = clientPartner(orgId);
        partner.setShowName(showName);
        partners.save(partner);
        return me(orgId, true);
    }

    /** Bandeau de l'écran Abonnement : mois offerts en attente, essai prolongé du filleul. */
    @Transactional(readOnly = true)
    public SubscriptionInfo subscriptionInfo(String orgId) {
        requireEnabled();
        ReferralCreditService.Pending pending = credits.pending(orgId);
        Optional<ReferralAttributionEntity> referred =
                attributions.findByReferredOrgId(orgId).stream()
                        .filter(a -> ReferralAttributionService.LIVE.contains(a.getStatus()))
                        .findFirst();
        LocalDateTime trialEnd =
                subscriptions
                        .findByOrgId(orgId)
                        .filter(
                                s ->
                                        s.getStatus() == SubscriptionStatus.TRIAL
                                                && s.getPlan() == null)
                        .map(s -> s.getTrialEndsAt())
                        .orElse(null);
        String by =
                referred.flatMap(a -> partners.findById(a.getPartnerId()))
                        .filter(ReferralPartnerEntity::isShowName)
                        .map(ReferralPartnerEntity::getCompanyName)
                        .orElse(null);
        return new SubscriptionInfo(
                pending.count(),
                pending.capReached(),
                referred.isPresent() && trialEnd != null,
                by,
                trialEnd);
    }

    // ── Public ───────────────────────────────────────────────────────────────

    /** Vérification publique d'un code : jamais le nom du parrain. */
    @Transactional(readOnly = true)
    public CodeCheck check(String code) {
        requireEnabled();
        ReferralCodeEntity c =
                attributionService
                        .usableCode(code)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Referral.PartnerType type =
                partners.findById(c.getPartnerId())
                        .map(ReferralPartnerEntity::getType)
                        .orElse(Referral.PartnerType.CLIENT);
        return new CodeCheck(true, type);
    }

    /**
     * Candidature au programme partenaires. Les particuliers sans statut sont enregistrés refusés
     * (R-PAR-15) ; l'équipe étudie les autres. Un accusé de réception part au contact.
     */
    @Transactional
    public ApplicationResult apply(Application a) {
        requireEnabled();
        if (a == null || !Boolean.TRUE.equals(a.consent())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "CONSENT_REQUIRED: cochez la case pour accepter le traitement de votre"
                            + " candidature.");
        }
        String company = trim(a.companyName(), 255);
        String contact = trim(a.contactName(), 255);
        String email = trim(a.email(), 255);
        if (company == null || contact == null || email == null || a.legalStatus() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "FIELDS_REQUIRED: raison sociale, statut, nom et e-mail sont obligatoires.");
        }
        if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "EMAIL_INVALID: adresse e-mail invalide.");
        }
        boolean individual = a.legalStatus() == Referral.LegalStatus.PARTICULIER;
        String ice = individual ? null : partnerIce(a.ice());
        ReferralPartnerEntity p = new ReferralPartnerEntity();
        p.setType(Referral.PartnerType.PARTENAIRE);
        p.setCompanyName(company);
        p.setLegalStatus(a.legalStatus());
        p.setIce(ice);
        p.setContactName(contact);
        p.setContactEmail(email);
        p.setContactPhone(trim(a.phone(), 50));
        p.setCity(trim(a.city(), 100));
        p.setPitch(trim(a.pitch(), 2000));
        p.setConsentText(PARTNER_CONSENT_TEXT);
        p.setConsentAt(LocalDateTime.now());
        p.setShowName(true);
        if (individual) {
            p.setStatus(Referral.PartnerStatus.REFUSE);
            p.setStatusReason("Statut non accepté");
        } else {
            p.setStatus(Referral.PartnerStatus.CANDIDAT);
        }
        partners.save(p);
        events.publishEvent(
                individual
                        ? ReferralMail.of(
                                email,
                                "Votre candidature au programme partenaires",
                                "Merci pour votre intérêt. Le programme partenaires d'Atlas"
                                        + " Immobilier est ouvert aux sociétés et aux"
                                        + " auto-entrepreneurs disposant d'un ICE ; nous ne pouvons"
                                        + " pas retenir votre candidature en tant que particulier.",
                                settings.publicBaseUrl() + "/biz/partenaires")
                        : ReferralMail.of(
                                email,
                                "Nous avons bien reçu votre candidature",
                                // Texte fixe : le formulaire est public, l'adresse n'est pas
                                // vérifiée ; rien de ce que le visiteur a tapé n'est renvoyé.
                                "Merci, nous avons bien reçu votre candidature au programme"
                                        + " partenaires d'Atlas Immobilier. Notre équipe vous"
                                        + " répond sous 5 jours ouvrés.",
                                settings.publicBaseUrl() + "/biz/partenaires"));
        return new ApplicationResult(p.getStatus());
    }

    /** Une société ou un auto-entrepreneur n'est partenaire qu'avec son ICE (R-PAR-15). */
    static String partnerIce(String raw) {
        String ice = raw == null ? "" : raw.replaceAll("\\s", "");
        if (!ice.matches("\\d{15}")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "ICE_REQUIRED: indiquez l'ICE de la société ou de l'auto-entreprise (15"
                            + " chiffres).");
        }
        return ice;
    }

    static String trim(String v, int max) {
        if (v == null) {
            return null;
        }
        String t = v.trim();
        if (t.isEmpty()) {
            return null;
        }
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** E-mail de la plateforme vers un recommandant (jamais vers une adresse saisie par lui). */
    static final class ReferralMail {
        private ReferralMail() {}

        static PlatformAlert of(String email, String subject, String text, String link) {
            return new PlatformAlert(
                    PlatformAlert.Audience.AGENCY,
                    null,
                    email,
                    text,
                    subject,
                    null,
                    link,
                    false,
                    true);
        }
    }
}
