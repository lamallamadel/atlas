package com.example.backend.learning;

import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MLModelVersion;
import com.example.backend.entity.MLPrediction;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.learning.NextActionService.Mode;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MLModelVersionRepository;
import com.example.backend.repository.MLPredictionRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.ModelTrainingService;
import com.example.backend.service.PredictiveLeadScoringService;
import com.example.backend.util.TenantContext;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Chances de conclure d'un dossier (phase 5, ADR 0006) : le modèle commun de la plateforme, activé
 * seulement s'il a passé la barrière de qualité du {@code ml-service}, note les dossiers ouverts
 * une fois passées les 72 h d'observation.
 *
 * <p>Par agence ({@code organization_settings.learning.conversionScore}) : <b>observation</b> par
 * défaut (les dossiers sont notés et la note est confrontée à leur issue, sans rien montrer),
 * <b>affiché</b> (carte « Chances de conclure » sur la fiche dossier) ou <b>arrêté</b>. La mesure
 * en production ne donne aucun taux sous 5 dossiers clos.
 */
@Service
public class ConversionScoreService {

    private static final Logger log = LoggerFactory.getLogger(ConversionScoreService.class);

    static final String SECTION = "learning";
    static final String MODE_KEY = "conversionScore";
    static final Set<DossierStatus> CLOSED = Set.of(DossierStatus.WON, DossierStatus.LOST);
    static final int MIN_SAMPLE = 5;
    static final int OPEN_WINDOW_DAYS = 180;
    static final int REFRESH_HOURS = 24;
    static final int BATCH = 300;
    static final int MAX_FAILURES = 3;
    static final String NBSP = " ";

    public enum Status {
        /** Aucun modèle en service sur la plateforme. */
        NO_MODEL,
        /** Dossier plus jeune que l'horizon d'observation. */
        TOO_EARLY,
        /** Score en observation ou arrêté pour l'agence : rien n'est montré. */
        HIDDEN,
        /** Dossier clos : son issue est connue. */
        CLOSED,
        /** Le service du modèle n'a pas répondu. */
        UNAVAILABLE,
        READY
    }

    /** Ce qui pèse pour ce dossier, en clair. {@code effect} : écart de probabilité. */
    public record Factor(String feature, String label, String direction, double effect) {}

    public record ScoreView(
            Status status,
            LocalDateTime availableAt,
            Double probability,
            Double baseRate,
            String level,
            List<Factor> factors,
            LocalDateTime predictedAt,
            String modelVersion,
            LocalDateTime modelTrainedAt) {

        static ScoreView of(Status status) {
            return new ScoreView(status, null, null, null, null, List.of(), null, null, null);
        }
    }

    public record Rejected(String version, LocalDateTime trainedAt, String reasons) {}

    /**
     * @param state NOT_ENOUGH_DATA, WAITING_TRAINING, REJECTED ou ACTIVE
     */
    public record ModelStatus(
            String state,
            long learnableWon,
            long learnableLost,
            int minSamples,
            int minPerClass,
            String version,
            LocalDateTime trainedAt,
            Integer trainingDataSize,
            Double auc,
            Double brierSkill,
            Double baseRate,
            List<Map<String, Object>> reliability,
            Rejected lastRejected) {}

    /** Issue réelle des dossiers notés, par niveau annoncé. */
    public record LevelOutcome(
            String level, int closed, int won, Double winRate, Double meanPredicted) {}

    public record Production(
            int closed, Double brier, Double brierBaseline, List<LevelOutcome> levels) {}

    public record Report(
            Mode mode, int minSample, int months, ModelStatus model, Production production) {}

    private final ConversionScoreQueries queries;
    private final MLPredictionRepository predictions;
    private final MLModelVersionRepository models;
    private final DossierRepository dossiers;
    private final OrganizationRepository organizations;
    private final OrganizationSettingsRepository settings;
    private final EntitlementService entitlements;
    private final PredictiveLeadScoringService scoring;
    private final ConversionFeatures features;
    private final LearningDataService learningData;
    private final OrgScope orgScope;
    private final TransactionTemplate transaction;

