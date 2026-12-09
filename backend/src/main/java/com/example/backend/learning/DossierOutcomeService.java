package com.example.backend.learning;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.event.DossierStatusChangedEvent;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.MLPredictionRepository;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Enregistre l'issue des dossiers clos : à chaque clôture (après validation de la transaction, pour
 * ne jamais bloquer un changement de statut) et chaque nuit en rattrapage, ce qui couvre aussi les
 * dossiers clos avant la mise en service et les écritures manquées.
 */
@Service
public class DossierOutcomeService {

    private static final Logger log = LoggerFactory.getLogger(DossierOutcomeService.class);

    static final Set<DossierStatus> CLOSED = Set.of(DossierStatus.WON, DossierStatus.LOST);

    /** Statut de clôture ; faux sans statut (création d'un dossier : pas de statut de départ). */
    static boolean closed(DossierStatus status) {
        return status != null && CLOSED.contains(status);
    }

    static final int BATCH = 500;

    private final DossierOutcomeRepository outcomes;
    private final MLPredictionRepository predictions;
    private final ConversionFeatures features;
    private final OrgScope orgScope;
    private final LearningDataService quality;
    private final TransactionTemplate newTransaction;

    public DossierOutcomeService(
            DossierOutcomeRepository outcomes,
            MLPredictionRepository predictions,
            ConversionFeatures features,
            OrgScope orgScope,
            LearningDataService quality,
            PlatformTransactionManager transactionManager) {
        this.outcomes = outcomes;
        this.predictions = predictions;
        this.features = features;
        this.orgScope = orgScope;
        this.quality = quality;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public record ReconcileResult(int recorded, int removed) {}

    /** Clôture ou réouverture d'un dossier. Une erreur ici est rattrapée la nuit suivante. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onStatusChanged(DossierStatusChangedEvent event) {
        Dossier dossier = event.getDossier();
        if (dossier == null || dossier.getId() == null || dossier.getOrgId() == null) {
            return;
        }
        // Transaction à part, erreur interceptée à l'extérieur : le changement de statut, déjà
        // validé, n'est jamais remis en cause.
        try {
            newTransaction.executeWithoutResult(
                    status ->
                            orgScope.run(
                                    dossier.getOrgId(),
                                    () -> {
                                        if (closed(event.getToStatus())) {
                                            record(dossier, LocalDateTime.now());
                                        } else if (closed(event.getFromStatus())) {
                                            outcomes.findByDossierId(dossier.getId())
                                                    .ifPresent(outcomes::delete);
                                        }
                                    }));
        } catch (RuntimeException e) {
            log.warn(
                    "Issue du dossier {} non enregistrée, rattrapage cette nuit : {}",
                    dossier.getId(),
                    e.getMessage());
        }
    }

    /**
     * Écrit (ou réécrit) l'issue d'un dossier clos. À appeler dans l'organisation du dossier, dans
     * une transaction.
     */
    @Transactional
    public DossierOutcomeEntity record(Dossier dossier, LocalDateTime closedAt) {
        String outcome =
                dossier.getStatus() == DossierStatus.WON
                        ? DossierOutcomeEntity.WON
                        : dossier.getStatus() == DossierStatus.LOST
                                ? DossierOutcomeEntity.LOST
                                : null;
        if (outcome == null || dossier.getCreatedAt() == null) {
            return null;
        }
        LocalDateTime closed =
                closedAt.isBefore(dossier.getCreatedAt()) ? dossier.getCreatedAt() : closedAt;
        DossierOutcomeEntity o =
                outcomes.findByDossierId(dossier.getId()).orElseGet(DossierOutcomeEntity::new);
        o.setOrgId(dossier.getOrgId());
        o.setDossierId(dossier.getId());
        o.setOutcome(outcome);
        o.setReasonCode(
                blankToNull(
                        DossierOutcomeEntity.WON.equals(outcome)
                                ? dossier.getWonReason()
                                : dossier.getLossReason()));
        o.setCaseType(dossier.getCaseType());
        o.setDossierCreatedAt(dossier.getCreatedAt());
        o.setClosedAt(closed);
        o.setDaysToClose((int) Duration.between(dossier.getCreatedAt(), closed).toDays());
        // Clos avant l'horizon : l'issue était acquise avant la fin de l'observation.
        boolean learnable = !closed.isBefore(features.horizon(dossier));
        o.setLearnable(learnable);
        o.setFeatureVersion(features.version());
        o.setFeatures(learnable ? features.extract(dossier) : new java.util.HashMap<>());
        DossierOutcomeEntity saved = outcomes.save(o);

        int actual = DossierOutcomeEntity.WON.equals(outcome) ? 1 : 0;
        predictions
                .findTopByDossierIdOrderByPredictedAtDesc(dossier.getId())
                .filter(p -> p.getActualOutcome() == null || p.getActualOutcome() != actual)
                .ifPresent(
                        p -> {
                            p.setActualOutcome(actual);
                            p.setOutcomeRecordedAt(LocalDateTime.now());
                            predictions.save(p);
                        });
        return saved;
    }

    /**
     * Rattrapage nocturne : dossiers clos sans issue, issues devenues fausses, puis indicateurs.
     */
    @Scheduled(cron = "${atlas.learning.reconcile-cron:0 40 3 * * *}")
    public void scheduledReconcile() {
        try {
            ReconcileResult r = reconcile(20);
            log.info(
                    "Données d'apprentissage : {} issues écrites, {} retirées",
                    r.recorded(),
                    r.removed());
        } catch (RuntimeException e) {
            log.warn("Rattrapage des issues de dossiers en échec : {}", e.getMessage(), e);
        }
        quality.refreshGauges();
    }

    /** Rattrape au plus {@code maxBatches} lots de dossiers (toutes organisations). */
    @Transactional
    public ReconcileResult reconcile(int maxBatches) {
        return orgScope.unfiltered(
                () -> {
                    int removed = 0;
                    for (DossierOutcomeEntity stale :
                            outcomes.findStale(DossierOutcomeEntity.WON, DossierStatus.WON)) {
                        outcomes.delete(stale);
                        removed++;
                    }
                    for (DossierOutcomeEntity stale :
                            outcomes.findStale(DossierOutcomeEntity.LOST, DossierStatus.LOST)) {
                        outcomes.delete(stale);
                        removed++;
                    }
                    outcomes.flush();
                    int recorded = 0;
                    for (int batch = 0; batch < maxBatches; batch++) {
                        List<Dossier> missing =
                                outcomes.findClosedWithoutOutcome(CLOSED, PageRequest.of(0, BATCH));
                        if (missing.isEmpty()) {
                            break;
                        }
                        for (Dossier d : missing) {
                            LocalDateTime closedAt = closedAt(d);
                            if (orgScope.as(d.getOrgId(), () -> record(d, closedAt)) != null) {
                                recorded++;
                            }
                        }
                        outcomes.flush();
                        if (missing.size() < BATCH) {
                            break;
                        }
                    }
                    return new ReconcileResult(recorded, removed);
                });
    }

    /** Dernière transition vers le statut de clôture ; à défaut, la dernière mise à jour. */
    private LocalDateTime closedAt(Dossier d) {
        LocalDateTime at = outcomes.findLastTransitionTo(d.getId(), d.getStatus());
        if (at != null) {
            return at;
        }
        return d.getUpdatedAt() != null ? d.getUpdatedAt() : d.getCreatedAt();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
