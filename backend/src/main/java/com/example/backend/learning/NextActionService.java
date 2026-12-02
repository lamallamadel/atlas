package com.example.backend.learning;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.owner.PriceReferenceService;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.MessageRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.security.DossierScope;
import com.example.backend.service.DossierStatusCodeValidationService;
import com.example.backend.util.TenantContext;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Suggestions d'action (phase 2) : trois règles tirées des constats de l'agence (page « Gagnés et
 * perdus »), évaluées toutes les 15 minutes sur les dossiers ouverts.
 *
 * <ul>
 *   <li>{@code LEAD_UNANSWERED} : nouveau dossier sans contact noté après 15 minutes ;
 *   <li>{@code STAGE_STALLED} : dossier resté à une étape plus longtemps que 3 dossiers gagnés sur
 *       4 de l'agence (5 gagnés au moins à cette étape) ;
 *   <li>{@code PRICE_ABOVE_REFERENCE} : bien plus de 15 % au-dessus du repère, quand l'agence gagne
 *       moins souvent dans ce cas (5 dossiers clos au moins).
 * </ul>
 *
 * <p>Par défaut l'agence est en <strong>observation</strong> ({@code SHADOW}) : les suggestions
 * sont enregistrées et mesurées, pas montrées. L'administrateur ou un manager les affiche ({@code
 * ON}) quand la mesure le convainc, ou les coupe ({@code OFF}).
 */
@Service
public class NextActionService {

    public static final String LEAD_UNANSWERED = "LEAD_UNANSWERED";
    public static final String STAGE_STALLED = "STAGE_STALLED";
    public static final String PRICE_ABOVE_REFERENCE = "PRICE_ABOVE_REFERENCE";
    static final List<String> RULES =
            List.of(LEAD_UNANSWERED, STAGE_STALLED, PRICE_ABOVE_REFERENCE);

    public enum Mode {
        OFF,
        SHADOW,
        ON
    }

    static final String SECTION = "learning";
    static final String MODE_KEY = "nextActions";
    static final Set<DossierStatus> CLOSED = Set.of(DossierStatus.WON, DossierStatus.LOST);
    static final int OPEN_WINDOW_DAYS = 180;
    static final long UNANSWERED_AFTER_MINUTES = 15;
    static final long UNANSWERED_UNTIL_DAYS = 7;
    static final double MIN_STALL_DAYS = 1.0;
    static final long EVIDENCE_TTL_MINUTES = 60;

    /** Espace insécable : « 12 j », « 60 % » ne se coupent pas en fin de ligne. */
    static final String NBSP = "\u00a0";

    private final NextActionSignalRepository signals;
    private final DossierOutcomeRepository outcomes;
    private final WinLossService winLoss;
    private final PriceGapCalculator priceGaps;
    private final ActivityRepository activities;
    private final MessageRepository messages;
    private final AnnonceRepository annonces;
    private final OrganizationSettingsRepository settings;
    private final DossierStatusCodeValidationService referentials;
    private final Map<String, CachedEvidence> evidenceCache = new ConcurrentHashMap<>();

    public NextActionService(
            NextActionSignalRepository signals,
            DossierOutcomeRepository outcomes,
            WinLossService winLoss,
            PriceGapCalculator priceGaps,
            ActivityRepository activities,
            MessageRepository messages,
            AnnonceRepository annonces,
            OrganizationSettingsRepository settings,
            DossierStatusCodeValidationService referentials) {
        this.signals = signals;
        this.outcomes = outcomes;
        this.winLoss = winLoss;
        this.priceGaps = priceGaps;
        this.activities = activities;
        this.messages = messages;
        this.annonces = annonces;
        this.settings = settings;
        this.referentials = referentials;
    }

    // ------------------------------------------------------------------ constats de l'agence

    /** Temps passé à une étape par les gagnés (3e quartile) et les perdus (médiane). */
    record StageEvidence(String label, int wonCount, double wonP75Days, Double lostMedianDays) {}

    /** Ce que les dossiers clos de l'agence (12 mois) disent, pour justifier une suggestion. */
    record Evidence(
            Double winRate,
            Double fastContactRate,
            int fastContactClosed,
            Double laterContactRate,
            int laterContactClosed,
            Double wellAboveRate,
            int wellAboveClosed,
            Map<String, StageEvidence> stages) {}

