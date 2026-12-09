package com.example.backend.workflow;

import com.example.backend.branding.AgencyEmailLayout;
import com.example.backend.dto.TaskCreateRequest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.WorkflowDefinition;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.TaskPriority;
import com.example.backend.event.DossierStatusChangedEvent;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.PartiePrenanteRepository;
import com.example.backend.repository.WorkflowDefinitionRepository;
import com.example.backend.service.OutboundMessageService;
import com.example.backend.service.TaskService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Exécute, après validation du changement de statut, les actions réglées sur ce passage dans le
 * workflow actif de l'agence ({@link TransitionActions}). Chaque action a sa propre transaction :
 * l'échec de l'une n'annule ni le changement de statut ni les autres.
 */
@Component
public class TransitionActionRunner {

    private static final Logger log = LoggerFactory.getLogger(TransitionActionRunner.class);

    private final WorkflowDefinitionRepository definitions;
    private final TaskService tasks;
    private final OutboundMessageService outbound;
    private final ConsentementRepository consents;
    private final PartiePrenanteRepository parties;
    private final OrganizationRepository organizations;
    private final AgencyEmailLayout emailLayout;
    private final OrgScope orgScope;
    private final TransactionTemplate tx;

    public TransitionActionRunner(
            WorkflowDefinitionRepository definitions,
            TaskService tasks,
            OutboundMessageService outbound,
            ConsentementRepository consents,
            PartiePrenanteRepository parties,
            OrganizationRepository organizations,
            AgencyEmailLayout emailLayout,
            OrgScope orgScope,
            PlatformTransactionManager transactionManager) {
        this.definitions = definitions;
        this.tasks = tasks;
        this.outbound = outbound;
        this.consents = consents;
        this.parties = parties;
        this.organizations = organizations;
        this.emailLayout = emailLayout;
        this.orgScope = orgScope;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStatusChanged(DossierStatusChangedEvent event) {
        Dossier d = event.getDossier();
        if (d == null || d.getOrgId() == null || event.getToCode() == null) {
            return;
        }
        String caseType = DossierStatusCodes.effectiveCaseType(d.getCaseType());
        List<Map<String, Object>> actions;
        try {
            actions =
                    orgScope.as(
                            d.getOrgId(),
                            () ->
                                    definitions
                                            .findActiveWorkflowByCaseType(d.getOrgId(), caseType)
                                            .map(def -> actionsOf(def, event))
                                            .orElse(List.of()));
        } catch (RuntimeException e) {
            log.warn("Actions du passage illisibles pour le dossier {}", d.getId(), e);
            return;
        }
        log.debug(
                "Passage {} → {} du dossier {} : {} action(s)",
                event.getFromCode(),
                event.getToCode(),
                d.getId(),
                actions.size());
        for (int i = 0; i < actions.size(); i++) {
            Map<String, Object> action = actions.get(i);
            int index = i;
            try {
                orgScope.run(
                        d.getOrgId(),
                        () -> tx.executeWithoutResult(s -> run(d, event, action, index)));
            } catch (Throwable e) {
                log.warn(
                        "Action {} du passage {} → {} non exécutée pour le dossier {}",
                        action.get("type"),
                        event.getFromCode(),
                        event.getToCode(),
                        d.getId(),
                        e);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> actionsOf(
            WorkflowDefinition def, DossierStatusChangedEvent event) {
        if (def.getTransitionsJson() == null) {
            return List.of();
        }
        return def.getTransitionsJson().stream()
                .filter(t -> Objects.equals(t.get("fromState"), event.getFromCode()))
                .filter(t -> Objects.equals(t.get("toState"), event.getToCode()))
                .filter(t -> !Boolean.FALSE.equals(t.get("isActive")))
                .findFirst()
                .map(t -> t.get("actionsJson"))
                .filter(List.class::isInstance)
                .map(
                        a ->
                                ((List<Object>) a)
                                        .stream()
                                                .filter(Map.class::isInstance)
                                                .map(m -> (Map<String, Object>) m)
                                                .toList())
                .orElse(List.of());
    }

    private void run(
            Dossier d, DossierStatusChangedEvent event, Map<String, Object> action, int index) {
        String type = TransitionActions.str(action.get("type"));
        if (TransitionActions.CREATE_TASK.equals(type)) {
            TaskCreateRequest task = new TaskCreateRequest();
            task.setDossierId(d.getId());
            task.setTitle(TransitionActions.str(action.get("title")).trim());
            Integer days = TransitionActions.dueInDays(action);
            task.setDueDate(LocalDateTime.now().plusDays(days == null ? 1 : days));
            boolean toAgent = !TransitionActions.MOVER.equals(action.get("assignTo"));
            String assignee =
                    toAgent && d.getAssignedTo() != null && !d.getAssignedTo().isBlank()
                            ? d.getAssignedTo()
                            : event.getUserId();
            task.setAssignedTo(assignee);
            task.setPriority(TaskPriority.MEDIUM);
            task.setDescription(
                    "Créée automatiquement au passage vers « " + event.getToCode() + " ».");
            tasks.create(task);
        } else if (TransitionActions.SEND_EMAIL.equals(type)) {
            String email = clientEmail(d);
            // Accord vérifié avant l'envoi : un refus du service d'envoi annulerait la transaction.
            if (email == null || email.isBlank() || !agreedByEmail(d.getId())) {
                return;
            }
            String agency =
                    organizations
                            .findByOrgId(d.getOrgId())
                            .map(o -> o.getDisplayName())
                            .filter(n -> n != null && !n.isBlank())
                            .orElse("Votre agence");
            String text =
                    TransitionActions.fill(
                            TransitionActions.str(action.get("text")).trim(),
                            d.getLeadName(),
                            agency);
            String subject = TransitionActions.str(action.get("subject")).trim();
            outbound.createOutboundMessage(
                    d.getId(),
                    MessageChannel.EMAIL,
                    email.trim(),
                    null,
                    subject.isEmpty() ? agency + " — votre dossier" : subject,
                    emailLayout.payload(d.getOrgId(), text),
                    "wf-action-"
                            + d.getId()
                            + "-"
                            + event.getToCode()
                            + "-"
                            + index
                            + "-"
                            + event.getTimestamp(),
                    ConsentementType.TRANSACTIONNEL);
        }
    }

    /** E-mail du client : celui du dossier, sinon celui d'un contact du dossier. */
    private String clientEmail(Dossier d) {
        if (d.getLeadEmail() != null && !d.getLeadEmail().isBlank()) {
            return d.getLeadEmail();
        }
        return parties.findByDossierId(d.getId()).stream()
                .map(p -> p.getEmail())
                .filter(e -> e != null && !e.isBlank())
                .findFirst()
                .orElse(null);
    }

    private boolean agreedByEmail(Long dossierId) {
        return consents
                .findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
                        dossierId, ConsentementChannel.EMAIL, ConsentementType.TRANSACTIONNEL)
                .stream()
                .findFirst()
                .map(c -> c.getStatus() == ConsentementStatus.GRANTED)
                .orElse(false);
    }
}
