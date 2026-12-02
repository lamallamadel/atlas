package com.example.backend.learning;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.owner.PriceReferenceService;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MessageRepository;
import com.example.backend.service.DossierStatusCodeValidationService;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflowCatalog;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * « Pourquoi on gagne » (phase 1, lecture seule) : taux de gain des dossiers clos d'une agence
 * selon la source, le délai du premier contact et l'écart du prix au repère ; temps passé à chaque
 * étape par les dossiers gagnés et perdus ; raisons de gain et de perte.
 *
 * <p>Tout part des issues enregistrées ({@code dossier_outcome}, ADR 0006). Un taux n'est donné
 * qu'à partir de {@value #MIN_SAMPLE} dossiers clos : en dessous, l'écran montre les effectifs, pas
 * un pourcentage trompeur.
 */
@Service
public class WinLossService {

    static final int MIN_SAMPLE = 5;
    static final int BATCH = 500;
    static final Set<Integer> PERIODS = Set.of(3, 6, 12, 24);
    static final String MARKETPLACE_SOURCE = "BOURSE_MANDATS";

    private final DossierOutcomeRepository outcomes;
    private final DossierRepository dossiers;
    private final AnnonceRepository annonces;
    private final ActivityRepository activities;
    private final MessageRepository messages;
    private final PriceReferenceService priceReference;
    private final DossierStatusCodeValidationService referentials;

    public WinLossService(
            DossierOutcomeRepository outcomes,
            DossierRepository dossiers,
            AnnonceRepository annonces,
            ActivityRepository activities,
            MessageRepository messages,
            PriceReferenceService priceReference,
            DossierStatusCodeValidationService referentials) {
        this.outcomes = outcomes;
        this.dossiers = dossiers;
        this.annonces = annonces;
        this.activities = activities;
        this.messages = messages;
        this.priceReference = priceReference;
        this.referentials = referentials;
    }

    /** Un groupe de dossiers clos et son taux de gain ({@code null} sous le seuil). */
    public record Segment(String key, String label, int closed, int won, Double winRate) {}

    /** Durée médiane (jours) passée à une étape par les dossiers gagnés et perdus. */
    public record Stage(
            String code,
            String label,
            int wonCount,
            Double wonMedianDays,
            int lostCount,
            Double lostMedianDays) {}

    public record Reason(String code, String label, int count, double share) {}

    public record WinLoss(
            int months,
            LocalDate since,
            int closed,
            int won,
            int lost,
            Double winRate,
            Double medianDaysToWin,
            Double medianDaysToLoss,
            double reasonCoverage,
            int minSample,
            List<Segment> bySource,
            List<Segment> byFirstContact,
            List<Segment> byPriceGap,
            int withoutPriceReference,
            List<Stage> stages,
            List<Reason> wonReasons,
            List<Reason> lostReasons) {}

    /** Analyse de l'agence courante sur les {@code months} derniers mois (date de clôture). */
    @Transactional(readOnly = true)
    public WinLoss forOrg(String orgId, int months) {
        int period = PERIODS.contains(months) ? months : 12;
        LocalDateTime since = LocalDate.now().minusMonths(period).atStartOfDay();
        List<DossierOutcomeEntity> rows =
                outcomes.findByOrgIdAndClosedAtGreaterThanEqual(orgId, since);

        Map<Long, DossierOutcomeEntity> byId = new LinkedHashMap<>();
        rows.forEach(o -> byId.put(o.getDossierId(), o));
        Map<Long, Dossier> ds = new HashMap<>();
        for (List<Long> chunk : chunks(byId.keySet())) {
            dossiers.findAllById(chunk).forEach(d -> ds.put(d.getId(), d));
        }

        int won = (int) rows.stream().filter(WinLossService::isWon).count();
        int lost = rows.size() - won;
        long withReason =
                rows.stream()
                        .filter(o -> o.getReasonCode() != null && !o.getReasonCode().isBlank())
                        .count();

        PriceGaps priceGaps = byPriceGap(rows, ds);
        return new WinLoss(
                period,
                since.toLocalDate(),
                rows.size(),
                won,
                lost,
                rate(rows.size(), won),
                median(
                        rows.stream()
                                .filter(WinLossService::isWon)
                                .map(o -> (double) o.getDaysToClose())
                                .toList()),
                median(
                        rows.stream()
                                .filter(o -> !isWon(o))
                                .map(o -> (double) o.getDaysToClose())
                                .toList()),
                rows.isEmpty() ? 0.0 : round(withReason / (double) rows.size(), 3),
                MIN_SAMPLE,
                bySource(rows, ds),
                byFirstContact(rows, ds),
                priceGaps.segments(),
                priceGaps.unknown(),
                stages(rows, ds),
                reasons(rows, true),
                reasons(rows, false));
    }

