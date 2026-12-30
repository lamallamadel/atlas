package com.example.backend.referral;

import com.example.backend.billing.AgencySubscriptionEntity;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.BillingPeriod;
import com.example.backend.billing.InvoicePaidEvent;
import com.example.backend.billing.SubscriptionStatus;
import com.example.backend.deals.DossierIdentity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;

/**
 * Attributions du parrainage (SF-14) : création depuis une demande de démo (lien ou code), règles
 * d'exclusion (R-PAR-01, R-PAR-03), rattachement à l'agence créée avec l'essai prolongé (R-PAR-11),
 * qualification par les paiements (R-PAR-04) et tâche quotidienne.
 */
@Service
public class ReferralAttributionService {

    private static final String DEMO_REQUESTS =
            "SELECT * FROM (SELECT d.id, d.case_type, d.status_code, d.created_at, "
                    + DossierIdentity.of(DossierIdentity.NAME, "d")
                    + " AS lead_name, "
                    + DossierIdentity.of(DossierIdentity.EMAIL, "d")
                    + " AS lead_email, "
                    + DossierIdentity.of(DossierIdentity.PHONE, "d")
                    + " AS lead_phone FROM dossier d WHERE d.archived_at IS NULL) demo";

    private static final Logger log = LoggerFactory.getLogger(ReferralAttributionService.class);

    /** Sans lettres ni chiffres ambigus (0/O, 1/I/L). */
    static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    static final int CODE_LENGTH = 6;

    /** Étapes du pipeline démo à partir desquelles la démo était déjà planifiée. */
    static final Set<String> DEMO_SCHEDULED_OR_LATER =
            Set.of("B2B_SCHEDULED", "B2B_DONE", "B2B_WON");

    static final Set<Referral.AttributionStatus> LIVE =
            EnumSet.of(Referral.AttributionStatus.EN_ATTENTE, Referral.AttributionStatus.QUALIFIEE);

    private static final SecureRandom RANDOM = new SecureRandom();

    /** Demande de démo lue dans le pipeline de la plateforme. */
    public record DemoRequest(
            Long id,
            String leadName,
            String leadEmail,
            String leadPhone,
            String statusCode,
            LocalDateTime createdAt) {}

