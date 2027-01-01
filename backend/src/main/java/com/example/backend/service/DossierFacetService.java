package com.example.backend.service;

import com.example.backend.dto.DossierFacetsResponse;
import com.example.backend.dto.DossierFacetsResponse.StageCount;
import com.example.backend.dto.DossierFacetsResponse.StatusCount;
import com.example.backend.dto.DossierFacetsResponse.TypeCount;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.ReferentialEntity;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compteurs de la liste des dossiers par type et par étape (SF-03 EX-CRM-049 et 050).
 *
 * <p>Une seule requête groupée compte tout : elle passe par l'entité {@link Dossier}, donc par ses
 * filtres (agence, « mes dossiers », archives). L'écran ne compte plus type par type.
 */
@Service
public class DossierFacetService {

    private static final String CASE_STATUS = "CASE_STATUS";

    private final EntityManager entityManager;
    private final DossierService dossierService;
    private final WorkflowValidationService workflowValidationService;
    private final ReferentialService referentialService;
    private final ReferentialSeedingService referentialSeedingService;

    public DossierFacetService(
            EntityManager entityManager,
            DossierService dossierService,
            WorkflowValidationService workflowValidationService,
            ReferentialService referentialService,
            ReferentialSeedingService referentialSeedingService) {
        this.entityManager = entityManager;
        this.dossierService = dossierService;
        this.workflowValidationService = workflowValidationService;
        this.referentialService = referentialService;
        this.referentialSeedingService = referentialSeedingService;
    }

    /** Une ligne de la requête groupée. */
    private record Group(String caseType, String statusCode, DossierStatus status, long count) {}

    @Transactional(readOnly = true)
    public DossierFacetsResponse facets(
            String leadPhone,
            Long annonceId,
            String leadSource,
            String q,
            String assignee,
            String caseType) {
        // Refuse d'abord une demande de démo hors de l'équipe Atlas, comme la liste.
        dossierService.ofType(caseType);
        String chosen = caseType == null || caseType.isBlank() ? null : caseType.trim();

        List<Group> groups =
                count(dossierService.scope(leadPhone, annonceId, leadSource, q, assignee));

        Map<String, Long> byType = new TreeMap<>();
        Map<DossierStatus, Long> byStatus = new EnumMap<>(DossierStatus.class);
        Map<String, Long> byCode = new HashMap<>();
        long total = 0;
        for (Group g : groups) {
            total += g.count();
            byType.merge(g.caseType(), g.count(), Long::sum);
            if (chosen != null && !chosen.equals(g.caseType())) {
                continue;
            }
            if (g.status() != null) {
                byStatus.merge(g.status(), g.count(), Long::sum);
            }
            byCode.merge(g.statusCode(), g.count(), Long::sum);
        }

        List<TypeCount> types =
                byType.entrySet().stream()
                        .map(e -> new TypeCount(e.getKey(), e.getValue()))
                        .toList();
        List<StatusCount> statuses = new ArrayList<>();
        for (DossierStatus s : DossierStatus.values()) {
            statuses.add(
                    new StatusCount(
                            s.name(),
                            DossierStatusCodes.toCode(s),
                            DossierStatusCodes.commonLabel(s),
                            DossierStatusCodes.commonStage(s).name(),
                            byStatus.getOrDefault(s, 0L)));
        }
        return new DossierFacetsResponse(
                total, types, statuses, chosen == null ? List.of() : stages(chosen, byCode));
    }

    /** Type, étape et état de chaque groupe de dossiers du périmètre, avec leur nombre. */
    private List<Group> count(Specification<Dossier> scope) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> query = cb.createQuery(Object[].class);
        Root<Dossier> root = query.from(Dossier.class);
        Predicate where = scope.toPredicate(root, query, cb);
        if (where != null) {
            query.where(where);
        }
        query.multiselect(
                        root.get("caseType"),
                        root.get("statusCode"),
                        root.get("status"),
                        cb.count(root))
                .groupBy(root.get("caseType"), root.get("statusCode"), root.get("status"));
        List<Group> groups = new ArrayList<>();
        for (Object[] row : entityManager.createQuery(query).getResultList()) {
            DossierStatus status = (DossierStatus) row[2];
            String code = DossierStatusCodes.normalize((String) row[1]);
            groups.add(
                    new Group(
                            DossierStatusCodes.effectiveCaseType((String) row[0]),
                            code == null || code.isBlank()
                                    ? DossierStatusCodes.toCode(status)
                                    : code,
                            status,
                            (Long) row[3]));
        }
        return groups;
    }

    /**
     * Étapes du type dans l'ordre de son workflow, « perdu » compris. Une étape absente du workflow
     * mais encore portée par des dossiers (workflow republié depuis) suit les autres : aucun
     * dossier ne reste hors d'atteinte du filtre.
     */
    private List<StageCount> stages(String caseType, Map<String, Long> byCode) {
        // Libellés de l'agence ; une étape qu'elle n'a pas dans son référentiel garde le libellé
        // système (ADR 0004), jamais son code.
        Map<String, String> labels = new HashMap<>();
        List<ReferentialEntity> rows =
                new ArrayList<>(referentialSeedingService.systemDefaults(CASE_STATUS));
        rows.addAll(referentialService.getAllByCategory(CASE_STATUS));
        for (ReferentialEntity r : rows) {
            if (r.getLabel() != null && !r.getLabel().isBlank()) {
                labels.put(r.getCode(), r.getLabel());
            }
        }
        Map<String, StageCount> stages = new LinkedHashMap<>();
        workflowValidationService
                .workflowOf(caseType)
                .map(DossierWorkflow::states)
                .orElse(List.of())
                .forEach(
                        st ->
                                stages.put(
                                        st.code(),
                                        new StageCount(
                                                st.code(),
                                                labels.getOrDefault(st.code(), st.code()),
                                                st.stage().name(),
                                                byCode.getOrDefault(st.code(), 0L))));
        new TreeMap<>(byCode)
                .forEach(
                        (code, n) -> {
                            if (code != null && !stages.containsKey(code)) {
                                stages.put(
                                        code,
                                        new StageCount(
                                                code, labels.getOrDefault(code, code), null, n));
                            }
                        });
        return List.copyOf(stages.values());
    }
}