    private record CachedEvidence(LocalDateTime at, Evidence evidence) {}

    Evidence evidence(String orgId) {
        CachedEvidence cached = evidenceCache.get(orgId);
        if (cached != null
                && cached.at().isAfter(LocalDateTime.now().minusMinutes(EVIDENCE_TTL_MINUTES))) {
            return cached.evidence();
        }
        Evidence e = computeEvidence(orgId);
        evidenceCache.put(orgId, new CachedEvidence(LocalDateTime.now(), e));
        return e;
    }

    void forgetEvidence(String orgId) {
        evidenceCache.remove(orgId);
    }

    private Evidence computeEvidence(String orgId) {
        WinLossService.WinLoss wl = winLoss.forOrg(orgId, 12);
        WinLossService.Segment fast = null;
        int laterClosed = 0;
        int laterWon = 0;
        for (WinLossService.Segment s : wl.byFirstContact()) {
            if ("UNDER_15_MIN".equals(s.key())) {
                fast = s;
            } else {
                laterClosed += s.closed();
                laterWon += s.won();
            }
        }
        WinLossService.Segment wellAbove =
                wl.byPriceGap().stream()
                        .filter(s -> "WELL_ABOVE".equals(s.key()))
                        .findFirst()
                        .orElse(null);

        WinLossService.Closed closed = winLoss.closed(orgId, 12);
        WinLossService.StageDurations durations =
                winLoss.stageDurations(closed.rows(), closed.dossiers());
        Map<String, StageEvidence> stages = new HashMap<>();
        durations
                .won()
                .forEach(
                        (code, days) -> {
                            if (days.size() < WinLossService.MIN_SAMPLE) {
                                return;
                            }
                            List<Double> sorted = days.stream().sorted().toList();
                            List<Double> lost = durations.lost().getOrDefault(code, List.of());
                            stages.put(
                                    code,
                                    new StageEvidence(
                                            referentials.label("CASE_STATUS", code),
                                            days.size(),
                                            round1(PriceReferenceService.quantile(sorted, 0.75)),
                                            lost.size() >= WinLossService.MIN_SAMPLE
                                                    ? WinLossService.median(lost)
                                                    : null));
                        });
        return new Evidence(
                wl.winRate(),
                fast == null ? null : fast.winRate(),
                fast == null ? 0 : fast.closed(),
                WinLossService.rate(laterClosed, laterWon),
                laterClosed,
                wellAbove == null ? null : wellAbove.winRate(),
                wellAbove == null ? 0 : wellAbove.closed(),
                stages);
    }

    // ------------------------------------------------------------------ détection

    private record Candidate(String rule, String stageCode, Map<String, Object> evidence) {}

    public record DetectionResult(int raised, int cleared, int closed) {}

