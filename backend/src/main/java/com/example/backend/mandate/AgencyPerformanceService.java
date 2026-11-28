package com.example.backend.mandate;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.MandateOfferEntity;
import com.example.backend.entity.MandateProposalEntity;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.AgencyZoneRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateOfferRepository;
import com.example.backend.repository.MandateProposalRepository;
import com.example.backend.repository.MandateRepository;
import com.example.backend.repository.MandateRequestRepository;
import com.example.backend.repository.MessageRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.TenantContext;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Indice de performance d'une agence, mesuré dans Atlas sur les 12 derniers mois : ce que l'agence
 * a fait, pas ce qu'elle déclare. Cinq indicateurs, chacun avec son échantillon :
 *
 * <ul>
 *   <li>délai de première réponse aux leads du web : portail, portails tiers (minutes, médiane) ;
 *   <li>délai de proposition sur la bourse (heures, médiane) ;
 *   <li>délai entre la signature du mandat et la première offre transmise (jours, médiane) ;
 *   <li>écart entre le prix affiché et l'offre acceptée (%, médiane) ;
 *   <li>mandats menés à terme (part des mandats clos qui ont abouti).
 * </ul>
 *
 * <p>Pas de note composite : un chiffre unique masquerait sur quoi l'agence est forte. Chaque
 * indicateur est comparé à la médiane des agences vérifiées des mêmes villes. L'agence voit
 * toujours son indice ; il n'est montré aux propriétaires que si elle le publie, et seulement pour
 * les indicateurs qui ont au moins {@value #MIN_SAMPLE} mesures.
 */
@Service
public class AgencyPerformanceService {

    static final int MIN_SAMPLE = 3;
    static final int WINDOW_DAYS = 365;
    static final String SECTION = "marketplace";
    static final String PUBLIC_KEY = "performancePublic";

    /** Actions qui valent réponse à un lead. */
    static final Set<ActivityType> RESPONSE_TYPES =
            Set.of(
                    ActivityType.NOTE,
                    ActivityType.STATUS_CHANGE,
                    ActivityType.APPOINTMENT_CREATED,
                    ActivityType.APPOINTMENT_SCHEDULED,
                    ActivityType.MESSAGE_SENT,
                    ActivityType.CONVERSATION_REPLY);

    public enum Metric {
        LEAD_RESPONSE_MINUTES(true),
        PROPOSAL_HOURS(true),
        FIRST_OFFER_DAYS(true),
        PRICE_GAP_PERCENT(false),
        COMPLETION_RATE(false);

        /** {@code true} : plus la valeur est basse, mieux c'est. */
        public final boolean lowerIsBetter;

        Metric(boolean lowerIsBetter) {
            this.lowerIsBetter = lowerIsBetter;
        }
    }

    /**
     * {@code value} : nul sans mesure ; {@code peerMedian} : médiane des agences vérifiées des
     * mêmes villes (nulle si moins de 2 agences mesurées) ; {@code reliable} : au moins {@value
     * #MIN_SAMPLE} mesures.
     */
    public record Indicator(
            Metric metric, Double value, int sample, Double peerMedian, boolean reliable) {}

    public record Performance(
            String agencyOrgId,
            boolean published,
            int windowDays,
            int minSample,
            Double rating,
            int reviews,
            List<Indicator> indicators) {}

    private final DossierRepository dossiers;
    private final ActivityRepository activities;
    private final MessageRepository messages;
    private final MandateProposalRepository proposals;
    private final MandateRequestRepository requests;
    private final MandateRepository mandates;
    private final MandateOfferRepository offers;
    private final AnnonceRepository annonces;
    private final AgencyZoneRepository zones;
    private final OrganizationSettingsRepository settings;
    private final AgencyDirectoryService directory;
    private final OrgScope orgScope;

    public AgencyPerformanceService(
            DossierRepository dossiers,
            ActivityRepository activities,
            MessageRepository messages,
            MandateProposalRepository proposals,
            MandateRequestRepository requests,
            MandateRepository mandates,
            MandateOfferRepository offers,
            AnnonceRepository annonces,
            AgencyZoneRepository zones,
            OrganizationSettingsRepository settings,
            AgencyDirectoryService directory,
            OrgScope orgScope) {
        this.dossiers = dossiers;
        this.activities = activities;
        this.messages = messages;
        this.proposals = proposals;
        this.requests = requests;
        this.mandates = mandates;
        this.offers = offers;
        this.annonces = annonces;
        this.zones = zones;
        this.settings = settings;
        this.directory = directory;
        this.orgScope = orgScope;
    }

    // ---------------------------------------------------------------- côté agence

    /** Indice privé de l'agence courante, tous indicateurs, avec la médiane de ses villes. */
    @Transactional(readOnly = true)
    public Performance mine() {
        return performance(requireOrg(), false);
    }

    /** Publie ou retire l'indice ; réservé à l'administrateur et aux managers. */
    @Transactional
    public Performance publish(boolean published) {
        if (!AccessPolicy.isManagerOrAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN: seuls l'administrateur et les managers publient l'indice.");
        }
        String orgId = requireOrg();
        OrganizationSettings entity =
                settings.findByOrgId(orgId)
                        .orElseGet(
                                () -> {
                                    OrganizationSettings created = new OrganizationSettings();
                                    created.setOrgId(orgId);
                                    return created;
                                });
        Map<String, Object> all =
                entity.getSettings() == null
                        ? new HashMap<>()
                        : new HashMap<>(entity.getSettings());
        Map<String, Object> section = new HashMap<>();
        if (all.get(SECTION) instanceof Map<?, ?> existing) {
            existing.forEach((k, v) -> section.put(String.valueOf(k), v));
        }
        section.put(PUBLIC_KEY, published);
        all.put(SECTION, section);
        entity.setSettings(all);
        settings.save(entity);
        return performance(orgId, false);
    }

    // ---------------------------------------------------------------- côté propriétaire

    /**
     * Indices publiés des agences demandées, réduits aux indicateurs fiables. Une agence qui n'a
     * pas publié, ou qui n'a aucun indicateur fiable, n'apparaît pas.
     */
    @Transactional(readOnly = true)
    public List<Performance> published(Collection<String> orgIds) {
        List<Performance> out = new ArrayList<>();
        for (String orgId : new HashSet<>(orgIds)) {
            if (orgId == null || !isPublished(orgId) || !directory.isVerified(orgId)) {
                continue;
            }
            Performance p = performance(orgId, true);
            if (!p.indicators().isEmpty()) {
                out.add(p);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- calcul

    Performance performance(String orgId, boolean reliableOnly) {
        Map<Metric, Sample> own = measure(orgId);
        Map<Metric, Double> peers = peerMedians(orgId);
        List<Indicator> indicators = new ArrayList<>();
        for (Metric m : Metric.values()) {
            Sample s = own.get(m);
            boolean reliable = s.size() >= MIN_SAMPLE;
            if (reliableOnly && !reliable) {
                continue;
            }
            indicators.add(new Indicator(m, s.value(), s.size(), peers.get(m), reliable));
        }
        AgencyDirectoryService.Rating rating = directory.rating(orgId);
        return new Performance(
                orgId,
                isPublished(orgId),
                WINDOW_DAYS,
                MIN_SAMPLE,
                rating.average(),
                rating.count(),
                indicators);
    }

    /** Valeur et taille d'échantillon d'un indicateur. */
    record Sample(Double value, int size) {
        static final Sample EMPTY = new Sample(null, 0);
    }

    Map<Metric, Sample> measure(String orgId) {
        LocalDateTime since = LocalDateTime.now().minusDays(WINDOW_DAYS);
        Map<Metric, Sample> out = new LinkedHashMap<>();
        out.put(Metric.LEAD_RESPONSE_MINUTES, orgScope.as(orgId, () -> leadResponse(orgId, since)));
        out.put(Metric.PROPOSAL_HOURS, orgScope.unfiltered(() -> proposalDelay(orgId, since)));
        List<MandateEntity> own =
                orgScope.unfiltered(
                        () ->
                                mandates.findByAgencyOrgIdOrderByCreatedAtDesc(orgId).stream()
                                        .filter(
                                                m ->
                                                        m.getCreatedAt() == null
                                                                || m.getCreatedAt().isAfter(since))
                                        .toList());
        Map<Long, List<MandateOfferEntity>> offersByMandate = new HashMap<>();
        orgScope.unfiltered(
                () -> {
                    for (MandateEntity m : own) {
                        offersByMandate.put(
                                m.getId(), offers.findByMandateIdOrderByCreatedAtDesc(m.getId()));
                    }
                    return null;
                });
        out.put(Metric.FIRST_OFFER_DAYS, firstOfferDelay(own, offersByMandate));
        out.put(
                Metric.PRICE_GAP_PERCENT,
                orgScope.unfiltered(() -> priceGap(own, offersByMandate)));
        out.put(Metric.COMPLETION_RATE, completion(own));
        return out;
    }

    /** Minutes entre l'arrivée d'un lead du web et la première action humaine. */
    private Sample leadResponse(String orgId, LocalDateTime since) {
        Map<Long, LocalDateTime> created = new HashMap<>();
        for (Object[] row : dossiers.findWebLeadTimes(orgId, MARKETPLACE_SOURCE, since)) {
            created.put((Long) row[0], (LocalDateTime) row[1]);
        }
        if (created.isEmpty()) {
            return Sample.EMPTY;
        }
        Map<Long, LocalDateTime> first = new HashMap<>();
        Function<Object[], Void> keep =
                row -> {
                    first.merge(
                            (Long) row[0], (LocalDateTime) row[1], (a, b) -> a.isBefore(b) ? a : b);
                    return null;
                };
        activities.findFirstHumanActivity(created.keySet(), RESPONSE_TYPES).forEach(keep::apply);
        messages.findFirstOutbound(created.keySet()).forEach(keep::apply);
        List<Double> minutes = new ArrayList<>();
        first.forEach(
                (id, at) -> {
                    LocalDateTime c = created.get(id);
                    if (c != null && !at.isBefore(c)) {
                        minutes.add((double) Duration.between(c, at).toMinutes());
                    }
                });
        return new Sample(round(median(minutes), 0), minutes.size());
    }

    /** Heures entre l'ouverture d'une demande à la bourse et la proposition de l'agence. */
    private Sample proposalDelay(String orgId, LocalDateTime since) {
        List<Double> hours = new ArrayList<>();
        for (MandateProposalEntity p : proposals.findByAgencyOrgIdOrderByCreatedAtDesc(orgId)) {
            if (p.getCreatedAt() == null || p.getCreatedAt().isBefore(since)) {
                continue;
            }
            requests.findById(p.getRequestId())
                    .filter(
                            r ->
                                    r.getOpenedAt() != null
                                            && !p.getCreatedAt().isBefore(r.getOpenedAt()))
                    .ifPresent(
                            r ->
                                    hours.add(
                                            Duration.between(r.getOpenedAt(), p.getCreatedAt())
                                                            .toMinutes()
                                                    / 60.0));
        }
        return new Sample(round(median(hours), 1), hours.size());
    }

    /** Jours entre la signature du mandat et la première offre transmise au propriétaire. */
    private static Sample firstOfferDelay(
            List<MandateEntity> own, Map<Long, List<MandateOfferEntity>> offersByMandate) {
        List<Double> days = new ArrayList<>();
        for (MandateEntity m : own) {
            if (m.getSignedAt() == null) {
                continue;
            }
            offersByMandate.getOrDefault(m.getId(), List.of()).stream()
                    .map(MandateOfferEntity::getCreatedAt)
                    .filter(at -> at != null && !at.isBefore(m.getSignedAt()))
                    .min(LocalDateTime::compareTo)
                    .ifPresent(
                            at -> days.add(Duration.between(m.getSignedAt(), at).toHours() / 24.0));
        }
        return new Sample(round(median(days), 1), days.size());
    }

    /**
     * Écart, en %, entre l'offre acceptée et le prix affiché du bien (négatif : sous le prix). Prix
     * affiché : l'annonce du mandat, sinon le prix souhaité de la demande.
     */
    private Sample priceGap(
            List<MandateEntity> own, Map<Long, List<MandateOfferEntity>> offersByMandate) {
        List<Double> gaps = new ArrayList<>();
        for (MandateEntity m : own) {
            BigDecimal accepted =
                    offersByMandate.getOrDefault(m.getId(), List.of()).stream()
                            .filter(o -> MandateOfferEntity.OFFER_ACCEPTED.equals(o.getStatus()))
                            .map(MandateOfferEntity::getAmount)
                            .findFirst()
                            .orElse(null);
            if (accepted == null) {
                continue;
            }
            BigDecimal asked =
                    annonces.findFirstByMandateIdOrderByIdAsc(m.getId())
                            .map(Annonce::getPrice)
                            .orElseGet(
                                    () ->
                                            m.getRequestId() == null
                                                    ? null
                                                    : requests.findById(m.getRequestId())
                                                            .map(r -> r.getExpectedPrice())
                                                            .orElse(null));
            if (asked == null || asked.signum() <= 0) {
                continue;
            }
            gaps.add((accepted.doubleValue() / asked.doubleValue() - 1) * 100);
        }
        return new Sample(round(median(gaps), 1), gaps.size());
    }

    /**
     * Part des mandats clos qui ont abouti (vendu ou loué) ; résiliés et expirés comptent contre.
     */
    private static Sample completion(List<MandateEntity> own) {
        int done = 0;
        int closed = 0;
        for (MandateEntity m : own) {
            String s = m.getStatus();
            if (MandateEntity.MANDATE_COMPLETED.equals(s)) {
                done++;
                closed++;
            } else if (MandateEntity.MANDATE_TERMINATED.equals(s)
                    || MandateEntity.MANDATE_EXPIRED.equals(s)) {
                closed++;
            }
        }
        return closed == 0 ? Sample.EMPTY : new Sample(round(done * 100.0 / closed, 0), closed);
    }

    /** Médiane, indicateur par indicateur, des autres agences vérifiées des mêmes villes. */
    private Map<Metric, Double> peerMedians(String orgId) {
        Set<String> cities = citiesOf(orgId);
        Map<Metric, List<Double>> values = new HashMap<>();
        if (!cities.isEmpty()) {
            Set<String> peers = new HashSet<>();
            orgScope.unfiltered(
                    () -> {
                        zones.findAll().stream()
                                .filter(
                                        z ->
                                                cities.contains(
                                                        AgencyDirectoryService.norm(z.getCity())))
                                .forEach(z -> peers.add(z.getOrgId()));
                        return null;
                    });
            peers.remove(orgId);
            for (String peer : peers) {
                if (!directory.isVerified(peer)) {
                    continue;
                }
                measure(peer)
                        .forEach(
                                (m, s) -> {
                                    if (s.size() >= MIN_SAMPLE && s.value() != null) {
                                        values.computeIfAbsent(m, k -> new ArrayList<>())
                                                .add(s.value());
                                    }
                                });
            }
        }
        Map<Metric, Double> out = new HashMap<>();
        values.forEach((m, list) -> out.put(m, list.size() >= 2 ? round(median(list), 1) : null));
        return out;
    }

    private Set<String> citiesOf(String orgId) {
        Set<String> cities = new HashSet<>();
        orgScope.unfiltered(
                () -> {
                    zones.findByOrgIdOrderByCityAscDistrictAsc(orgId)
                            .forEach(z -> cities.add(AgencyDirectoryService.norm(z.getCity())));
                    return null;
                });
        return cities;
    }

    boolean isPublished(String orgId) {
        return orgScope.unfiltered(
                () ->
                        settings.findByOrgId(orgId)
                                .map(OrganizationSettings::getSettings)
                                .map(s -> s.get(SECTION))
                                .filter(Map.class::isInstance)
                                .map(m -> Boolean.TRUE.equals(((Map<?, ?>) m).get(PUBLIC_KEY)))
                                .orElse(false));
    }

    static Double median(List<Double> values) {
        if (values.isEmpty()) {
            return null;
        }
        List<Double> sorted = values.stream().sorted().toList();
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }

    private static Double round(Double v, int decimals) {
        if (v == null) {
            return null;
        }
        double f = Math.pow(10, decimals);
        return Math.round(v * f) / f;
    }

    private static String requireOrg() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Organisation inconnue");
        }
        return orgId;
    }

    /** Dossiers créés par la bourse aux mandats : ce ne sont pas des leads à rappeler. */
    static final String MARKETPLACE_SOURCE = "BOURSE_MANDATS";
}
