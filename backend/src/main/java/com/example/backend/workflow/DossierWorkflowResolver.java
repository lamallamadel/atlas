package com.example.backend.workflow;

import com.example.backend.repository.WorkflowDefinitionRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Trouve le workflow applicable à un type de dossier : la définition publiée et active de
 * l'organisation, sinon le modèle système (ADR 0004). Une définition écrite avec d'autres statuts
 * que ceux du type de dossier (anciens codes NEW, APPOINTMENT…) est ignorée : elle figerait tous
 * les dossiers. La publication les refuse déjà ; seules d'anciennes lignes sont concernées. Les
 * étapes qu'un type a portées avant de changer de parcours restent admises : l'agence qui a publié
 * son workflow avec elles le garde.
 */
@Component
public class DossierWorkflowResolver {

    private final WorkflowDefinitionRepository workflowDefinitionRepository;

    public DossierWorkflowResolver(WorkflowDefinitionRepository workflowDefinitionRepository) {
        this.workflowDefinitionRepository = workflowDefinitionRepository;
    }

    public Optional<DossierWorkflow> resolve(String orgId, String caseType) {
        String effective = DossierStatusCodes.effectiveCaseType(caseType);
        Optional<DossierWorkflow> system = DossierWorkflowCatalog.systemWorkflow(effective);
        if (orgId != null && !orgId.isBlank()) {
            // Liste plutôt qu'Optional : plusieurs versions actives ne doivent pas faire échouer
            // la requête ; on retient la version publiée la plus récente.
            Optional<DossierWorkflow> orgWorkflow =
                    workflowDefinitionRepository
                            .findAllVersionsByCaseType(orgId, effective)
                            .stream()
                            .filter(d -> Boolean.TRUE.equals(d.getIsActive()))
                            .filter(d -> Boolean.TRUE.equals(d.getIsPublished()))
                            .findFirst()
                            .map(DossierWorkflow::fromDefinition)
                            .filter(w -> !w.stateCodes().isEmpty())
                            .filter(
                                    w ->
                                            system.isEmpty()
                                                    || w.stateCodes().stream()
                                                            .allMatch(
                                                                    code ->
                                                                            DossierWorkflowCatalog
                                                                                    .knows(
                                                                                            effective,
                                                                                            code)));
            if (orgWorkflow.isPresent()) {
                return orgWorkflow;
            }
        }
        return system;
    }
}