    /**
     * Évalue les règles sur les dossiers ouverts d'une agence (à appeler dans son organisation).
     */
    @Transactional
    public DetectionResult detect(String orgId, LocalDateTime now) {
        if (mode(orgId) == Mode.OFF) {
            return new DetectionResult(0, 0, 0);
        }
        Evidence ev = evidence(orgId);
        List<Dossier> open =
                signals.findOpenDossiers(orgId, CLOSED, now.minusDays(OPEN_WINDOW_DAYS));
        Map<Long, Dossier> byId = new HashMap<>();
        open.forEach(d -> byId.put(d.getId(), d));

        Map<Long, LocalDateTime> contact = firstContacts(byId.keySet());
        Map<Long, LocalDateTime> entered = new HashMap<>();
        for (List<Long> chunk : chunks(byId.keySet())) {
            for (Object[] row : signals.findLastTransitions(chunk)) {
                entered.put((Long) row[0], (LocalDateTime) row[1]);
            }
        }
        Map<Long, Annonce> listings = new HashMap<>();
        List<Long> annonceIds =
                open.stream().map(Dossier::getAnnonceId).filter(id -> id != null).toList();
        for (List<Long> chunk : chunks(annonceIds)) {
            annonces.findAllById(chunk).forEach(a -> listings.put(a.getId(), a));
        }
        PriceGapCalculator.Session gaps = priceGaps.session();

        Map<String, Candidate> wanted = new LinkedHashMap<>();
        for (Dossier d : open) {
            for (Candidate c : candidates(d, ev, contact, entered, listings, gaps, now)) {
                wanted.put(key(d.getId(), c.rule()), c);
            }
        }

        int cleared = 0;
        int closedCount = 0;
        List<NextActionSignalEntity> current = signals.findByOrgIdAndResolvedAtIsNull(orgId);
        Map<Long, DossierStatus> statuses = new HashMap<>();
        List<Long> gone =
                current.stream()
                        .map(NextActionSignalEntity::getDossierId)
                        .filter(id -> !byId.containsKey(id))
                        .distinct()
                        .toList();
        for (List<Long> chunk : chunks(gone)) {
            for (Object[] row : signals.findStatuses(chunk)) {
                statuses.put((Long) row[0], (DossierStatus) row[1]);
            }
        }
        for (NextActionSignalEntity s : current) {
            String k = key(s.getDossierId(), s.getRuleCode());
            Candidate c = wanted.get(k);
            if (c != null && same(c.stageCode(), s.getStageCode())) {
                s.setEvidence(c.evidence());
                wanted.remove(k);
                continue;
            }
            s.setResolvedAt(now);
            if (!byId.containsKey(s.getDossierId())
                    && CLOSED.contains(statuses.get(s.getDossierId()))) {
                s.setResolution(NextActionSignalEntity.CLOSED);
                closedCount++;
            } else {
                s.setResolution(NextActionSignalEntity.CLEARED);
                cleared++;
            }
        }
        signals.saveAll(current);

        List<NextActionSignalEntity> created = new ArrayList<>();
        wanted.forEach(
                (k, c) -> {
                    Dossier d = byId.get(Long.valueOf(k.substring(0, k.indexOf('|'))));
                    NextActionSignalEntity s = new NextActionSignalEntity();
                    s.setOrgId(orgId);
                    s.setDossierId(d.getId());
                    s.setRuleCode(c.rule());
                    s.setStageCode(c.stageCode());
                    s.setEvidence(c.evidence());
                    s.setDetectedAt(now);
                    created.add(s);
                });
        signals.saveAll(created);
        return new DetectionResult(created.size(), cleared, closedCount);
    }

    private List<Candidate> candidates(
            Dossier d,
            Evidence ev,
            Map<Long, LocalDateTime> contact,
            Map<Long, LocalDateTime> entered,
            Map<Long, Annonce> listings,
            PriceGapCalculator.Session gaps,
            LocalDateTime now) {
        List<Candidate> out = new ArrayList<>();
        LocalDateTime created = d.getCreatedAt();
        if (created == null) {
            return out;
        }

        // 1. Nouveau dossier sans contact noté.
        long ageMinutes = Duration.between(created, now).toMinutes();
        LocalDateTime firstContact = contact.get(d.getId());
        boolean contacted = firstContact != null && !firstContact.isBefore(created);
        if (d.getStatus() == DossierStatus.NEW
                && !contacted
                && ageMinutes >= UNANSWERED_AFTER_MINUTES
                && ageMinutes <= UNANSWERED_UNTIL_DAYS * 1440) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("arrivedAt", created.toString());
            putRate(e, "fastRate", ev.fastContactRate());
            e.put("fastClosed", ev.fastContactClosed());
            putRate(e, "laterRate", ev.laterContactRate());
            e.put("laterClosed", ev.laterContactClosed());
            out.add(new Candidate(LEAD_UNANSWERED, null, e));
        }

        // 2. Dossier immobile plus longtemps que 3 gagnés sur 4 à cette étape.
        String stage = d.getStatusCode();
        StageEvidence se = stage == null ? null : ev.stages().get(stage);
        if (se != null) {
            LocalDateTime since = entered.getOrDefault(d.getId(), created);
            double days = Duration.between(since, now).toMinutes() / 1440.0;
            if (days > Math.max(MIN_STALL_DAYS, se.wonP75Days())) {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("since", since.toString());
                e.put("stageLabel", se.label());
                e.put("wonP75Days", se.wonP75Days());
                e.put("wonCount", se.wonCount());
                if (se.lostMedianDays() != null) {
                    e.put("lostMedianDays", se.lostMedianDays());
                }
                out.add(new Candidate(STAGE_STALLED, stage, e));
            }
        }

