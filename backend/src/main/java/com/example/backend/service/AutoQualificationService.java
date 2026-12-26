package com.example.backend.service;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.LeadScore;
import com.example.backend.entity.LeadScoringConfig;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.exception.WorkflowValidationException;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.LeadScoreRepository;
import com.example.backend.repository.LeadScoringConfigRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AutoQualificationService {

    private static final Logger log = LoggerFactory.getLogger(AutoQualificationService.class);
    private static final Pageable SLICE = PageRequest.of(0, 100);

    private final DossierRepository dossierRepository;
    private final LeadScoringEngine scoringEngine;
    private final LeadScoringConfigRepository configRepository;
    private final LeadScoreRepository leadScoreRepository;
    private final DossierStatusTransitionService transitionService;
    private final WorkflowValidationService validation;
    private final TransactionTemplate tx;

    public AutoQualificationService(
            DossierRepository dossierRepository,
            LeadScoringEngine scoringEngine,
            LeadScoringConfigRepository configRepository,
            LeadScoreRepository leadScoreRepository,
            DossierStatusTransitionService transitionService,
            WorkflowValidationService validation,
            PlatformTransactionManager transactions) {
        this.dossierRepository = dossierRepository;
        this.scoringEngine = scoringEngine;
        this.configRepository = configRepository;
        this.leadScoreRepository = leadScoreRepository;
        this.transitionService = transitionService;
        this.validation = validation;
        this.tx = new TransactionTemplate(transactions);
    }

    /**
     * Note tous les dossiers nouveaux. Le statut ne change que si l'administrateur l'a demandé
     * ({@code autoQualificationEnabled}). Une transaction par dossier : un échec n'arrête pas les
     * autres.
     */
    @Scheduled(
            fixedDelayString = "${lead.qualification.check.interval:300000}",
            initialDelayString = "${lead.qualification.check.initial.delay:60000}")
    public void autoQualifyLeads() {
        int scored = 0;
        int qualified = 0;
        long last = 0;
        List<Long> ids;
        do {
            ids = dossierRepository.findIdsByStatusAfter(DossierStatus.NEW, last, SLICE);
            for (Long id : ids) {
                last = id;
                try {
                    if (Boolean.TRUE.equals(tx.execute(s -> scoreAndQualify(id)))) {
                        qualified++;
                    }
                    scored++;
                } catch (RuntimeException e) {
                    log.error("Error auto-qualifying dossier {}: {}", id, e.getMessage(), e);
                }
            }
        } while (!ids.isEmpty());
        log.info("Lead scoring job completed. Scored: {}, Qualified: {}", scored, qualified);
    }

    private boolean scoreAndQualify(Long dossierId) {
        Dossier dossier = dossierRepository.findById(dossierId).orElse(null);
        if (dossier == null || dossier.getStatus() != DossierStatus.NEW) {
            return false;
        }
        String originalOrgId = TenantContext.getOrgId();
        TenantContext.setOrgId(dossier.getOrgId());
        try {
            LeadScore score = scoringEngine.calculateScore(dossier);
            LeadScoringConfig config =
                    configRepository.findActiveConfig(dossier.getOrgId()).orElse(null);
            if (config == null
                    || !Boolean.TRUE.equals(config.getAutoQualificationEnabled())
                    || config.getAutoQualificationThreshold() == null
                    || score.getTotalScore() < config.getAutoQualificationThreshold()
                    || !systemMayQualify(dossier)) {
                return false;
            }
            String fromCode = dossier.getStatusCode();
            dossier.setStatus(DossierStatus.QUALIFYING);
            dossier.setUpdatedAt(LocalDateTime.now());
            dossierRepository.save(dossier);
            transitionService.recordTransition(
                    dossier,
                    DossierStatus.NEW,
                    DossierStatus.QUALIFYING,
                    fromCode,
                    DossierStatusCodes.CRM_QUALIFYING,
                    "system",
                    "Qualification automatique : " + score.getTotalScore() + " points");
            return true;
        } finally {
            TenantContext.setOrgId(originalOrgId);
        }
    }

    /** Passage ouvert à tous, sans validation d'un manager ni condition non remplie. */
    private boolean systemMayQualify(Dossier dossier) {
        String to = DossierStatusCodes.CRM_QUALIFYING;
        if (!transitionService.workflowAllows(dossier, to)) {
            return false;
        }
        try {
            DossierWorkflow workflow =
                    validation.checkTransition(dossier, dossier.getStatusCode(), to);
            return !WorkflowValidationService.requiresApproval(
                    workflow, DossierStatusCodes.normalize(dossier.getStatusCode()), to);
        } catch (WorkflowValidationException e) {
            return false;
        }
    }

    @Transactional
    public void recalculateAllScores(String orgId) {
        log.info("Recalculating all lead scores for org: {}", orgId);

        String originalOrgId = TenantContext.getOrgId();
        TenantContext.setOrgId(orgId);

        try {
            Specification<Dossier> spec =
                    (root, query, criteriaBuilder) ->
                            criteriaBuilder.and(
                                    criteriaBuilder.equal(root.get("orgId"), orgId),
                                    criteriaBuilder
                                            .in(root.get("status"))
                                            .value(
                                                    List.of(
                                                            DossierStatus.NEW,
                                                            DossierStatus.QUALIFYING,
                                                            DossierStatus.QUALIFIED)));

            List<Dossier> dossiers = dossierRepository.findAll(spec);

            int count = 0;
            for (Dossier dossier : dossiers) {
                try {
                    scoringEngine.calculateScore(dossier);
                    count++;
                } catch (Exception e) {
                    log.error(
                            "Error recalculating score for dossier {}: {}",
                            dossier.getId(),
                            e.getMessage());
                }
            }

            log.info("Recalculated {} lead scores for org: {}", count, orgId);
        } finally {
            TenantContext.setOrgId(originalOrgId);
        }
    }

    @Transactional(readOnly = true)
    public List<Dossier> getHighPriorityLeads(String orgId, int limit) {
        String originalOrgId = TenantContext.getOrgId();
        TenantContext.setOrgId(orgId);

        try {
            List<LeadScore> topScores =
                    leadScoreRepository.findTopScoresByOrgId(orgId, PageRequest.of(0, limit));

            List<Long> dossierIds = topScores.stream().map(LeadScore::getDossierId).toList();

            return dossierRepository.findAllById(dossierIds);
        } finally {
            TenantContext.setOrgId(originalOrgId);
        }
    }
}
