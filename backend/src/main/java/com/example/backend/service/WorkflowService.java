package com.example.backend.service;

import com.example.backend.dto.*;
import com.example.backend.dto.WorkflowDefinitionRequest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.WorkflowDefinition;
import com.example.backend.entity.WorkflowTransition;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.WorkflowDefinitionRepository;
import com.example.backend.repository.WorkflowTransitionRepository;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkflowService {

    private final WorkflowDefinitionRepository workflowDefinitionRepository;
    private final WorkflowTransitionRepository workflowTransitionRepository;
    private final WorkflowDefinitionMapper workflowDefinitionMapper;
    private final WorkflowTransitionMapper workflowTransitionMapper;
    private final WorkflowValidationService workflowValidationService;
    private final WorkflowVersioningService workflowVersioningService;
    private final DossierRepository dossierRepository;
    private final DossierStatusCodeValidationService statusLabels;
    private final RetiredStatusRepriseService retiredStatuses;

    public WorkflowService(
            WorkflowDefinitionRepository workflowDefinitionRepository,
            WorkflowTransitionRepository workflowTransitionRepository,
            WorkflowDefinitionMapper workflowDefinitionMapper,
            WorkflowTransitionMapper workflowTransitionMapper,
            WorkflowValidationService workflowValidationService,
            WorkflowVersioningService workflowVersioningService,
            DossierRepository dossierRepository,
            DossierStatusCodeValidationService statusLabels,
            RetiredStatusRepriseService retiredStatuses) {
        this.statusLabels = statusLabels;
        this.retiredStatuses = retiredStatuses;
        this.workflowDefinitionRepository = workflowDefinitionRepository;
        this.workflowTransitionRepository = workflowTransitionRepository;
        this.workflowDefinitionMapper = workflowDefinitionMapper;
        this.workflowTransitionMapper = workflowTransitionMapper;
        this.workflowValidationService = workflowValidationService;
        this.workflowVersioningService = workflowVersioningService;
        this.dossierRepository = dossierRepository;
    }

    @Transactional
    public WorkflowDefinitionResponse createDefinition(WorkflowDefinitionRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        WorkflowDefinition definition = workflowDefinitionMapper.toEntity(request);
        definition.setOrgId(orgId);
        // Toujours un brouillon : publier valide la structure, activer en garde un seul par type.
        definition.setIsPublished(false);
        definition.setIsActive(false);

        Integer maxVersion =
                workflowDefinitionRepository
                        .findMaxVersionByCaseType(orgId, request.getCaseType())
                        .orElse(0);
        definition.setVersion(maxVersion + 1);

        LocalDateTime now = LocalDateTime.now();
        definition.setCreatedAt(now);
        definition.setUpdatedAt(now);

        WorkflowDefinition saved = workflowDefinitionRepository.save(definition);
        return workflowDefinitionMapper.toResponse(saved);
    }

    /**
     * Brouillon de l'agence copié du workflow standard d'un type de dossier : mêmes codes de statut
     * (libellés, étapes, entonnoir et effets en dépendent), mêmes passages ; l'agence modifie
     * ensuite les passages permis, les rôles et les champs exigés.
     */
    @Transactional
    public WorkflowDefinitionResponse draftFromSystem(String caseType) {
        com.example.backend.workflow.DossierWorkflow system =
                com.example.backend.workflow.DossierWorkflowCatalog.systemWorkflow(caseType)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Type de dossier sans workflow standard : "
                                                        + caseType));
        List<Map<String, Object>> states = new ArrayList<>();
        List<String> finals = new ArrayList<>();
        for (com.example.backend.workflow.DossierWorkflow.State st : system.states()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("stateCode", st.code());
            m.put("stateName", statusLabels.label("CASE_STATUS", st.code()));
            m.put("stage", st.stage().name());
            m.put("funnelStep", st.funnelStep() != null ? st.funnelStep().name() : null);
            m.put("requires", st.requires());
            m.put("isInitial", st.code().equals(system.initialState()));
            boolean last = st.stage() != com.example.backend.workflow.DossierWorkflow.Stage.OPEN;
            m.put("isFinal", last);
            if (last) {
                finals.add(st.code());
            }
            states.add(m);
        }
        List<Map<String, Object>> transitions = new ArrayList<>();
        for (com.example.backend.workflow.DossierWorkflow.Transition t : system.transitions()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("fromState", t.from());
            m.put("toState", t.to());
            m.put("requiredFields", t.requiredFields());
            m.put("allowedRoles", t.allowedRoles());
            m.put("isActive", true);
            transitions.add(m);
        }
        WorkflowDefinitionRequest request = new WorkflowDefinitionRequest();
        request.setName("Règles de l'agence");
        request.setDescription("Copie du workflow standard, à adapter puis publier.");
        request.setCaseType(caseType);
        request.setStatesJson(states);
        request.setTransitionsJson(transitions);
        request.setInitialState(system.initialState());
        request.setFinalStates(String.join(",", finals));
        return createDefinition(request);
    }

    /** L'agence revient au workflow standard : la définition reste, inactive. */
    @Transactional
    public WorkflowDefinitionResponse deactivateWorkflow(Long id) {
        String orgId = TenantContext.getOrgId();
        WorkflowDefinition definition =
                workflowDefinitionRepository
                        .findById(id)
                        .filter(d -> orgId != null && orgId.equals(d.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Workflow definition not found with id: " + id));
        definition.setIsActive(false);
        definition.setUpdatedAt(LocalDateTime.now());
        WorkflowDefinition saved = workflowDefinitionRepository.save(definition);
        // Le parcours standard ne porte plus certaines étapes de ce workflow : les dossiers qui
        // s'y trouvent reçoivent celle qui les remplace, sinon ils ne pourraient plus bouger.
        retiredStatuses.resume(orgId, definition.getCaseType());
        return workflowDefinitionMapper.toResponse(saved);
    }

    /**
     * Une définition d'agence pour un type de dossier standard ne garde que des statuts de ce type
     * (libellés, étapes, entonnoir et effets en dépendent) et chaque passage relie deux de ses
     * statuts.
     */
    private void validateAgainstSystem(WorkflowDefinition definition) {
        java.util.Set<String> codes = new java.util.LinkedHashSet<>();
        if (definition.getStatesJson() != null) {
            for (Map<String, Object> st : definition.getStatesJson()) {
                Object code = st.get("stateCode");
                if (code != null) {
                    codes.add(code.toString());
                }
            }
        }
        List<String> errors = new ArrayList<>();
        com.example.backend.workflow.DossierWorkflowCatalog.systemWorkflow(definition.getCaseType())
                .ifPresent(
                        system -> {
                            for (String code : codes) {
                                if (!com.example.backend.workflow.DossierWorkflowCatalog.knows(
                                        definition.getCaseType(), code)) {
                                    errors.add("Statut inconnu pour ce type de dossier : " + code);
                                }
                            }
                        });
        if (definition.getInitialState() != null && !codes.contains(definition.getInitialState())) {
            errors.add("Statut de départ absent : " + definition.getInitialState());
        }
        if (definition.getTransitionsJson() != null) {
            for (Map<String, Object> t : definition.getTransitionsJson()) {
                String from = String.valueOf(t.get("fromState"));
                String to = String.valueOf(t.get("toState"));
                if (!codes.contains(from) || !codes.contains(to)) {
                    errors.add("Passage vers ou depuis un statut absent : " + from + " → " + to);
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new com.example.backend.exception.WorkflowValidationException(
                    "Workflow structure validation failed: " + String.join(" ; ", errors),
                    Map.of("errors", errors));
        }
    }

    /** Actions automatiques des passages (tâche, e-mail) : refus en français, 400. */
    private static void requireValidActions(List<Map<String, Object>> transitions) {
        List<String> errors = com.example.backend.workflow.TransitionActions.validate(transitions);
        if (!errors.isEmpty()) {
            throw new com.example.backend.exception.WorkflowValidationException(
                    String.join(" ", errors), Map.of("errors", errors));
        }
    }

    /**
     * Activer ne doit laisser aucun dossier ouvert dans un statut que la nouvelle définition n'a
     * plus : il ne pourrait plus bouger.
     */
    private void requireOpenDossiersStillPlaced(String orgId, WorkflowDefinition definition) {
        com.example.backend.workflow.DossierWorkflow next =
                com.example.backend.workflow.DossierWorkflow.fromDefinition(definition);
        java.util.Set<String> stranded = new java.util.TreeSet<>();
        for (Object[] row : dossierRepository.findCaseTypeAndStatusCodes(orgId)) {
            String caseType =
                    com.example.backend.workflow.DossierStatusCodes.effectiveCaseType(
                            (String) row[0]);
            String code = (String) row[1];
            if (code == null || !definition.getCaseType().equals(caseType) || next.hasState(code)) {
                continue;
            }
            boolean open =
                    com.example.backend.workflow.DossierWorkflowCatalog.systemWorkflow(caseType)
                            .flatMap(w -> w.state(code))
                            .map(
                                    st ->
                                            st.stage()
                                                    == com.example.backend.workflow.DossierWorkflow
                                                            .Stage.OPEN)
                            .orElse(true);
            if (open) {
                stranded.add(code);
            }
        }
        if (!stranded.isEmpty()) {
            throw conflict(
                    "WORKFLOW_STRANDS_DOSSIERS: des dossiers ouverts sont dans des statuts que ce"
                            + " workflow retire : "
                            + String.join(", ", stranded)
                            + ". Gardez ces statuts ou déplacez d'abord les dossiers.");
        }
    }

    @Transactional(readOnly = true)
    public WorkflowDefinitionResponse getDefinitionById(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        WorkflowDefinition definition =
                workflowDefinitionRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Workflow definition not found with id: " + id));

        if (!orgId.equals(definition.getOrgId())) {
            throw new EntityNotFoundException("Workflow definition not found with id: " + id);
        }

        return workflowDefinitionMapper.toResponse(definition);
    }

    @Transactional(readOnly = true)
    public Page<WorkflowDefinitionResponse> listDefinitions(
            String caseType, Boolean isActive, Pageable pageable) {

        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Page<WorkflowDefinition> definitions;

        if (caseType != null && !caseType.isBlank()) {
            if (isActive != null && isActive) {
                definitions =
                        workflowDefinitionRepository.findAll(
                                (root, query, cb) ->
                                        cb.and(
                                                cb.equal(root.get("orgId"), orgId),
                                                cb.equal(root.get("caseType"), caseType),
                                                cb.equal(root.get("isActive"), true)),
                                pageable);
            } else {
                definitions =
                        workflowDefinitionRepository.findAll(
                                (root, query, cb) ->
                                        cb.and(
                                                cb.equal(root.get("orgId"), orgId),
                                                cb.equal(root.get("caseType"), caseType)),
                                pageable);
            }
        } else if (isActive != null && isActive) {
            definitions =
                    workflowDefinitionRepository.findAll(
                            (root, query, cb) ->
                                    cb.and(
                                            cb.equal(root.get("orgId"), orgId),
                                            cb.equal(root.get("isActive"), true)),
                            pageable);
        } else {
            definitions =
                    workflowDefinitionRepository.findAll(
                            (root, query, cb) -> cb.equal(root.get("orgId"), orgId), pageable);
        }

        return definitions.map(workflowDefinitionMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public List<WorkflowDefinitionResponse> getTransitionsForCaseType(String caseType) {
        return getVersionsByCaseType(caseType);
    }

    @Transactional(readOnly = true)
    public List<WorkflowDefinitionResponse> getVersionsByCaseType(String caseType) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        List<WorkflowDefinition> definitions =
                workflowDefinitionRepository.findAllVersionsByCaseType(orgId, caseType);

        return definitions.stream()
                .map(workflowDefinitionMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public WorkflowDefinitionResponse updateDefinition(Long id, WorkflowDefinitionRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        WorkflowDefinition definition =
                workflowDefinitionRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Workflow definition not found with id: " + id));

        if (!orgId.equals(definition.getOrgId())) {
            throw new EntityNotFoundException("Workflow definition not found with id: " + id);
        }

        if (definition.getIsPublished()) {
            throw conflict("Cannot update published workflow. Create a new version instead.");
        }

        requireValidActions(request.getTransitionsJson());
        workflowDefinitionMapper.updateEntity(definition, request);
        // Publier et activer passent par leurs routes, jamais par une modification.
        definition.setIsPublished(false);
        definition.setIsActive(false);
        definition.setUpdatedAt(LocalDateTime.now());

        WorkflowDefinition updated = workflowDefinitionRepository.save(definition);
        return workflowDefinitionMapper.toResponse(updated);
    }

    @Transactional
    public WorkflowDefinitionResponse publishWorkflow(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        WorkflowDefinition definition =
                workflowDefinitionRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Workflow definition not found with id: " + id));

        if (!orgId.equals(definition.getOrgId())) {
            throw new EntityNotFoundException("Workflow definition not found with id: " + id);
        }

        workflowValidationService.validateWorkflowStructure(definition);
        validateAgainstSystem(definition);
        requireValidActions(definition.getTransitionsJson());

        definition.setIsPublished(true);
        definition.setUpdatedAt(LocalDateTime.now());

        WorkflowDefinition updated = workflowDefinitionRepository.save(definition);
        return workflowDefinitionMapper.toResponse(updated);
    }

    @Transactional
    public WorkflowDefinitionResponse activateWorkflow(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        WorkflowDefinition definition =
                workflowDefinitionRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Workflow definition not found with id: " + id));

        if (!orgId.equals(definition.getOrgId())) {
            throw new EntityNotFoundException("Workflow definition not found with id: " + id);
        }

        if (!definition.getIsPublished()) {
            throw conflict("Cannot activate unpublished workflow. Publish it first.");
        }
        requireOpenDossiersStillPlaced(orgId, definition);

        List<WorkflowDefinition> activeWorkflows =
                workflowDefinitionRepository
                        .findAllVersionsByCaseType(orgId, definition.getCaseType())
                        .stream()
                        .filter(WorkflowDefinition::getIsActive)
                        .collect(Collectors.toList());

        for (WorkflowDefinition active : activeWorkflows) {
            active.setIsActive(false);
            workflowDefinitionRepository.save(active);
        }

        definition.setIsActive(true);
        definition.setUpdatedAt(LocalDateTime.now());

        WorkflowDefinition updated = workflowDefinitionRepository.save(definition);
        return workflowDefinitionMapper.toResponse(updated);
    }

    @Transactional
    public WorkflowDefinitionResponse createNewVersion(Long parentId, String versionDescription) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        return workflowVersioningService.createNewVersion(parentId, versionDescription, orgId);
    }

    @Transactional
    public void deleteDefinition(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        WorkflowDefinition definition =
                workflowDefinitionRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Workflow definition not found with id: " + id));

        if (!orgId.equals(definition.getOrgId())) {
            throw new EntityNotFoundException("Workflow definition not found with id: " + id);
        }

        if (definition.getIsActive()) {
            throw conflict("Cannot delete active workflow. Deactivate it first.");
        }

        long activeDossiers =
                dossierRepository.count(
                        (root, query, cb) ->
                                cb.and(
                                        cb.equal(root.get("orgId"), orgId),
                                        cb.equal(root.get("workflowDefinitionId"), id)));

        if (activeDossiers > 0) {
            throw conflict(
                    "Cannot delete workflow with active dossiers. Found "
                            + activeDossiers
                            + " dossiers.");
        }

        // Les versions tirées de celle-ci se rattachent à son parent (la lignée reste lisible).
        for (WorkflowDefinition child :
                workflowDefinitionRepository.findAllVersionsByCaseType(
                        orgId, definition.getCaseType())) {
            if (id.equals(child.getParentVersionId())) {
                child.setParentVersionId(definition.getParentVersionId());
                workflowDefinitionRepository.save(child);
            }
        }
        workflowDefinitionRepository.delete(definition);
    }

    @Transactional(readOnly = true)
    public Page<WorkflowTransitionResponse> getTransitionHistory(
            Long dossierId, Pageable pageable) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Page<WorkflowTransition> transitions =
                workflowTransitionRepository.findByDossierId(dossierId, pageable);

        return transitions.map(workflowTransitionMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> validateTransition(
            Long dossierId, String fromStatus, String toStatus) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Dossier dossier =
                dossierRepository
                        .findById(dossierId)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + dossierId));

        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException("Dossier not found with id: " + dossierId);
        }

        return workflowValidationService.checkTransitionValidity(dossier, fromStatus, toStatus);
    }

    /** Étape faite hors de l'ordre brouillon → publié → actif (lot T4) : 409, pas 500. */
    private static org.springframework.web.server.ResponseStatusException conflict(String message) {
        return new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT, message);
    }
}