        // 3. Bien nettement au-dessus du repère, quand l'agence y gagne moins souvent.
        Annonce a = d.getAnnonceId() == null ? null : listings.get(d.getAnnonceId());
        if (a != null
                && ev.wellAboveRate() != null
                && ev.winRate() != null
                && ev.wellAboveRate() < ev.winRate()) {
            Double gap = gaps.gap(a);
            if (gap != null && gap > PriceGapCalculator.WELL_ABOVE) {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("gap", Math.round(gap * 1000) / 1000.0);
                e.put("wellAboveRate", ev.wellAboveRate());
                e.put("wellAboveClosed", ev.wellAboveClosed());
                e.put("winRate", ev.winRate());
                out.add(new Candidate(PRICE_ABOVE_REFERENCE, null, e));
            }
        }
        return out;
    }

    private Map<Long, LocalDateTime> firstContacts(Collection<Long> ids) {
        Map<Long, LocalDateTime> first = new HashMap<>();
        for (List<Long> chunk : chunks(ids)) {
            List<Object[]> rows = new ArrayList<>();
            rows.addAll(activities.findFirstHumanActivity(chunk, ConversionFeatures.CONTACT_TYPES));
            rows.addAll(messages.findFirstOutbound(chunk));
            for (Object[] row : rows) {
                first.merge((Long) row[0], (LocalDateTime) row[1], (x, y) -> x.isBefore(y) ? x : y);
            }
        }
        return first;
    }

    // ------------------------------------------------------------------ affichage et retour

    public record NextAction(
            Long id,
            String rule,
            String title,
            String message,
            LocalDateTime detectedAt,
            Map<String, Object> evidence) {}

    /** Suggestions ouvertes d'un dossier, seulement si l'agence les affiche. */
    @Transactional
    public List<NextAction> forDossier(Long dossierId, LocalDateTime now) {
        String orgId = requireOrg();
        if (mode(orgId) != Mode.ON) {
            return List.of();
        }
        List<NextAction> out = new ArrayList<>();
        for (NextActionSignalEntity s :
                signals.findByDossierIdAndResolvedAtIsNullOrderByDetectedAtAsc(dossierId)) {
            if (s.getFeedback() != null) {
                continue;
            }
            if (s.getShownAt() == null) {
                s.setShownAt(now);
            }
            out.add(view(s, now));
        }
        return out;
    }

    /** « C'est fait » ou « Pas pertinent » : la suggestion disparaît pour l'agence. */
    @Transactional
    public void feedback(Long signalId, String value) {
        if (!NextActionSignalEntity.DONE.equals(value)
                && !NextActionSignalEntity.NOT_RELEVANT.equals(value)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "INVALID_FEEDBACK: DONE ou NOT_RELEVANT");
        }
        NextActionSignalEntity s =
                signals.findById(signalId)
                        .filter(x -> requireOrg().equals(x.getOrgId()))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        s.setFeedback(value);
        s.setFeedbackBy(DossierScope.userId());
        s.setFeedbackAt(LocalDateTime.now());
    }

    NextAction view(NextActionSignalEntity s, LocalDateTime now) {
        Map<String, Object> e = s.getEvidence() == null ? Map.of() : s.getEvidence();
        return switch (s.getRuleCode()) {
            case LEAD_UNANSWERED -> {
                String age = age(parse(e.get("arrivedAt")), now);
                String text = "Arrivé il y a " + age + ", sans appel ni message noté.";
                if (e.get("fastRate") != null && e.get("laterRate") != null) {
                    text +=
                            " Chez vous, les contacts rappelés en moins de 15"
                                    + NBSP
                                    + "min sont gagnés à "
                                    + pct(e.get("fastRate"))
                                    + ", les autres à "
                                    + pct(e.get("laterRate"))
                                    + ".";
                }
                yield new NextAction(
                        s.getId(),
                        s.getRuleCode(),
                        "Rappeler ce contact",
                        text,
                        s.getDetectedAt(),
                        e);
            }
            case STAGE_STALLED -> {
                String since = age(parse(e.get("since")), now);
                String text =
                        "À cette étape depuis "
                                + since
                                + ". Chez vous, 3 dossiers gagnés sur 4 la quittent en moins de "
                                + days(e.get("wonP75Days"))
                                + ".";
                if (e.get("lostMedianDays") != null) {
                    text +=
                            " Les dossiers perdus y restent "
                                    + days(e.get("lostMedianDays"))
                                    + " en médiane.";
                }
                yield new NextAction(
                        s.getId(),
                        s.getRuleCode(),
                        "Faire avancer le dossier («\u00a0" + e.get("stageLabel") + "\u00a0»)",
                        text,
                        s.getDetectedAt(),
                        e);
            }
            case PRICE_ABOVE_REFERENCE -> {
                String text =
                        "Le bien est "
                                + pct(e.get("gap"))
                                + " au-dessus du prix au m² des annonces comparables. Chez vous,"
                                + " les dossiers dans ce cas sont gagnés à "
                                + pct(e.get("wellAboveRate"))
                                + " ("
                                + e.get("wellAboveClosed")
                                + " dossiers clos), contre "
                                + pct(e.get("winRate"))
                                + " en moyenne.";
                yield new NextAction(
                        s.getId(),
                        s.getRuleCode(),
                        "Revoir le prix avec le vendeur",
                        text,
                        s.getDetectedAt(),
                        e);
            }
            default ->
                    new NextAction(
                            s.getId(), s.getRuleCode(), s.getRuleCode(), "", s.getDetectedAt(), e);
        };
    }

    // ------------------------------------------------------------------ mesure

    /**
     * @param raised suggestions déclenchées sur la période
     * @param open encore en cours
     * @param cleared situation corrigée avant la clôture
     * @param closedWhileOpen dossier clos alors que la situation durait
     * @param shown suggestions vues par l'agence (mode affiché)
     * @param done marquées « C'est fait »
     * @param notRelevant marquées « Pas pertinent »
     * @param wonAfterClearedRate taux de gain des dossiers clos dont la situation a été corrigée
     * @param clearedClosed effectif de ce taux
     * @param wonWhileOpenRate taux de gain des dossiers clos sans correction
     * @param openClosed effectif de ce taux
     */
    public record RuleReport(
            String rule,
            String label,
            int raised,
            int open,
            int cleared,
            int closedWhileOpen,
            int shown,
            int done,
            int notRelevant,
            Double wonAfterClearedRate,
            int clearedClosed,
            Double wonWhileOpenRate,
            int openClosed) {}

    public record Report(Mode mode, int months, int minSample, List<RuleReport> rules) {}

    static final Map<String, String> RULE_LABELS =
            Map.of(
                    LEAD_UNANSWERED, "Contact sans réponse après 15\u00a0min",
                    STAGE_STALLED, "Dossier immobile plus longtemps que les gagnés",
                    PRICE_ABOVE_REFERENCE, "Bien à plus de 15\u00a0% au-dessus du repère");

    @Transactional(readOnly = true)
    public Report report(int months) {
        String orgId = requireOrg();
        int period = Math.max(1, Math.min(24, months));
        List<NextActionSignalEntity> all =
                signals.findByOrgIdAndDetectedAtGreaterThanEqual(
                        orgId, LocalDateTime.now().minusMonths(period));
        Map<Long, String> outcomeByDossier = new HashMap<>();
        List<Long> ids = all.stream().map(NextActionSignalEntity::getDossierId).distinct().toList();
        for (List<Long> chunk : chunks(ids)) {
            outcomes.findByDossierIdIn(chunk)
                    .forEach(o -> outcomeByDossier.put(o.getDossierId(), o.getOutcome()));
        }
        List<RuleReport> out = new ArrayList<>();
        for (String rule : RULES) {
            List<NextActionSignalEntity> group =
                    all.stream().filter(s -> rule.equals(s.getRuleCode())).toList();
            int open = 0;
            int cleared = 0;
            int closedOpen = 0;
            int shown = 0;
            int done = 0;
            int notRelevant = 0;
            int clearedClosed = 0;
            int clearedWon = 0;
            int openClosed = 0;
            int openWon = 0;
            for (NextActionSignalEntity s : group) {
                if (s.getShownAt() != null) {
                    shown++;
                }
                if (NextActionSignalEntity.DONE.equals(s.getFeedback())) {
                    done++;
                } else if (NextActionSignalEntity.NOT_RELEVANT.equals(s.getFeedback())) {
                    notRelevant++;
                }
                String outcome = outcomeByDossier.get(s.getDossierId());
                if (s.getResolvedAt() == null) {
                    open++;
                } else if (NextActionSignalEntity.CLEARED.equals(s.getResolution())) {
                    cleared++;
                    if (outcome != null) {
                        clearedClosed++;
                        clearedWon += DossierOutcomeEntity.WON.equals(outcome) ? 1 : 0;
                    }
                } else {
                    closedOpen++;
                    if (outcome != null) {
                        openClosed++;
                        openWon += DossierOutcomeEntity.WON.equals(outcome) ? 1 : 0;
                    }
                }
            }
            out.add(
                    new RuleReport(
                            rule,
                            RULE_LABELS.get(rule),
                            group.size(),
                            open,
                            cleared,
                            closedOpen,
                            shown,
                            done,
                            notRelevant,
                            WinLossService.rate(clearedClosed, clearedWon),
                            clearedClosed,
                            WinLossService.rate(openClosed, openWon),
                            openClosed));
        }
        return new Report(mode(orgId), period, WinLossService.MIN_SAMPLE, out);
    }

    // ------------------------------------------------------------------ mode

    public Mode mode(String orgId) {
        return settings.findByOrgId(orgId)
                .map(OrganizationSettings::getSettings)
                .map(all -> all.get(SECTION))
                .filter(Map.class::isInstance)
                .map(section -> ((Map<?, ?>) section).get(MODE_KEY))
                .map(String::valueOf)
                .map(
                        v -> {
                            try {
                                return Mode.valueOf(v);
                            } catch (IllegalArgumentException e) {
                                return Mode.SHADOW;
                            }
                        })
                .orElse(Mode.SHADOW);
    }

    /** Observation, affichage ou arrêt ; réservé à l'administrateur et aux managers. */
    @Transactional
    public Report setMode(Mode mode) {
        if (!AccessPolicy.isManagerOrAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN: seuls l'administrateur et les managers règlent les suggestions.");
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
        section.put(MODE_KEY, mode.name());
        all.put(SECTION, section);
        entity.setSettings(all);
        settings.save(entity);
        return report(12);
    }

    // ------------------------------------------------------------------ outils

    private static String requireOrg() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-Org-Id manquant");
        }
        return orgId;
    }

    private static String key(Long dossierId, String rule) {
        return dossierId + "|" + rule;
    }

    private static boolean same(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static void putRate(Map<String, Object> e, String key, Double rate) {
        if (rate != null) {
            e.put(key, rate);
        }
    }

    private static LocalDateTime parse(Object value) {
        try {
            return value == null ? null : LocalDateTime.parse(String.valueOf(value));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** « 42 min », « 5 h », « 3 j ». */
    static String age(LocalDateTime since, LocalDateTime now) {
        if (since == null) {
            return "un moment";
        }
        long minutes = Math.max(0, Math.round(Duration.between(since, now).toSeconds() / 60.0));
        if (minutes < 60) {
            return minutes + NBSP + "min";
        }
        if (minutes < 48 * 60) {
            return Math.round(minutes / 60.0) + NBSP + "h";
        }
        return Math.round(minutes / 1440.0) + NBSP + "j";
    }

    private static String pct(Object rate) {
        return rate instanceof Number n ? Math.round(n.doubleValue() * 100) + NBSP + "%" : "—";
    }

    private static String days(Object value) {
        if (!(value instanceof Number n)) {
            return "—";
        }
        double d = n.doubleValue();
        String s =
                d < 10
                        ? String.valueOf(Math.round(d * 10) / 10.0).replace('.', ',')
                        : String.valueOf(Math.round(d));
        return s.replace(",0", "") + NBSP + "j";
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static List<List<Long>> chunks(Collection<Long> ids) {
        List<Long> all = new ArrayList<>(ids);
        List<List<Long>> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i += WinLossService.BATCH) {
            out.add(all.subList(i, Math.min(all.size(), i + WinLossService.BATCH)));
        }
        return out;
    }
}