    private final ReferralPartnerRepository partners;
    private final ReferralCodeRepository codes;
    private final ReferralAttributionRepository attributions;
    private final OrganizationRepository organizations;
    private final AgencySubscriptionRepository subscriptions;
    private final ReferralSettings settings;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public ReferralAttributionService(
            ReferralPartnerRepository partners,
            ReferralCodeRepository codes,
            ReferralAttributionRepository attributions,
            OrganizationRepository organizations,
            AgencySubscriptionRepository subscriptions,
            ReferralSettings settings,
            JdbcTemplate jdbc,
            Optional<Clock> clock) {
        this.partners = partners;
        this.codes = codes;
        this.attributions = attributions;
        this.organizations = organizations;
        this.subscriptions = subscriptions;
        this.settings = settings;
        this.jdbc = jdbc;
        this.clock = clock.orElse(Clock.systemDefaultZone());
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    // ── Codes ─────────────────────────────────────────────────────────────────

    /** Nouveau code actif pour un recommandant. */
    @Transactional
    public ReferralCodeEntity createCode(Long partnerId) {
        String code;
        int tries = 0;
        do {
            StringBuilder b = new StringBuilder(CODE_LENGTH);
            for (int i = 0; i < CODE_LENGTH; i++) {
                b.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            code = b.toString();
        } while (codes.existsByCode(code) && ++tries < 20);
        ReferralCodeEntity c = new ReferralCodeEntity();
        c.setPartnerId(partnerId);
        c.setCode(code);
        c.setActive(true);
        return codes.save(c);
    }

    /** Code saisi ou lu dans un lien, normalisé (majuscules, sans espaces). */
    public static String normalize(String code) {
        if (code == null) {
            return null;
        }
        String c = code.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return c.isEmpty() || c.length() > 16 ? null : c;
    }

    /** Code utilisable aujourd'hui, d'un recommandant actif. */
    @Transactional(readOnly = true)
    public Optional<ReferralCodeEntity> usableCode(String raw) {
        String code = normalize(raw);
        if (code == null) {
            return Optional.empty();
        }
        LocalDateTime now = now();
        return codes.findByCode(code)
                .filter(c -> c.isActive() || (c.getValidUntil() != null))
                .filter(c -> c.getValidUntil() == null || c.getValidUntil().isAfter(now))
                .filter(
                        c ->
                                partners.findById(c.getPartnerId())
                                        .map(p -> p.getStatus() == Referral.PartnerStatus.ACTIF)
                                        .orElse(false));
    }

    // ── Demande de démo avec un code ─────────────────────────────────────────

    /**
     * Une demande de démo de la vitrine porte un code : attribution en attente, ou rejetée tout de
     * suite si une exclusion s'applique. Un code inconnu est ignoré. Le premier parrain enregistré
     * pour la même adresse e-mail est retenu (R-PAR-01).
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onDemoLead(ReferralLeadSubmitted lead) {
        try {
            recordLead(lead);
        } catch (RuntimeException e) {
            log.warn(
                    "Parrainage non enregistré pour la demande {} : {}",
                    lead.dossierId(),
                    e.getMessage());
        }
    }

    void recordLead(ReferralLeadSubmitted lead) {
        if (!settings.enabled()) {
            return;
        }
        Optional<ReferralCodeEntity> code = usableCode(lead.code());
        if (code.isEmpty() || lead.dossierId() == null) {
            return;
        }
        if (attributions.findByDossierId(lead.dossierId()).stream()
                .anyMatch(a -> LIVE.contains(a.getStatus()))) {
            return;
        }
        if (lead.email() != null
                && attributions.findByLeadEmailIgnoreCase(lead.email()).stream()
                        .anyMatch(a -> LIVE.contains(a.getStatus()))) {
            return;
        }
        ReferralPartnerEntity partner = partners.findById(code.get().getPartnerId()).orElseThrow();
        ReferralAttributionEntity a = new ReferralAttributionEntity();
        a.setPartnerId(partner.getId());
        a.setCodeId(code.get().getId());
        a.setDossierId(lead.dossierId());
        a.setLeadName(lead.name());
        a.setLeadEmail(lead.email());
        a.setLeadPhone(lead.phone());
        a.setSource(
                lead.fromLink()
                        ? Referral.AttributionSource.LIEN
                        : Referral.AttributionSource.CODE);
        a.setFirstClickAt(firstClick(lead.clickedAtEpochMillis()));
        a.setStatus(Referral.AttributionStatus.EN_ATTENTE);
        applySignals(a, partner, signalsBeforeAgency(a, partner));
        attributions.save(a);
    }

    /** Date du premier clic donnée par le navigateur, bornée à la durée du lien. */
    LocalDateTime firstClick(Long epochMillis) {
        LocalDateTime now = now();
        if (epochMillis == null) {
            return now;
        }
        LocalDateTime t =
                LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault());
        LocalDateTime earliest = now.minusDays(settings.linkDays());
        return t.isAfter(now) ? now : t.isBefore(earliest) ? earliest : t;
    }

    // ── Exclusions (R-PAR-03) ────────────────────────────────────────────────

    /** Signaux connus avant la création de l'agence : téléphone, domaine, agence déjà cliente. */
    List<Referral.Signal> signalsBeforeAgency(
            ReferralAttributionEntity a, ReferralPartnerEntity partner) {
        List<Referral.Signal> signals = new ArrayList<>();
        Identity referrer = identity(partner);
        if (samePhone(a.getLeadPhone(), referrer.phones())) {
            signals.add(Referral.Signal.MEME_TELEPHONE);
        }
        if (sameDomain(a.getLeadEmail(), referrer.emails())) {
            signals.add(Referral.Signal.MEME_DOMAINE);
        }
        if (a.getLeadEmail() != null
                && organizations.findByContactEmailIgnoreCase(a.getLeadEmail()).stream()
                        .filter(ReferralAttributionService::isAgency)
                        .anyMatch(
                                o ->
                                        a.getLeadEmail().equalsIgnoreCase(o.getContactEmail())
                                                && !Objects.equals(o.getOrgId(), partner.getOrgId())
                                                && !Objects.equals(
                                                        o.getOrgId(), a.getReferredOrgId()))) {
            signals.add(Referral.Signal.DEJA_CLIENTE);
        }
        return signals;
    }

    /** Signaux une fois l'agence filleule connue : ICE, RC, téléphone, domaine, ancienneté. */
    List<Referral.Signal> signalsWithAgency(
            ReferralAttributionEntity a, ReferralPartnerEntity partner, OrganizationEntity org) {
        List<Referral.Signal> signals = new ArrayList<>(signalsBeforeAgency(a, partner));
        signals.remove(Referral.Signal.DEJA_CLIENTE);
        Identity referrer = identity(partner);
        if (org.getOrgId().equals(partner.getOrgId())
                || sameValue(org.getVerificationIce(), referrer.ices())) {
            signals.add(Referral.Signal.MEME_ICE);
        }
        if (sameValue(org.getVerificationRc(), referrer.rcs())) {
            signals.add(Referral.Signal.MEME_RC);
        }
        if (!signals.contains(Referral.Signal.MEME_TELEPHONE)
                && samePhone(org.getContactPhone(), referrer.phones())) {
            signals.add(Referral.Signal.MEME_TELEPHONE);
        }
        if (!signals.contains(Referral.Signal.MEME_DOMAINE)
                && sameDomain(org.getContactEmail(), referrer.emails())) {
            signals.add(Referral.Signal.MEME_DOMAINE);
        }
        // Agence créée avant le premier clic, ou qui a déjà payé : déjà cliente.
        boolean existedBefore =
                org.getCreatedAt() != null && org.getCreatedAt().isBefore(a.getFirstClickAt());
        boolean alreadyPaid =
                subscriptions
                        .findByOrgId(org.getOrgId())
                        .map(
                                s ->
                                        s.getPaidUntil() != null
                                                && s.getPaidUntil().isBefore(a.getFirstClickAt()))
                        .orElse(false);
        if (existedBefore || alreadyPaid) {
            signals.add(Referral.Signal.DEJA_CLIENTE);
        }
        return signals;
    }

    /** Enregistre les signaux ; le premier signal qui rejette rejette l'attribution. */
    void applySignals(
            ReferralAttributionEntity a, ReferralPartnerEntity partner, List<Referral.Signal> s) {
        List<String> names = new ArrayList<>();
        String rejection = null;
        for (Referral.Signal signal : s) {
            if (!names.contains(signal.name())) {
                names.add(signal.name());
            }
            if (rejection == null && signal.rejection() != null) {
                rejection = signal.rejection();
            }
        }
        a.setSignals(names.isEmpty() ? null : String.join(",", names));
        if (rejection != null && LIVE.contains(a.getStatus())) {
            a.setStatus(Referral.AttributionStatus.REJETEE);
            a.setReason(rejection);
        }
    }

    private record Identity(
            List<String> ices, List<String> rcs, List<String> phones, List<String> emails) {}

    /** Identifiants du recommandant : sa fiche et, pour un client, son organisation. */
    private Identity identity(ReferralPartnerEntity p) {
        List<String> ices = new ArrayList<>();
        List<String> rcs = new ArrayList<>();
        List<String> phones = new ArrayList<>();
        List<String> emails = new ArrayList<>();
        ices.add(p.getIce());
        rcs.add(p.getRc());
        phones.add(p.getContactPhone());
        emails.add(p.getContactEmail());
        if (p.getOrgId() != null) {
            organizations
                    .findByOrgId(p.getOrgId())
                    .ifPresent(
                            o -> {
                                ices.add(o.getVerificationIce());
                                rcs.add(o.getVerificationRc());
                                phones.add(o.getContactPhone());
                                emails.add(o.getContactEmail());
                            });
        }
        return new Identity(ices, rcs, phones, emails);
    }

    static boolean sameValue(String value, List<String> others) {
        String v = digitsAndLetters(value);
        return v != null
                && others.stream()
                        .map(ReferralAttributionService::digitsAndLetters)
                        .anyMatch(v::equals);
    }

    static boolean samePhone(String phone, List<String> others) {
        String v = lastDigits(phone);
        return v != null
                && others.stream().map(ReferralAttributionService::lastDigits).anyMatch(v::equals);
    }

    boolean sameDomain(String email, List<String> others) {
        String d = domain(email);
        if (d == null || settings.isPublicMailDomain(d)) {
            return false;
        }
        return others.stream().map(ReferralAttributionService::domain).anyMatch(d::equals);
    }

    static String domain(String email) {
        if (email == null || !email.contains("@")) {
            return null;
        }
        String d = email.substring(email.lastIndexOf('@') + 1).trim().toLowerCase(Locale.ROOT);
        return d.isEmpty() ? null : d;
    }

    private static String digitsAndLetters(String v) {
        if (v == null) {
            return null;
        }
        String s = v.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        return s.isEmpty() ? null : s;
    }

    /** Neuf derniers chiffres : 0612345678 et +212612345678 se comparent. */
    private static String lastDigits(String phone) {
        if (phone == null) {
            return null;
        }
        String d = phone.replaceAll("\\D", "");
        return d.length() < 8 ? null : d.substring(Math.max(0, d.length() - 9));
    }

    static boolean isAgency(OrganizationEntity o) {
        return !o.isOwner() && !OrganizationEntity.TYPE_PLATFORM.equals(o.getOrgType());
    }

    // ── Demandes de démo ─────────────────────────────────────────────────────

    /** Demande de démo de la plateforme (pipeline {@code CRM_LEAD_B2B_DEMO}). */
    @Transactional(readOnly = true)
    public Optional<DemoRequest> demoRequest(Long dossierId) {
        if (dossierId == null) {
            return Optional.empty();
        }
        return jdbc
                .query(
                        DEMO_REQUESTS + " WHERE id = ? AND case_type = 'CRM_LEAD_B2B_DEMO'",
                        (rs, i) ->
                                new DemoRequest(
                                        rs.getLong("id"),
                                        rs.getString("lead_name"),
                                        rs.getString("lead_email"),
                                        rs.getString("lead_phone"),
                                        rs.getString("status_code"),
                                        rs.getTimestamp("created_at") == null
                                                ? null
                                                : rs.getTimestamp("created_at").toLocalDateTime()),
                        dossierId)
                .stream()
                .findFirst();
    }

    /** Dernières demandes de démo, pour déclarer un parrain (recherche sur le nom ou l'e-mail). */
    @Transactional(readOnly = true)
    public List<DemoRequest> demoRequests(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return jdbc.query(
                DEMO_REQUESTS
                        + " WHERE case_type = 'CRM_LEAD_B2B_DEMO' AND (? = '' OR"
                        + " LOWER(lead_name) LIKE ? OR LOWER(lead_email) LIKE ?) ORDER BY"
                        + " created_at DESC LIMIT 50",
                (rs, i) ->
                        new DemoRequest(
                                rs.getLong("id"),
                                rs.getString("lead_name"),
                                rs.getString("lead_email"),
                                rs.getString("lead_phone"),
                                rs.getString("status_code"),
                                rs.getTimestamp("created_at") == null
                                        ? null
                                        : rs.getTimestamp("created_at").toLocalDateTime()),
                q,
                "%" + q + "%",
                "%" + q + "%");
    }

    // ── Rattachement à l'agence créée ────────────────────────────────────────

    /**
     * L'agence filleule est créée : l'attribution y est rattachée, les exclusions sont vérifiées,
     * et l'essai passe à {@code referee-trial-days} jours depuis la création de l'agence s'il n'est
     * pas déjà plus long (R-PAR-11).
     */
    @Transactional
    public ReferralAttributionEntity link(ReferralAttributionEntity a, String orgId) {
        OrganizationEntity org =
                organizations
                        .findByOrgId(orgId)
                        .filter(ReferralAttributionService::isAgency)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "AGENCY_NOT_FOUND: agence introuvable."));
        attributions.findByReferredOrgId(orgId).stream()
                .filter(o -> !o.getId().equals(a.getId()) && LIVE.contains(o.getStatus()))
                .findFirst()
                .ifPresent(
                        o -> {
                            throw new ResponseStatusException(
                                    HttpStatus.CONFLICT,
                                    "ALREADY_REFERRED: cette agence a déjà un parrain : "
                                            + partnerName(o.getPartnerId())
                                            + ". Le premier parrain enregistré est retenu.");
                        });
        ReferralPartnerEntity partner = partners.findById(a.getPartnerId()).orElseThrow();
        a.setReferredOrgId(orgId);
        applySignals(a, partner, signalsWithAgency(a, partner, org));
        if (a.getStatus() == Referral.AttributionStatus.EN_ATTENTE) {
            extendTrial(org);
        }
        return attributions.save(a);
    }

    /** L'agence créée depuis une démo est rattachée au parrainage de cette demande, s'il y en a un. */
    @Transactional
    public void linkDemo(Long dossierId, String orgId) {
        attributions.findByDossierId(dossierId).stream()
                .filter(a -> a.getStatus() == Referral.AttributionStatus.EN_ATTENTE)
                .filter(a -> a.getReferredOrgId() == null)
                .findFirst()
                .ifPresent(a -> link(a, orgId));
    }

    private void extendTrial(OrganizationEntity org) {
        LocalDateTime start = org.getCreatedAt() != null ? org.getCreatedAt() : now();
        LocalDateTime referralTrial = start.plusDays(settings.refereeTrialDays());
        AgencySubscriptionEntity s =
                subscriptions
                        .findByOrgId(org.getOrgId())
                        .orElseGet(
                                () -> {
                                    AgencySubscriptionEntity n = new AgencySubscriptionEntity();
                                    n.setOrgId(org.getOrgId());
                                    n.setStatus(SubscriptionStatus.TRIAL);
                                    n.setTrialEndsAt(referralTrial);
                                    return n;
                                });
        if (s.getStatus() == SubscriptionStatus.TRIAL
                && s.getPlan() == null
                && (s.getTrialEndsAt() == null || s.getTrialEndsAt().isBefore(referralTrial))) {
            s.setTrialEndsAt(referralTrial);
        }
        subscriptions.save(s);
    }

    String partnerName(Long partnerId) {
        return partners.findById(partnerId).map(ReferralPartnerEntity::getCompanyName).orElse("—");
    }

    // ── Qualification (R-PAR-04) ─────────────────────────────────────────────

    /** Facture payée par une agence filleule : un mois payé de plus, ou une année payée. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onInvoicePaid(InvoicePaidEvent paid) {
        try {
            countPayment(paid);
        } catch (RuntimeException e) {
            log.warn("Qualification du parrainage non mise à jour : {}", e.getMessage());
        }
    }

    void countPayment(InvoicePaidEvent paid) {
        if (paid.orgId() == null || paid.amountHtCents() <= 0) {
            return;
        }
        for (ReferralAttributionEntity a : attributions.findByReferredOrgId(paid.orgId())) {
            if (a.getStatus() != Referral.AttributionStatus.EN_ATTENTE) {
                continue;
            }
            if (paid.period() == BillingPeriod.ANNUAL) {
                if (a.getAnnualPaidAt() == null) {
                    a.setAnnualPaidAt(paid.paidAt() != null ? paid.paidAt() : now());
                }
            } else {
                a.setPaidMonths(a.getPaidMonths() + 1);
                if (a.getPaidMonths() >= settings.monthlyQualifyPayments()) {
                    qualify(a);
                }
            }
            attributions.save(a);
        }
    }

    private void qualify(ReferralAttributionEntity a) {
        a.setStatus(Referral.AttributionStatus.QUALIFIEE);
        a.setQualifiedAt(now());
    }

    // ── Tâche quotidienne ────────────────────────────────────────────────────

    /**
     * Rattache les demandes à l'agence créée avec la même adresse e-mail, qualifie les paiements
     * annuels après {@code annual-qualify-days} jours, annule les attributions sans agence après
     * {@code abandon-days} jours. Renvoie le nombre d'attributions modifiées.
     */
    @Transactional
    public int dailyRun() {
        if (!settings.enabled()) {
            return 0;
        }
        LocalDateTime now = now();
        int changed = 0;
        Map<String, List<OrganizationEntity>> byEmail = new java.util.HashMap<>();
        for (OrganizationEntity o : organizations.findAll()) {
            if (isAgency(o) && o.getContactEmail() != null) {
                byEmail.computeIfAbsent(
                                o.getContactEmail().toLowerCase(Locale.ROOT),
                                k -> new ArrayList<>())
                        .add(o);
            }
        }
        for (ReferralAttributionEntity a :
                attributions.findByStatusOrderByCreatedAtDesc(
                        Referral.AttributionStatus.EN_ATTENTE)) {
            if (a.getReferredOrgId() == null) {
                Optional<OrganizationEntity> match =
                        a.getLeadEmail() == null
                                ? Optional.empty()
                                : byEmail
                                        .getOrDefault(
                                                a.getLeadEmail().toLowerCase(Locale.ROOT),
                                                List.of())
                                        .stream()
                                        .filter(
                                                o ->
                                                        o.getCreatedAt() == null
                                                                || !o.getCreatedAt()
                                                                        .isBefore(
                                                                                a.getCreatedAt()
                                                                                        .minusDays(
                                                                                                1)))
                                        .findFirst();
                if (match.isPresent()) {
                    try {
                        link(a, match.get().getOrgId());
                        changed++;
                    } catch (ResponseStatusException e) {
                        log.debug("Rattachement automatique impossible : {}", e.getReason());
                    }
                } else if (a.getCreatedAt() != null
                        && a.getCreatedAt().plusDays(settings.abandonDays()).isBefore(now)) {
                    a.setStatus(Referral.AttributionStatus.ANNULEE);
                    a.setReason("Agence non créée après " + settings.abandonDays() + " jours");
                    attributions.save(a);
                    changed++;
                }
            } else if (a.getAnnualPaidAt() != null
                    && !a.getAnnualPaidAt().plusDays(settings.annualQualifyDays()).isAfter(now)) {
                qualify(a);
                attributions.save(a);
                changed++;
            }
        }
        return changed;
    }
}
