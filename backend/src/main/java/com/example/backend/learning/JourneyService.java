package com.example.backend.learning;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.MessageRepository;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflow.FunnelStep;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.example.backend.workflow.DossierWorkflowResolver;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Parcours des dossiers (phase 6) : les dossiers arrivés sur la période (cohorte d'arrivée) suivis
 * étape par étape dans l'historique de leurs statuts, avec les délais, l'endroit où ils s'arrêtent
 * et la comparaison avec la période précédente de même durée.
 *
 * <p>Étapes : arrivés, contactés (premier message envoyé ou première action notée), qualifiés,
 * visite (statut de visite ou rendez-vous créé), puis les étapes propres au parcours du dossier,
 * gagnés. Une étape atteinte compte aussi les précédentes du même parcours.
 *
 * <p>Étapes propres à un parcours (SF-03 EX-CRM-090) : offre et compromis pour un mandat de vente,
 * candidature et accord du bailleur pour un mandat de location. Chacune est calculée sur les seuls
 * dossiers dont le parcours la suit, et masquée sous 5. Aucun taux sous 5 dossiers, comme dans
 * *Gagnés / perdus*.
 */
@Service
public class JourneyService {

    static final int MIN_SAMPLE = 5;
    static final List<Integer> PERIODS = List.of(1, 3, 6, 12);

    public enum Step {
        ARRIVED("Arrivés"),
        CONTACTED("Contactés"),
        QUALIFIED("Qualifiés"),
        VISIT("Visite"),
        OFFER("Offre"),
        COMPROMISE("Compromis"),
        APPLICATION("Candidature"),
        LANDLORD_APPROVAL("Accord du bailleur"),
        WON("Gagnés");

        final String label;

        Step(String label) {
            this.label = label;
        }

        /** Étape propre à un parcours : absente des autres, et masquée sous 5 dossiers. */
        boolean branch() {
            return this == OFFER
                    || this == COMPROMISE
                    || this == APPLICATION
                    || this == LANDLORD_APPROVAL;
        }
    }

    /**
     * @param base dossiers de la cohorte dont le parcours suit cette étape
     * @param shareOfBase part de ces dossiers qui l'ont atteinte
     * @param fromPrevious part des dossiers de l'étape précédente de leur parcours qui l'ont
     *     atteinte
     * @param medianDays délai médian depuis l'arrivée, pour ceux qui l'ont atteinte
     * @param lostHere dossiers perdus sans aller plus loin
     * @param openHere dossiers en cours arrêtés à cette étape
     * @param previousShare même part sur la période précédente
     */
    public record StepView(
            String key,
            String label,
            int base,
            int reached,
            Double shareOfBase,
            Double fromPrevious,
            Double medianDays,
            int lostHere,
            int openHere,
            Double previousShare) {}

    public record Breakdown(
            String key,
            String label,
            int arrived,
            Double contactedRate,
            Double visitRate,
            Double wonRate,
            Double medianFirstContactMinutes,
            int open) {}

    public record Journey(
            int months,
            LocalDate since,
            int minSample,
            int arrived,
            int previousArrived,
            int open,
            int recent,
            Double medianFirstContactMinutes,
            Double previousMedianFirstContactMinutes,
            int bookedOnline,
            List<StepView> steps,
            String biggestDrop,
            List<Breakdown> bySource,
            List<Breakdown> byAgent) {}

    /** Ce qu'on sait d'un dossier : quand il a atteint chaque étape, et où il en est. */
    record Path(
            Dossier dossier,
            EnumMap<Step, LocalDateTime> reached,
            Set<Step> tracked,
            String outcome,
            LocalDateTime firstContact) {

        boolean has(Step s) {
            return reached.containsKey(s);
        }

        Step last() {
            Step last = Step.ARRIVED;
            for (Step s : Step.values()) {
                if (has(s) && tracked.contains(s)) {
                    last = s;
                }
            }
            return last;
        }

        /** L'étape qui précède {@code s} dans le parcours de ce dossier. */
        Step before(Step s) {
            Step before = null;
            for (Step candidate : Step.values()) {
                if (candidate == s) {
                    break;
                }
                if (tracked.contains(candidate)) {
                    before = candidate;
                }
            }
            return before;
        }
    }

    private final JourneyQueries queries;
    private final DossierOutcomeRepository history;
    private final ActivityRepository activities;
    private final MessageRepository messages;
    private final DossierWorkflowResolver workflows;

    public JourneyService(
            JourneyQueries queries,
            DossierOutcomeRepository history,
            ActivityRepository activities,
            MessageRepository messages,
            DossierWorkflowResolver workflows) {
        this.queries = queries;
        this.history = history;
        this.activities = activities;
        this.messages = messages;
        this.workflows = workflows;
    }

    @Transactional(readOnly = true)
    public Journey forOrg(String orgId, int months, String source) {
        return forOrg(orgId, months, source, LocalDateTime.now());
    }

    Journey forOrg(String orgId, int months, String source, LocalDateTime now) {
        int period = PERIODS.contains(months) ? months : 3;
        LocalDateTime since = now.minusMonths(period);
        LocalDateTime previousSince = since.minusMonths(period);

        List<Dossier> all =
                queries.findArrived(
                        orgId, previousSince, now, DossierWorkflowCatalog.B2B_CASE_TYPE);
        if (source != null && !source.isBlank()) {
            all = all.stream().filter(d -> source.equals(WinLossService.sourceKey(d))).toList();
        }
        List<Path> paths = paths(orgId, all);
        List<Path> current =
                paths.stream().filter(p -> !p.dossier().getCreatedAt().isBefore(since)).toList();
        List<Path> previous =
                paths.stream().filter(p -> p.dossier().getCreatedAt().isBefore(since)).toList();

        List<StepView> steps = steps(current, previous);
        Set<Long> ids = new HashSet<>(current.stream().map(p -> p.dossier().getId()).toList());
        int booked = 0;
        for (List<Long> chunk : chunks(ids)) {
            booked += queries.findBookedOnline(chunk).size();
        }
        return new Journey(
                period,
                since.toLocalDate(),
                MIN_SAMPLE,
                current.size(),
                previous.size(),
                (int) current.stream().filter(p -> "OPEN".equals(p.outcome())).count(),
                (int)
                        current.stream()
                                .filter(p -> p.dossier().getCreatedAt().isAfter(now.minusDays(30)))
                                .count(),
                medianContactMinutes(current),
                medianContactMinutes(previous),
                booked,
                steps,
                biggestDrop(steps),
                breakdown(
                        current,
                        WinLossService::sourceKey,
                        k -> WinLossService.SOURCE_LABELS.getOrDefault(k, k)),
                agents(current));
    }

    // ------------------------------------------------------------------ chemins

    List<Path> paths(String orgId, List<Dossier> dossiers) {
        Map<Long, Dossier> byId = new LinkedHashMap<>();
        dossiers.forEach(d -> byId.put(d.getId(), d));
        Map<Long, LocalDateTime> contact = new HashMap<>();
        Map<Long, LocalDateTime> appointment = new HashMap<>();
        Map<Long, List<Object[]>> transitions = new HashMap<>();
        for (List<Long> chunk : chunks(byId.keySet())) {
            List<Object[]> rows = new ArrayList<>();
            rows.addAll(activities.findFirstHumanActivity(chunk, ConversionFeatures.CONTACT_TYPES));
            rows.addAll(messages.findFirstOutbound(chunk));
            for (Object[] r : rows) {
                contact.merge((Long) r[0], (LocalDateTime) r[1], (a, b) -> a.isBefore(b) ? a : b);
            }
            for (Object[] r : queries.findFirstAppointment(chunk)) {
                appointment.put((Long) r[0], (LocalDateTime) r[1]);
            }
            for (Object[] r : history.findHistory(chunk)) {
                transitions.computeIfAbsent((Long) r[0], k -> new ArrayList<>()).add(r);
            }
        }
        Map<String, Optional<DossierWorkflow>> resolved = new HashMap<>();
        List<Path> out = new ArrayList<>();
        for (Dossier d : byId.values()) {
            Optional<DossierWorkflow> wf =
                    resolved.computeIfAbsent(
                            String.valueOf(d.getCaseType()),
                            ct -> workflows.resolve(orgId, d.getCaseType()));
            EnumMap<Step, LocalDateTime> reached = new EnumMap<>(Step.class);
            reached.put(Step.ARRIVED, d.getCreatedAt());
            for (Object[] t : transitions.getOrDefault(d.getId(), List.of())) {
                step(wf, (String) t[2], (DossierStatus) t[5])
                        .ifPresent(s -> reached.putIfAbsent(s, (LocalDateTime) t[4]));
            }
            // Statut actuel sans trace dans l'historique (données importées) : daté de la
            // dernière mise à jour.
            LocalDateTime touched = d.getUpdatedAt() != null ? d.getUpdatedAt() : d.getCreatedAt();
            step(wf, d.getStatusCode(), d.getStatus())
                    .ifPresent(s -> reached.putIfAbsent(s, touched));
            LocalDateTime firstContact = contact.get(d.getId());
            if (firstContact != null && !firstContact.isBefore(d.getCreatedAt())) {
                reached.putIfAbsent(Step.CONTACTED, firstContact);
            }
            LocalDateTime rdv = appointment.get(d.getId());
            if (rdv != null) {
                reached.merge(Step.VISIT, rdv, (a, b) -> a.isBefore(b) ? a : b);
            }
            // Une étape atteinte vaut pour les précédentes du même parcours (au plus tôt des
            // suivantes) : un bail signé ne fait pas passer le dossier par « Compromis ».
            Set<Step> tracked = tracked(wf);
            LocalDateTime earliestLater = null;
            Step[] all = Step.values();
            for (int i = all.length - 1; i >= 0; i--) {
                LocalDateTime at = reached.get(all[i]);
                if (at != null) {
                    earliestLater =
                            earliestLater == null || at.isBefore(earliestLater)
                                    ? at
                                    : earliestLater;
                } else if (earliestLater != null && tracked.contains(all[i])) {
                    reached.put(all[i], earliestLater);
                }
            }
            String outcome =
                    d.getStatus() == DossierStatus.WON
                            ? "WON"
                            : d.getStatus() == DossierStatus.LOST ? "LOST" : "OPEN";
            out.add(new Path(d, reached, tracked, outcome, firstContact));
        }
        return out;
    }

    /** Étape du parcours où mène un statut (aucune pour « nouveau » ou « perdu »). */
    static Optional<Step> step(Optional<DossierWorkflow> wf, String code, DossierStatus status) {
        // Une étape retirée du parcours (mandat de location) compte là où elle se trouvait.
        Optional<DossierWorkflow.State> state =
                code == null
                        ? Optional.empty()
                        : wf.flatMap(
                                w ->
                                        w.state(code)
                                                .or(
                                                        () ->
                                                                DossierWorkflowCatalog.retiredState(
                                                                        w.caseType(), code)));
        if (state.isPresent()) {
            DossierWorkflow.State s = state.get();
            if (s.stage() == DossierWorkflow.Stage.WON) {
                return Optional.of(Step.WON);
            }
            if (s.stage() == DossierWorkflow.Stage.LOST) {
                return Optional.empty();
            }
            boolean rent = rent(wf);
            return switch (s.funnelStep()) {
                case NEW -> Optional.empty();
                case QUALIFICATION -> Optional.of(Step.QUALIFIED);
                case VISIT -> Optional.of(Step.VISIT);
                case OFFER -> Optional.of(rent ? Step.APPLICATION : Step.OFFER);
                case CLOSING -> Optional.of(rent ? Step.LANDLORD_APPROVAL : Step.COMPROMISE);
            };
        }
        if (status == null) {
            return Optional.empty();
        }
        return switch (status) {
            case QUALIFYING, QUALIFIED -> Optional.of(Step.QUALIFIED);
            case APPOINTMENT -> Optional.of(Step.VISIT);
            case WON -> Optional.of(Step.WON);
            default -> Optional.empty();
        };
    }

    /** Le parcours est celui d'un mandat de location : candidature et accord du bailleur. */
    private static boolean rent(Optional<DossierWorkflow> wf) {
        return wf.map(w -> DossierWorkflowCatalog.RENT_MANDATE.equals(w.caseType())).orElse(false);
    }

    /**
     * Étapes que suit le parcours du dossier : les étapes communes, et celles qui lui sont propres
     * s'il les a (offre et compromis pour une vente, candidature et accord du bailleur pour une
     * location).
     */
    static Set<Step> tracked(Optional<DossierWorkflow> wf) {
        Set<Step> out = new HashSet<>();
        for (Step s : Step.values()) {
            if (!s.branch()) {
                out.add(s);
            }
        }
        boolean rent = rent(wf);
        boolean offer = false;
        boolean compromise = false;
        if (wf.isPresent()) {
            for (String code : wf.get().stateCodes()) {
                DossierWorkflow.State s = wf.get().state(code).orElse(null);
                if (s == null || s.stage() != DossierWorkflow.Stage.OPEN) {
                    continue;
                }
                offer |= s.funnelStep() == FunnelStep.OFFER;
                compromise |= s.funnelStep() == FunnelStep.CLOSING;
            }
        }
        if (offer) {
            out.add(rent ? Step.APPLICATION : Step.OFFER);
        }
        if (compromise) {
            out.add(rent ? Step.LANDLORD_APPROVAL : Step.COMPROMISE);
        }
        return out;
    }

    // ------------------------------------------------------------------ étapes

    List<StepView> steps(List<Path> current, List<Path> previous) {
        List<StepView> out = new ArrayList<>();
        for (Step s : Step.values()) {
            List<Path> base = current.stream().filter(p -> p.tracked().contains(s)).toList();
            if (s.branch() && base.size() < MIN_SAMPLE) {
                continue;
            }
            int reached = (int) base.stream().filter(p -> p.has(s)).count();
            Double fromPrevious = null;
            if (s != Step.ARRIVED) {
                // Chaque dossier est comparé à l'étape qui précède dans son propre parcours : la
                // candidature suit la visite, et « Gagnés » suit le compromis d'une vente, l'accord
                // du bailleur d'une location, la visite d'un dossier sans étape propre.
                List<Path> both = base.stream().filter(p -> p.has(p.before(s))).toList();
                if (both.size() >= MIN_SAMPLE) {
                    fromPrevious = rate(both.stream().filter(p -> p.has(s)).count(), both.size());
                }
            }
            List<Double> days =
                    base.stream()
                            .filter(p -> p.has(s))
                            .map(
                                    p ->
                                            Duration.between(
                                                                    p.dossier().getCreatedAt(),
                                                                    p.reached().get(s))
                                                            .toMinutes()
                                                    / 1440.0)
                            .toList();
            List<Path> prevBase = previous.stream().filter(p -> p.tracked().contains(s)).toList();
            out.add(
                    new StepView(
                            s.name(),
                            s.label,
                            base.size(),
                            reached,
                            base.size() >= MIN_SAMPLE ? rate(reached, base.size()) : null,
                            fromPrevious,
                            s == Step.ARRIVED || days.size() < MIN_SAMPLE
                                    ? null
                                    : round(median(days)),
                            (int)
                                    base.stream()
                                            .filter(
                                                    p ->
                                                            "LOST".equals(p.outcome())
                                                                    && p.last() == s)
                                            .count(),
                            (int)
                                    base.stream()
                                            .filter(
                                                    p ->
                                                            "OPEN".equals(p.outcome())
                                                                    && p.last() == s)
                                            .count(),
                            prevBase.size() >= MIN_SAMPLE
                                    ? rate(
                                            prevBase.stream().filter(p -> p.has(s)).count(),
                                            prevBase.size())
                                    : null));
        }
        return out;
    }

    /**
     * L'étape où l'on perd la plus grande part des dossiers de l'étape précédente. La signature
     * n'entre pas en compte : les dossiers encore en cours la font baisser d'eux-mêmes.
     */
    static String biggestDrop(List<StepView> steps) {
        return steps.stream()
                .filter(s -> s.fromPrevious() != null)
                .filter(s -> !Step.WON.name().equals(s.key()))
                .min(Comparator.comparingDouble(StepView::fromPrevious))
                .filter(s -> s.fromPrevious() < 1.0)
                .map(StepView::key)
                .orElse(null);
    }

    // ------------------------------------------------------------------ découpages

    private List<Breakdown> breakdown(
            List<Path> paths, Function<Dossier, String> key, Function<String, String> label) {
        Map<String, List<Path>> groups = new LinkedHashMap<>();
        for (Path p : paths) {
            groups.computeIfAbsent(key.apply(p.dossier()), k -> new ArrayList<>()).add(p);
        }
        return groups.entrySet().stream()
                .map(e -> breakdown(e.getKey(), label.apply(e.getKey()), e.getValue()))
                .sorted(Comparator.comparingInt(Breakdown::arrived).reversed())
                .toList();
    }

    private List<Breakdown> agents(List<Path> paths) {
        Map<String, String> names = new HashMap<>();
        for (Path p : paths) {
            String id = p.dossier().getAssignedTo();
            if (id != null) {
                names.putIfAbsent(
                        id,
                        p.dossier().getAssignedToName() != null
                                ? p.dossier().getAssignedToName()
                                : id);
            }
        }
        return breakdown(
                paths,
                d -> d.getAssignedTo() == null ? "" : d.getAssignedTo(),
                k -> k.isEmpty() ? "Non attribués" : names.getOrDefault(k, k));
    }

    private static Breakdown breakdown(String key, String label, List<Path> group) {
        int n = group.size();
        boolean enough = n >= MIN_SAMPLE;
        return new Breakdown(
                key,
                label,
                n,
                enough ? rate(group.stream().filter(p -> p.has(Step.CONTACTED)).count(), n) : null,
                enough ? rate(group.stream().filter(p -> p.has(Step.VISIT)).count(), n) : null,
                enough ? rate(group.stream().filter(p -> p.has(Step.WON)).count(), n) : null,
                medianContactMinutes(group),
                (int) group.stream().filter(p -> "OPEN".equals(p.outcome())).count());
    }

    /** Délai médian du premier contact, en minutes (5 dossiers contactés au moins). */
    static Double medianContactMinutes(List<Path> paths) {
        List<Double> minutes =
                paths.stream()
                        .filter(p -> p.firstContact() != null)
                        .filter(p -> !p.firstContact().isBefore(p.dossier().getCreatedAt()))
                        .map(
                                p ->
                                        (double)
                                                        Duration.between(
                                                                        p.dossier().getCreatedAt(),
                                                                        p.firstContact())
                                                                .toSeconds()
                                                / 60.0)
                        .toList();
        return minutes.size() < MIN_SAMPLE ? null : (double) Math.round(median(minutes));
    }

    // ------------------------------------------------------------------ outils

    static double median(List<Double> values) {
        List<Double> sorted = values.stream().sorted().toList();
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }

    private static double rate(long part, long total) {
        return round((double) part / total);
    }

    private static double round(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    private static List<List<Long>> chunks(Collection<Long> ids) {
        List<Long> list = new ArrayList<>(ids);
        List<List<Long>> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i += 500) {
            out.add(list.subList(i, Math.min(list.size(), i + 500)));
        }
        return out;
    }
}
