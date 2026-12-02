package com.example.backend.learning;

import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.mandate.OrgScope;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Qualité de la donnée d'apprentissage : combien de dossiers sont clos, combien portent une raison
 * codée, combien d'exemples exploitables le modèle aurait, et si le seuil d'entraînement est
 * atteint. Sert aussi le jeu d'entraînement, commun à toute la plateforme.
 */
@Service
public class LearningDataService {

    static final List<DossierStatus> CLOSED = List.of(DossierStatus.WON, DossierStatus.LOST);

    private final DossierOutcomeRepository outcomes;
    private final ConversionFeatures features;
    private final OrgScope orgScope;
    private final int minSamples;
    private final int minPerClass;
    private final AtomicReference<DataQuality> platform = new AtomicReference<>();

    public LearningDataService(
            DossierOutcomeRepository outcomes,
            ConversionFeatures features,
            OrgScope orgScope,
            MeterRegistry registry,
            @Value("${atlas.learning.min-samples:300}") int minSamples,
            @Value("${atlas.learning.min-per-class:30}") int minPerClass) {
        this.outcomes = outcomes;
        this.features = features;
        this.orgScope = orgScope;
        this.minSamples = minSamples;
        this.minPerClass = minPerClass;
        Gauge.builder("atlas.learning.closed.dossiers", this, s -> s.lastLong(DataQuality::closed))
                .description("Dossiers clos (gagnés ou perdus), toute la plateforme")
                .register(registry);
        Gauge.builder(
                        "atlas.learning.reason.coverage",
                        this,
                        s -> s.lastDouble(DataQuality::reasonCoverage))
                .description("Part des dossiers clos qui portent une raison codée (0 à 1)")
                .register(registry);
        Gauge.builder("atlas.learning.samples", this, s -> s.lastLong(DataQuality::learnableWon))
                .tag("outcome", "won")
                .description("Exemples d'apprentissage exploitables")
                .register(registry);
        Gauge.builder("atlas.learning.samples", this, s -> s.lastLong(DataQuality::learnableLost))
                .tag("outcome", "lost")
                .description("Exemples d'apprentissage exploitables")
                .register(registry);
    }

    /**
     * @param closed dossiers clos
     * @param won dont gagnés
     * @param lost dont perdus
     * @param withReason dossiers clos avec une raison codée
     * @param reasonCoverage part avec raison (0 à 1)
     * @param recorded issues enregistrées
     * @param closedBeforeHorizon issues closes avant l'horizon (non exploitables)
     * @param learnableWon exemples gagnés exploitables (version courante)
     * @param learnableLost exemples perdus exploitables (version courante)
     * @param minSamples seuil d'entraînement
     * @param minPerClass minimum par issue
     * @param readyToTrain seuils atteints
     * @param featureVersion version des variables
     * @param horizonHours horizon d'observation
     */
    public record DataQuality(
            long closed,
            long won,
            long lost,
            long withReason,
            double reasonCoverage,
            long recorded,
            long closedBeforeHorizon,
            long learnableWon,
            long learnableLost,
            int minSamples,
            int minPerClass,
            boolean readyToTrain,
            String featureVersion,
            int horizonHours) {}

    /** Un exemple d'entraînement : variables à l'horizon et issue (1 gagné, 0 perdu). */
    public record Sample(Map<String, Double> features, int label) {}

    /** Qualité pour une agence. */
    @Transactional(readOnly = true)
    public DataQuality forOrg(String orgId) {
        return compute(orgId);
    }

    /** Qualité pour toute la plateforme (le modèle est commun). */
    @Transactional(readOnly = true)
    public DataQuality forPlatform() {
        DataQuality q = orgScope.unfiltered(() -> compute(null));
        platform.set(q);
        return q;
    }

    /** Recalcule les jauges Prometheus (rattrapage nocturne). */
    public void refreshGauges() {
        forPlatform();
    }

    /** Jeu d'entraînement de la version courante, toute la plateforme. */
    @Transactional(readOnly = true)
    public List<Sample> trainingSet() {
        return orgScope.unfiltered(
                () ->
                        outcomes.findByLearnableTrueAndFeatureVersion(features.version()).stream()
                                .map(
                                        o ->
                                                new Sample(
                                                        o.getFeatures(),
                                                        DossierOutcomeEntity.WON.equals(
                                                                        o.getOutcome())
                                                                ? 1
                                                                : 0))
                                .toList());
    }

    public int minSamples() {
        return minSamples;
    }

    public int minPerClass() {
        return minPerClass;
    }

    private DataQuality compute(String orgId) {
        long won = 0;
        long lost = 0;
        long withReason = 0;
        for (Object[] row : outcomes.closedStats(CLOSED, orgId)) {
            long count = ((Number) row[1]).longValue();
            if (row[0] == DossierStatus.WON) {
                won = count;
            } else if (row[0] == DossierStatus.LOST) {
                lost = count;
            }
            withReason += row[2] == null ? 0 : ((Number) row[2]).longValue();
        }
        long recorded = 0;
        long early = 0;
        long learnableWon = 0;
        long learnableLost = 0;
        String version = features.version();
        for (Object[] row : outcomes.outcomeStats(orgId)) {
            long count = ((Number) row[3]).longValue();
            recorded += count;
            boolean learnable = Boolean.TRUE.equals(row[1]);
            if (!learnable) {
                early += count;
            } else if (version.equals(row[2])) {
                if (DossierOutcomeEntity.WON.equals(row[0])) {
                    learnableWon += count;
                } else {
                    learnableLost += count;
                }
            }
        }
        long closed = won + lost;
        double coverage = closed == 0 ? 0.0 : Math.round(withReason * 1000.0 / closed) / 1000.0;
        boolean ready =
                learnableWon + learnableLost >= minSamples
                        && learnableWon >= minPerClass
                        && learnableLost >= minPerClass;
        return new DataQuality(
                closed,
                won,
                lost,
                withReason,
                coverage,
                recorded,
                early,
                learnableWon,
                learnableLost,
                minSamples,
                minPerClass,
                ready,
                version,
                features.horizonHours());
    }

    private double lastLong(java.util.function.ToLongFunction<DataQuality> f) {
        DataQuality q = platform.get();
        return q == null ? Double.NaN : f.applyAsLong(q);
    }

    private double lastDouble(java.util.function.ToDoubleFunction<DataQuality> f) {
        DataQuality q = platform.get();
        return q == null ? Double.NaN : f.applyAsDouble(q);
    }
}