    // --- Source -------------------------------------------------------------------------------

    static final Map<String, String> SOURCE_LABELS =
            Map.ofEntries(
                    Map.entry("MARKETPLACE", "Bourse aux mandats"),
                    Map.entry(DossierSource.WEB.name(), "Site et portail"),
                    Map.entry(DossierSource.MOBILE.name(), "Application"),
                    Map.entry(DossierSource.PHONE.name(), "Téléphone"),
                    Map.entry(DossierSource.EMAIL.name(), "E-mail"),
                    Map.entry(DossierSource.REFERRAL.name(), "Recommandation"),
                    Map.entry(DossierSource.WALK_IN.name(), "Passage en agence"),
                    Map.entry(DossierSource.SOCIAL_MEDIA.name(), "Réseaux sociaux"),
                    Map.entry(DossierSource.UNKNOWN.name(), "Source inconnue"));

    static String sourceKey(Dossier d) {
        if (d == null) {
            return DossierSource.UNKNOWN.name();
        }
        if (MARKETPLACE_SOURCE.equalsIgnoreCase(d.getLeadSource())) {
            return "MARKETPLACE";
        }
        return d.getSource() == null ? DossierSource.UNKNOWN.name() : d.getSource().name();
    }

    private List<Segment> bySource(List<DossierOutcomeEntity> rows, Map<Long, Dossier> ds) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        for (DossierOutcomeEntity o : rows) {
            int[] c = counts.computeIfAbsent(sourceKey(ds.get(o.getDossierId())), k -> new int[2]);
            c[0]++;
            c[1] += isWon(o) ? 1 : 0;
        }
        return counts.entrySet().stream()
                .map(
                        e ->
                                segment(
                                        e.getKey(),
                                        SOURCE_LABELS.getOrDefault(e.getKey(), e.getKey()),
                                        e.getValue()))
                .sorted(Comparator.comparingInt(Segment::closed).reversed())
                .toList();
    }

    // --- Premier contact ----------------------------------------------------------------------

    /** Tranches de délai jusqu'au premier contact humain (minutes, borne haute exclue). */
    enum ContactBucket {
        UNDER_15_MIN("Moins de 15 min", 15),
        UNDER_1_H("15 min à 1 h", 60),
        UNDER_24_H("1 h à 24 h", 24 * 60),
        OVER_24_H("Plus de 24 h", Long.MAX_VALUE),
        NONE("Aucun contact noté", -1);

        final String label;
        final long upperMinutes;

        ContactBucket(String label, long upperMinutes) {
            this.label = label;
            this.upperMinutes = upperMinutes;
        }

        static ContactBucket of(Long minutes) {
            if (minutes == null) {
                return NONE;
            }
            for (ContactBucket b : values()) {
                if (b.upperMinutes > 0 && minutes < b.upperMinutes) {
                    return b;
                }
            }
            return OVER_24_H;
        }
    }

    private List<Segment> byFirstContact(List<DossierOutcomeEntity> rows, Map<Long, Dossier> ds) {
        Map<Long, LocalDateTime> first = new HashMap<>();
        Function<Object[], Void> keep =
                row -> {
                    first.merge(
                            (Long) row[0], (LocalDateTime) row[1], (a, b) -> a.isBefore(b) ? a : b);
                    return null;
                };
        for (List<Long> chunk : chunks(ds.keySet())) {
            activities
                    .findFirstHumanActivity(chunk, ConversionFeatures.CONTACT_TYPES)
                    .forEach(keep::apply);
            messages.findFirstOutbound(chunk).forEach(keep::apply);
        }
        Map<ContactBucket, int[]> counts = new LinkedHashMap<>();
        for (ContactBucket b : ContactBucket.values()) {
            counts.put(b, new int[2]);
        }
        for (DossierOutcomeEntity o : rows) {
            Dossier d = ds.get(o.getDossierId());
            LocalDateTime at = first.get(o.getDossierId());
            Long minutes = null;
            // Un contact noté après la clôture ne compte pas comme premier contact.
            if (d != null
                    && at != null
                    && !at.isBefore(d.getCreatedAt())
                    && !at.isAfter(o.getClosedAt())) {
                minutes = Duration.between(d.getCreatedAt(), at).toMinutes();
            }
            int[] c = counts.get(ContactBucket.of(minutes));
            c[0]++;
            c[1] += isWon(o) ? 1 : 0;
        }
        return counts.entrySet().stream()
                .filter(e -> e.getValue()[0] > 0)
                .map(e -> segment(e.getKey().name(), e.getKey().label, e.getValue()))
                .toList();
    }

    // --- Écart au repère de prix --------------------------------------------------------------

    enum PriceGapBucket {
        BELOW("Plus de 5 % sous le repère"),
        ALIGNED("Dans le repère (± 5 %)"),
        ABOVE("5 à 15 % au-dessus"),
        WELL_ABOVE("Plus de 15 % au-dessus");

        final String label;

        PriceGapBucket(String label) {
            this.label = label;
        }

        static PriceGapBucket of(double gap) {
            if (gap < -0.05) {
                return BELOW;
            }
            if (gap <= 0.05) {
                return ALIGNED;
            }
            return gap <= 0.15 ? ABOVE : WELL_ABOVE;
        }
    }

    private record PriceGaps(List<Segment> segments, int unknown) {}

    private PriceGaps byPriceGap(List<DossierOutcomeEntity> rows, Map<Long, Dossier> ds) {
        List<Long> annonceIds =
                ds.values().stream().map(Dossier::getAnnonceId).filter(id -> id != null).toList();
        Map<Long, Annonce> byId = new HashMap<>();
        for (List<Long> chunk : chunks(annonceIds)) {
            annonces.findAllById(chunk).forEach(a -> byId.put(a.getId(), a));
        }
        Map<String, List<PriceReferenceService.PricePoint>> cache = new HashMap<>();
        Map<PriceGapBucket, int[]> counts = new LinkedHashMap<>();
        for (PriceGapBucket b : PriceGapBucket.values()) {
            counts.put(b, new int[2]);
        }
        int unknown = 0;
        for (DossierOutcomeEntity o : rows) {
            Dossier d = ds.get(o.getDossierId());
            Annonce a = d == null || d.getAnnonceId() == null ? null : byId.get(d.getAnnonceId());
            Double gap = gap(a, cache);
            if (gap == null) {
                unknown++;
                continue;
            }
            int[] c = counts.get(PriceGapBucket.of(gap));
            c[0]++;
            c[1] += isWon(o) ? 1 : 0;
        }
        return new PriceGaps(
                counts.entrySet().stream()
                        .filter(e -> e.getValue()[0] > 0)
                        .map(e -> segment(e.getKey().name(), e.getKey().label, e.getValue()))
                        .toList(),
                unknown);
    }

    /**
     * Écart du prix au m² de l'annonce à la médiane des annonces publiées comparables (même ville,
     * même transaction, même type de bien, l'annonce elle-même exclue), à partir de 3 références.
     */
    private Double gap(Annonce a, Map<String, List<PriceReferenceService.PricePoint>> cache) {
        if (a == null
                || a.getPrice() == null
                || a.getPrice().signum() <= 0
                || a.getSurface() == null
                || a.getSurface() <= 0
                || a.getCity() == null
                || a.getCity().isBlank()) {
            return null;
        }
        boolean rent = a.getType() != null && a.getType() != AnnonceType.SALE;
        String key = a.getCity().toLowerCase(Locale.ROOT) + "|" + rent;
        List<PriceReferenceService.PricePoint> points =
                cache.computeIfAbsent(key, k -> priceReference.pricePoints(a.getCity(), rent));
        List<Double> comparable =
                points.stream()
                        .filter(p -> !a.getId().equals(p.annonceId()))
                        .filter(
                                p ->
                                        a.getCategory() == null
                                                || p.category() == null
                                                || a.getCategory().equalsIgnoreCase(p.category()))
                        .map(PriceReferenceService.PricePoint::perM2)
                        .sorted()
                        .toList();
        if (comparable.size() < 3) {
            return null;
        }
        double ref = PriceReferenceService.quantile(comparable, 0.5);
        return ref <= 0 ? null : a.getPrice().doubleValue() / a.getSurface() / ref - 1;
    }

    // --- Étapes -------------------------------------------------------------------------------

    private List<Stage> stages(List<DossierOutcomeEntity> rows, Map<Long, Dossier> ds) {
        Map<Long, DossierOutcomeEntity> byId = new HashMap<>();
        rows.forEach(o -> byId.put(o.getDossierId(), o));
        Map<Long, List<Object[]>> history = new HashMap<>();
        for (List<Long> chunk : chunks(byId.keySet())) {
            for (Object[] row : outcomes.findHistory(chunk)) {
                history.computeIfAbsent((Long) row[0], k -> new ArrayList<>()).add(row);
            }
        }
        Map<String, List<Double>> wonDays = new HashMap<>();
        Map<String, List<Double>> lostDays = new HashMap<>();
        Map<String, double[]> order = new HashMap<>();
        history.forEach(
                (id, steps) -> {
                    DossierOutcomeEntity o = byId.get(id);
                    Dossier d = ds.get(id);
                    if (o == null || d == null) {
                        return;
                    }
                    String stage = code((String) steps.get(0)[1], steps.get(0)[3]);
                    LocalDateTime enteredAt = d.getCreatedAt();
                    int position = 0;
                    for (Object[] step : steps) {
                        LocalDateTime at = (LocalDateTime) step[4];
                        if (stage != null && enteredAt != null && !at.isBefore(enteredAt)) {
                            double days = Duration.between(enteredAt, at).toMinutes() / 1440.0;
                            (isWon(o) ? wonDays : lostDays)
                                    .computeIfAbsent(stage, k -> new ArrayList<>())
                                    .add(days);
                            double[] pos = order.computeIfAbsent(stage, k -> new double[2]);
                            pos[0] += position++;
                            pos[1]++;
                        }
                        stage = code((String) step[2], step[5]);
                        enteredAt = at;
                    }
                });
        List<Stage> out = new ArrayList<>();
        for (String code : order.keySet()) {
            List<Double> w = wonDays.getOrDefault(code, List.of());
            List<Double> l = lostDays.getOrDefault(code, List.of());
            if (w.size() + l.size() < MIN_SAMPLE) {
                continue;
            }
            out.add(
                    new Stage(
                            code,
                            referentials.label("CASE_STATUS", code),
                            w.size(),
                            w.size() >= MIN_SAMPLE ? median(w) : null,
                            l.size(),
                            l.size() >= MIN_SAMPLE ? median(l) : null));
        }
        out.sort(Comparator.comparingDouble(s -> order.get(s.code())[0] / order.get(s.code())[1]));
        return out;
    }

    /** Code d'étape ; à défaut (historique ancien), le code de la projection. */
    private static String code(String code, Object status) {
        if (code != null && !code.isBlank()) {
            return code;
        }
        return status instanceof com.example.backend.entity.enums.DossierStatus s
                ? DossierStatusCodes.toCode(s)
                : null;
    }

    // --- Raisons ------------------------------------------------------------------------------

    private List<Reason> reasons(List<DossierOutcomeEntity> rows, boolean won) {
        List<DossierOutcomeEntity> group = rows.stream().filter(o -> isWon(o) == won).toList();
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, String> categories = new HashMap<>();
        for (DossierOutcomeEntity o : group) {
            String code = o.getReasonCode() == null ? "" : o.getReasonCode();
            counts.merge(code, 1, Integer::sum);
            categories.putIfAbsent(
                    code,
                    won
                            ? "WON_REASON"
                            : DossierWorkflowCatalog.lossReasonCategory(
                                    DossierStatusCodes.effectiveCaseType(o.getCaseType())));
        }
        int total = group.size();
        return counts.entrySet().stream()
                .map(
                        e ->
                                new Reason(
                                        e.getKey().isEmpty() ? null : e.getKey(),
                                        e.getKey().isEmpty()
                                                ? "Sans raison indiquée"
                                                : referentials.label(
                                                        categories.get(e.getKey()), e.getKey()),
                                        e.getValue(),
                                        round(e.getValue() / (double) total, 3)))
                .sorted(
                        Comparator.comparing((Reason r) -> r.code() == null)
                                .thenComparing(Comparator.comparingInt(Reason::count).reversed()))
                .toList();
    }

    // --- Outils -------------------------------------------------------------------------------

    private static boolean isWon(DossierOutcomeEntity o) {
        return DossierOutcomeEntity.WON.equals(o.getOutcome());
    }

    private static Segment segment(String key, String label, int[] c) {
        return new Segment(key, label, c[0], c[1], rate(c[0], c[1]));
    }

    static Double rate(int closed, int won) {
        return closed < MIN_SAMPLE ? null : round(won / (double) closed, 3);
    }

    static Double median(List<Double> values) {
        if (values.isEmpty()) {
            return null;
        }
        return round(PriceReferenceService.quantile(values.stream().sorted().toList(), 0.5), 1);
    }

    private static double round(double v, int digits) {
        double f = Math.pow(10, digits);
        return Math.round(v * f) / f;
    }

    private static List<List<Long>> chunks(Collection<Long> ids) {
        List<Long> all = new ArrayList<>(ids);
        List<List<Long>> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i += BATCH) {
            out.add(all.subList(i, Math.min(all.size(), i + BATCH)));
        }
        return out;
    }
}