    public ConversionScoreService(
            ConversionScoreQueries queries,
            MLPredictionRepository predictions,
            MLModelVersionRepository models,
            DossierRepository dossiers,
            OrganizationRepository organizations,
            OrganizationSettingsRepository settings,
            EntitlementService entitlements,
            PredictiveLeadScoringService scoring,
            ConversionFeatures features,
            LearningDataService learningData,
            OrgScope orgScope,
            PlatformTransactionManager transactionManager) {
        this.queries = queries;
        this.predictions = predictions;
        this.models = models;
        this.dossiers = dossiers;
        this.organizations = organizations;
        this.settings = settings;
        this.entitlements = entitlements;
        this.scoring = scoring;
        this.features = features;
        this.learningData = learningData;
        this.orgScope = orgScope;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------------ notation des dossiers

    @Scheduled(cron = "${atlas.learning.score-cron:0 20 * * * *}")
    public void scheduled() {
        try {
            int scored = scoreDue(LocalDateTime.now());
            if (scored > 0) {
                log.info("Chances de conclure : {} dossier(s) noté(s)", scored);
            }
        } catch (RuntimeException e) {
            log.warn("Notation des dossiers en échec : {}", e.getMessage(), e);
        }
    }

    /**
     * Note les dossiers ouverts observables dont la note manque, date de plus de 24 h ou vient d'un
     * ancien modèle. Agences en observation ou en affichage seulement. Renvoie le nombre de
     * dossiers notés.
     */
    public int scoreDue(LocalDateTime now) {
        Optional<MLModelVersion> model = activeModel();
        if (model.isEmpty()) {
            return 0;
        }
        String version = model.get().getVersion();
        List<Object[]> open =
                transaction.execute(
                        status ->
                                orgScope.unfiltered(
                                        () ->
                                                queries.findOpenCreatedBetween(
                                                        CLOSED,
                                                        now.minusDays(OPEN_WINDOW_DAYS),
                                                        now.minusHours(features.horizonHours()),
                                                        PageRequest.of(0, 2000))));
        if (open == null || open.isEmpty()) {
            return 0;
        }
        Map<Long, LocalDateTime> fresh = freshPredictions(open, version, now);
        Map<String, Boolean> orgAllowed = new HashMap<>();
        int scored = 0;
        int failures = 0;
        for (Object[] row : open) {
            if (scored >= BATCH || failures >= MAX_FAILURES) {
                break;
            }
            Long dossierId = (Long) row[0];
            String orgId = (String) row[1];
            if (fresh.containsKey(dossierId)
                    || !orgAllowed.computeIfAbsent(orgId, this::scoresOrg)) {
                continue;
            }
            try {
                transaction.executeWithoutResult(
                        status ->
                                orgScope.run(
                                        orgId,
                                        () ->
                                                dossiers.findById(dossierId)
                                                        .ifPresent(
                                                                scoring::predictLeadConversion)));
                scored++;
                failures = 0;
            } catch (RuntimeException e) {
                failures++;
                log.warn("Dossier {} non noté : {}", dossierId, e.getMessage());
            }
        }
        return scored;
    }

    /** Dossiers dont la note par le modèle actif date de moins de 24 h. */
    private Map<Long, LocalDateTime> freshPredictions(
            List<Object[]> open, String version, LocalDateTime now) {
        Map<Long, LocalDateTime> out = new HashMap<>();
        List<Long> ids = open.stream().map(r -> (Long) r[0]).toList();
        for (int i = 0; i < ids.size(); i += 500) {
            List<Long> chunk = ids.subList(i, Math.min(ids.size(), i + 500));
            List<Object[]> rows =
                    transaction.execute(
                            status ->
                                    orgScope.unfiltered(() -> queries.findLastPredictions(chunk)));
            for (Object[] r : rows == null ? List.<Object[]>of() : rows) {
                LocalDateTime at = (LocalDateTime) r[2];
                if (version.equals(r[1]) && at.isAfter(now.minusHours(REFRESH_HOURS))) {
                    out.merge((Long) r[0], at, (a, b) -> a.isAfter(b) ? a : b);
                }
            }
        }
        return out;
    }

    /** Agence (pas un particulier), module actif et score non arrêté. */
    private boolean scoresOrg(String orgId) {
        OrganizationEntity org = organizations.findByOrgId(orgId).orElse(null);
        return org != null
                && !org.isOwner()
                && entitlements.isEnabled(orgId, Feature.MODULE_CONVERSION_SCORE)
                && mode(orgId) != Mode.OFF;
    }

    Optional<MLModelVersion> activeModel() {
        return Optional.ofNullable(
                transaction.execute(
                        status ->
                                orgScope.unfiltered(
                                        () ->
                                                models.findActiveModel(
                                                                ModelTrainingService.PLATFORM)
                                                        .orElse(null))));
    }

    // ------------------------------------------------------------------ fiche dossier

    /** Chances de conclure d'un dossier de l'agence courante (404 s'il n'est pas visible). */
    @Transactional
    public ScoreView forDossier(Long dossierId) {
        return forDossier(dossierId, LocalDateTime.now());
    }

    ScoreView forDossier(Long dossierId, LocalDateTime now) {
        String orgId = requireOrg();
        Dossier dossier =
                dossiers.findById(dossierId)
                        .filter(d -> orgId.equals(d.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Dossier introuvable"));
        if (mode(orgId) != Mode.ON) {
            return ScoreView.of(Status.HIDDEN);
        }
        if (dossier.getStatus() != null && CLOSED.contains(dossier.getStatus())) {
            return ScoreView.of(Status.CLOSED);
        }
        Optional<MLModelVersion> model = activeModel();
        if (model.isEmpty()) {
            return ScoreView.of(Status.NO_MODEL);
        }
        if (!features.observable(dossier, now)) {
            return new ScoreView(
                    Status.TOO_EARLY,
                    features.horizon(dossier),
                    null,
                    null,
                    null,
                    List.of(),
                    null,
                    null,
                    null);
        }
        MLPrediction p =
                predictions
                        .findTopByDossierIdOrderByPredictedAtDesc(dossierId)
                        .filter(x -> model.get().getVersion().equals(x.getModelVersion()))
                        .filter(x -> x.getPredictedAt().isAfter(now.minusHours(REFRESH_HOURS)))
                        .orElse(null);
        if (p == null) {
            try {
                p = scoring.predictLeadConversion(dossier);
            } catch (RuntimeException e) {
                log.warn("Dossier {} : note indisponible : {}", dossierId, e.getMessage());
                return ScoreView.of(Status.UNAVAILABLE);
            }
        }
        return view(p, model.get());
    }

    @SuppressWarnings("unchecked")
    private ScoreView view(MLPrediction p, MLModelVersion model) {
        Map<String, Object> details =
                p.getFeatureContributions() == null ? Map.of() : p.getFeatureContributions();
        Double base =
                details.get("base_rate") instanceof Number n
                        ? n.doubleValue()
                        : number(model.getMetrics(), "base_rate");
        List<Factor> factors = new ArrayList<>();
        if (details.get("top") instanceof List<?> top) {
            for (Object o : top) {
                if (o instanceof Map<?, ?> m && m.get("feature") != null) {
                    Map<String, Object> f = (Map<String, Object>) m;
                    double effect = number(f, "effect") != null ? number(f, "effect") : 0.0;
                    String feature = String.valueOf(f.get("feature"));
                    factors.add(
                            new Factor(
                                    feature,
                                    describe(
                                            feature,
                                            number(f, "value"),
                                            number(f, "reference"),
                                            features.horizonHours()),
                                    effect >= 0 ? "UP" : "DOWN",
                                    effect));
                }
            }
        }
        return new ScoreView(
                Status.READY,
                null,
                p.getConversionProbability(),
                base,
                details.get("level") != null ? String.valueOf(details.get("level")) : null,
                factors,
                p.getPredictedAt(),
                p.getModelVersion(),
                model.getTrainedAt());
    }

    // ------------------------------------------------------------------ pilotage

    @Transactional(readOnly = true)
    public Report report(int months) {
        String orgId = requireOrg();
        int period = Math.max(1, Math.min(24, months));
        return new Report(
                mode(orgId), MIN_SAMPLE, period, modelStatus(), production(orgId, period));
    }

    ModelStatus modelStatus() {
        LearningDataService.DataQuality q = learningData.forPlatform();
        List<MLModelVersion> versions =
                orgScope.unfiltered(
                        () ->
                                models.findByOrgIdOrderByTrainedAtDesc(
                                        ModelTrainingService.PLATFORM));
        MLModelVersion active =
                versions.stream()
                        .filter(v -> Boolean.TRUE.equals(v.getIsActive()))
                        .findFirst()
                        .orElse(null);
        MLModelVersion lastRejected =
                versions.stream()
                        .filter(v -> !Boolean.TRUE.equals(v.getIsActive()))
                        .filter(v -> v.getNotes() != null && v.getNotes().startsWith("Refusé"))
                        .findFirst()
                        .orElse(null);
        Rejected rejected =
                lastRejected == null
                        ? null
                        : new Rejected(
                                lastRejected.getVersion(),
                                lastRejected.getTrainedAt(),
                                lastRejected.getNotes());
        String state;
        if (active != null) {
            state = "ACTIVE";
        } else if (rejected != null) {
            state = "REJECTED";
        } else if (q.readyToTrain()) {
            state = "WAITING_TRAINING";
        } else {
            state = "NOT_ENOUGH_DATA";
        }
        Map<String, Object> m = active == null ? Map.of() : active.getMetrics();
        return new ModelStatus(
                state,
                q.learnableWon(),
                q.learnableLost(),
                q.minSamples(),
                q.minPerClass(),
                active == null ? null : active.getVersion(),
                active == null ? null : active.getTrainedAt(),
                active == null ? null : active.getTrainingDataSize(),
                number(m, "roc_auc"),
                number(m, "brier_skill"),
                number(m, "base_rate"),
                reliability(m),
                rejected);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> reliability(Map<String, Object> metrics) {
        if (metrics.get("reliability") instanceof List<?> list) {
            return list.stream()
                    .filter(Map.class::isInstance)
                    .map(o -> (Map<String, Object>) o)
                    .toList();
        }
        return List.of();
    }

    /** Notes confrontées à l'issue réelle des dossiers de l'agence. */
    Production production(String orgId, int months) {
        List<MLPrediction> closed =
                queries.findWithOutcome(orgId, LocalDateTime.now().minusMonths(months));
        int n = closed.size();
        if (n == 0) {
            return new Production(0, null, null, List.of());
        }
        double won = closed.stream().filter(p -> p.getActualOutcome() == 1).count();
        double rate = won / n;
        double brier = 0;
        double baseline = 0;
        for (MLPrediction p : closed) {
            double y = p.getActualOutcome() == 1 ? 1 : 0;
            double prob =
                    p.getConversionProbability() == null ? rate : p.getConversionProbability();
            brier += (prob - y) * (prob - y);
            baseline += (rate - y) * (rate - y);
        }
        List<LevelOutcome> levels = new ArrayList<>();
        for (String level : List.of("HIGH", "MEDIUM", "LOW")) {
            List<MLPrediction> group =
                    closed.stream().filter(p -> level.equals(levelOf(p))).toList();
            int c = group.size();
            int w = (int) group.stream().filter(p -> p.getActualOutcome() == 1).count();
            double mean =
                    group.stream()
                            .mapToDouble(
                                    p ->
                                            p.getConversionProbability() == null
                                                    ? 0
                                                    : p.getConversionProbability())
                            .average()
                            .orElse(0);
            levels.add(
                    new LevelOutcome(
                            level,
                            c,
                            c >= MIN_SAMPLE ? w : 0,
                            c >= MIN_SAMPLE ? round((double) w / c) : null,
                            c >= MIN_SAMPLE ? round(mean) : null));
        }
        boolean enough = n >= MIN_SAMPLE;
        return new Production(
                n, enough ? round(brier / n) : null, enough ? round(baseline / n) : null, levels);
    }

    private static String levelOf(MLPrediction p) {
        Object level =
                p.getFeatureContributions() == null
                        ? null
                        : p.getFeatureContributions().get("level");
        return level == null ? null : String.valueOf(level);
    }

    // ------------------------------------------------------------------ mode par agence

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
    public Report setMode(Mode mode, int months) {
        if (!AccessPolicy.isManagerOrAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN: seuls l'administrateur et les managers règlent les chances de"
                            + " conclure.");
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
        Map<String, Object> section =
                all.get(SECTION) instanceof Map<?, ?> existing
                        ? new HashMap<>(castMap(existing))
                        : new HashMap<>();
        section.put(MODE_KEY, mode.name());
        all.put(SECTION, section);
        entity.setSettings(all);
        settings.save(entity);
        return report(months);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    private static String requireOrg() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return orgId;
    }

    // ------------------------------------------------------------------ libellés

    /** Une variable du modèle en clair, avec la valeur de ce dossier et la valeur habituelle. */
    static String describe(String feature, Double value, Double reference, int horizonHours) {
        double v = value == null ? 0 : value;
        double ref = reference == null ? 0 : reference;
        String usual = " (habituel" + NBSP + ": ";
        switch (feature) {
            case "first_contact_minutes":
                if (v >= horizonHours * 60.0) {
                    return "Aucun contact noté dans les "
                            + horizonHours
                            + NBSP
                            + "premières heures";
                }
                return "Premier contact après " + duration(v) + usual + duration(ref) + ")";
            case "contacted_in_window":
                return v > 0
                        ? "Contacté dans les " + horizonHours + NBSP + "premières heures"
                        : "Pas de contact noté dans les "
                                + horizonHours
                                + NBSP
                                + "premières heures";
            case "appointments":
                return count(v, "rendez-vous pris", "rendez-vous pris")
                        + usual
                        + Math.round(ref)
                        + ")";
            case "inbound_messages":
                return count(v, "message du client", "messages du client")
                        + usual
                        + Math.round(ref)
                        + ")";
            case "outbound_messages":
                return count(v, "message envoyé", "messages envoyés")
                        + usual
                        + Math.round(ref)
                        + ")";
            case "arrived_off_hours":
                return v > 0
                        ? "Arrivé le soir, la nuit ou le dimanche"
                        : "Arrivé en heures ouvrées";
            case "marketplace":
                return v > 0 ? "Venu de la bourse aux mandats" : "Hors bourse aux mandats";
            case "has_property":
                return v > 0 ? "Bien identifié dans le dossier" : "Aucun bien rattaché au dossier";
            case "photo_count":
                return count(v, "photo sur l'annonce", "photos sur l'annonce")
                        + usual
                        + Math.round(ref)
                        + ")";
            case "log_price":
                return v <= 0
                        ? "Prix du bien inconnu"
                        : "Prix du bien"
                                + NBSP
                                + ": "
                                + money(Math.expm1(v))
                                + (ref > 0 ? usual + money(Math.expm1(ref)) + ")" : "");
            default:
                if (feature.startsWith("source:")) {
                    String s = feature.substring("source:".length());
                    return v > 0 ? "Source" + NBSP + ": " + s : "Source autre que " + s;
                }
                if (feature.startsWith("case_type:")) {
                    String s = feature.substring("case_type:".length());
                    return v > 0
                            ? "Type de dossier" + NBSP + ": " + s
                            : "Type de dossier autre que " + s;
                }
                return feature;
        }
    }

    static String duration(double minutes) {
        if (minutes < 60) {
            return Math.round(minutes) + NBSP + "min";
        }
        if (minutes < 48 * 60) {
            return Math.round(minutes / 60) + NBSP + "h";
        }
        return Math.round(minutes / 1440) + NBSP + "j";
    }

    private static String count(double v, String one, String many) {
        long n = Math.round(v);
        return n + NBSP + (n > 1 ? many : one);
    }

    private static String money(double amount) {
        NumberFormat f = NumberFormat.getIntegerInstance(Locale.FRANCE);
        double rounded =
                amount >= 1_000_000
                        ? Math.round(amount / 10_000) * 10_000.0
                        : Math.round(amount / 1_000) * 1_000.0;
        return f.format(rounded).replace(' ', ' ') + NBSP + "MAD";
    }

    private static Double number(Map<String, Object> m, String key) {
        return m != null && m.get(key) instanceof Number n ? n.doubleValue() : null;
    }

    private static double round(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
