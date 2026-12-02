package com.example.backend.closing;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.TaskPriority;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.event.DossierStatusChangedEvent;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.security.DossierScope;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierStatusCodes;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Dernier kilomètre (phase 3) : les conditions suspensives et les étapes entre le compromis et
 * l'acte. Une liste de départ est posée quand le dossier passe « Compromis signé » (ou à la
 * demande) ; l'agence l'adapte avec le notaire. Chaque condition a une tâche pour l'agent.
 */
@Service
public class ClosingService {

    private static final Logger log = LoggerFactory.getLogger(ClosingService.class);

    public static final String COMPROMISE_SIGNED = "CRM_COMPROMISE_SIGNED";
    public static final String CUSTOM = "CUSTOM";
    static final Set<String> PARTIES =
            Set.of(
                    ClosingConditionEntity.BUYER,
                    ClosingConditionEntity.SELLER,
                    ClosingConditionEntity.AGENCY);
    static final Set<String> STATUSES =
            Set.of(
                    ClosingConditionEntity.PENDING,
                    ClosingConditionEntity.MET,
                    ClosingConditionEntity.WAIVED,
                    ClosingConditionEntity.FAILED);

    /** Une condition de la liste de départ : échéance en jours après le compromis. */
    record Template(
            String code,
            String label,
            String party,
            int days,
            boolean remindClient,
            TaskPriority priority) {}

    /**
     * Liste de départ, à adapter avec le notaire ou l'adoul : ce n'est pas un conseil juridique.
     * Délais usuels, modifiables condition par condition.
     */
    static final List<Template> DEFAULTS =
            List.of(
                    new Template(
                            "LOAN",
                            "Obtention du prêt immobilier par l'acquéreur",
                            ClosingConditionEntity.BUYER,
                            45,
                            true,
                            TaskPriority.HIGH),
                    new Template(
                            "LAND_TITLE",
                            "Certificat de propriété récent (conservation foncière)",
                            ClosingConditionEntity.SELLER,
                            15,
                            true,
                            TaskPriority.MEDIUM),
                    new Template(
                            "TAX_CLEARANCE",
                            "Quitus fiscal : taxes locales réglées (taxe de services communaux,"
                                    + " taxe d'habitation)",
                            ClosingConditionEntity.SELLER,
                            30,
                            true,
                            TaskPriority.MEDIUM),
                    new Template(
                            "SYNDIC",
                            "Attestation du syndic : charges de copropriété réglées",
                            ClosingConditionEntity.SELLER,
                            30,
                            true,
                            TaskPriority.MEDIUM),
                    new Template(
                            "MORTGAGE_RELEASE",
                            "Mainlevée d'hypothèque, si le bien est hypothéqué",
                            ClosingConditionEntity.SELLER,
                            40,
                            false,
                            TaskPriority.MEDIUM),
                    new Template(
                            "BALANCE",
                            "Solde du prix consigné chez le notaire",
                            ClosingConditionEntity.BUYER,
                            55,
                            true,
                            TaskPriority.HIGH),
                    new Template(
                            "DEED",
                            "Signature de l'acte définitif",
                            ClosingConditionEntity.AGENCY,
                            60,
                            false,
                            TaskPriority.HIGH));

    private final ClosingConditionRepository conditions;
    private final DossierRepository dossiers;
    private final TaskRepository tasks;
    private final TransactionTemplate newTransaction;

    public ClosingService(
            ClosingConditionRepository conditions,
            DossierRepository dossiers,
            TaskRepository tasks,
            PlatformTransactionManager transactionManager) {
        this.conditions = conditions;
        this.dossiers = dossiers;
        this.tasks = tasks;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // ------------------------------------------------------------------ lecture

    public record Condition(
            Long id,
            String code,
            String label,
            String party,
            LocalDate dueDate,
            Long daysLeft,
            boolean overdue,
            String status,
            boolean remindClient,
            LocalDateTime lastReminderAt,
            int reminderCount,
            String reminderIssue,
            String note,
            Long taskId) {}

    public record Closing(
            Long dossierId,
            boolean compromiseSigned,
            int pending,
            int overdue,
            List<Condition> conditions) {}

    @Transactional(readOnly = true)
    public Closing forDossier(Long dossierId) {
        Dossier d = dossier(dossierId);
        LocalDate today = LocalDate.now();
        List<Condition> list =
                conditions.findByDossierIdOrderByPositionAscIdAsc(d.getId()).stream()
                        .map(c -> view(c, today))
                        .toList();
        return new Closing(
                d.getId(),
                COMPROMISE_SIGNED.equals(d.getStatusCode()),
                (int)
                        list.stream()
                                .filter(c -> ClosingConditionEntity.PENDING.equals(c.status()))
                                .count(),
                (int) list.stream().filter(Condition::overdue).count(),
                list);
    }

    static Condition view(ClosingConditionEntity c, LocalDate today) {
        Long daysLeft =
                c.getDueDate() == null ? null : ChronoUnit.DAYS.between(today, c.getDueDate());
        boolean overdue =
                ClosingConditionEntity.PENDING.equals(c.getStatus())
                        && daysLeft != null
                        && daysLeft < 0;
        return new Condition(
                c.getId(),
                c.getCode(),
                c.getLabel(),
                c.getParty(),
                c.getDueDate(),
                daysLeft,
                overdue,
                c.getStatus(),
                c.isRemindClient(),
                c.getLastReminderAt(),
                c.getReminderCount(),
                c.getReminderIssue(),
                c.getNote(),
                c.getTaskId());
    }

    // ------------------------------------------------------------------ écriture

    public record InitBody(LocalDate compromiseDate, Boolean includeLoan) {}

    /** Pose la liste de départ (une seule fois) : échéances comptées depuis le compromis. */
    @Transactional
    public Closing initialize(Long dossierId, InitBody body) {
        Dossier d = dossier(dossierId);
        if (conditions.existsByDossierId(d.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "CLOSING_ALREADY_STARTED: la liste existe déjà.");
        }
        LocalDate start =
                body != null && body.compromiseDate() != null
                        ? body.compromiseDate()
                        : LocalDate.now();
        boolean loan = body == null || body.includeLoan() == null || body.includeLoan();
        createDefaults(d, start, loan);
        return forDossier(d.getId());
    }

    private void createDefaults(Dossier d, LocalDate start, boolean loan) {
        int position = 0;
        for (Template t : DEFAULTS) {
            if (!loan && "LOAN".equals(t.code())) {
                continue;
            }
            ClosingConditionEntity c = new ClosingConditionEntity();
            c.setOrgId(d.getOrgId());
            c.setDossierId(d.getId());
            c.setCode(t.code());
            c.setLabel(t.label());
            c.setParty(t.party());
            c.setDueDate(start.plusDays(t.days()));
            c.setStatus(ClosingConditionEntity.PENDING);
            c.setPosition(position++);
            c.setRemindClient(t.remindClient());
            c.setReminderCount(0);
            ClosingConditionEntity saved = conditions.save(c);
            saved.setTaskId(createTask(d, saved, t.priority()).getId());
        }
    }

    public record ConditionBody(
            String label, String party, LocalDate dueDate, Boolean remindClient, String note) {}

    @Transactional
    public Closing add(Long dossierId, ConditionBody body) {
        Dossier d = dossier(dossierId);
        if (body == null || body.label() == null || body.label().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LABEL_REQUIRED");
        }
        String party = party(body.party());
        int position =
                conditions.findByDossierIdOrderByPositionAscIdAsc(d.getId()).stream()
                                .mapToInt(ClosingConditionEntity::getPosition)
                                .max()
                                .orElse(-1)
                        + 1;
        ClosingConditionEntity c = new ClosingConditionEntity();
        c.setOrgId(d.getOrgId());
        c.setDossierId(d.getId());
        c.setCode(CUSTOM);
        c.setLabel(trim(body.label(), 200));
        c.setParty(party);
        c.setDueDate(body.dueDate());
        c.setStatus(ClosingConditionEntity.PENDING);
        c.setPosition(position);
        c.setRemindClient(
                Boolean.TRUE.equals(body.remindClient())
                        && !ClosingConditionEntity.AGENCY.equals(party));
        c.setReminderCount(0);
        c.setNote(trim(body.note(), 500));
        ClosingConditionEntity saved = conditions.save(c);
        saved.setTaskId(createTask(d, saved, TaskPriority.MEDIUM).getId());
        return forDossier(d.getId());
    }

    public record UpdateBody(
            String status, LocalDate dueDate, Boolean remindClient, String note, String label) {}

    /** Change le statut, l'échéance, les rappels ou la note ; la tâche de l'agent suit. */
    @Transactional
    public Closing update(Long conditionId, UpdateBody body) {
        ClosingConditionEntity c = condition(conditionId);
        Dossier d = dossier(c.getDossierId());
        if (body == null) {
            return forDossier(d.getId());
        }
        if (body.label() != null && !body.label().isBlank()) {
            c.setLabel(trim(body.label(), 200));
        }
        if (body.note() != null) {
            c.setNote(body.note().isBlank() ? null : trim(body.note(), 500));
        }
        if (body.remindClient() != null) {
            c.setRemindClient(
                    body.remindClient() && !ClosingConditionEntity.AGENCY.equals(c.getParty()));
        }
        if (body.dueDate() != null && !body.dueDate().equals(c.getDueDate())) {
            c.setDueDate(body.dueDate());
            c.setReminderIssue(null);
            task(c).ifPresent(t -> t.setDueDate(body.dueDate().atTime(LocalTime.of(9, 0))));
        }
        if (body.status() != null && !body.status().equals(c.getStatus())) {
            if (!STATUSES.contains(body.status())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_STATUS");
            }
            c.setStatus(body.status());
            boolean resolved = !ClosingConditionEntity.PENDING.equals(body.status());
            c.setResolvedAt(resolved ? LocalDateTime.now() : null);
            c.setResolvedBy(resolved ? DossierScope.userId() : null);
            task(c).ifPresent(
                            t -> {
                                if (ClosingConditionEntity.MET.equals(body.status())) {
                                    t.setStatus(TaskStatus.COMPLETED);
                                    t.setCompletedAt(LocalDateTime.now());
                                } else if (resolved) {
                                    t.setStatus(TaskStatus.CANCELLED);
                                } else {
                                    t.setStatus(TaskStatus.TODO);
                                    t.setCompletedAt(null);
                                }
                            });
        }
        return forDossier(d.getId());
    }

    @Transactional
    public Closing delete(Long conditionId) {
        ClosingConditionEntity c = condition(conditionId);
        Long dossierId = c.getDossierId();
        task(c).filter(t -> t.getStatus() != TaskStatus.COMPLETED)
                .ifPresent(t -> t.setStatus(TaskStatus.CANCELLED));
        conditions.delete(c);
        return forDossier(dossierId);
    }

    /** Le dossier passe « Compromis signé » : la liste de départ est posée s'il n'en a pas. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onStatusChanged(DossierStatusChangedEvent event) {
        Dossier d = event.getDossier();
        if (d == null
                || d.getId() == null
                || !COMPROMISE_SIGNED.equals(DossierStatusCodes.normalize(d.getStatusCode()))) {
            return;
        }
        // Transaction à part, erreur interceptée à l'extérieur : le changement de statut, déjà
        // validé, n'est jamais remis en cause.
        try {
            newTransaction.executeWithoutResult(status -> startList(d));
        } catch (RuntimeException e) {
            log.warn(
                    "Conditions du dossier {} non posées après le compromis : {}",
                    d.getId(),
                    e.getMessage());
        }
    }

    void startList(Dossier d) {
        if (!conditions.existsByDossierId(d.getId())) {
            createDefaults(d, LocalDate.now(), true);
        }
    }

    // ------------------------------------------------------------------ outils

    private TaskEntity createTask(Dossier d, ClosingConditionEntity c, TaskPriority priority) {
        TaskEntity t = new TaskEntity();
        t.setOrgId(d.getOrgId());
        t.setDossierId(d.getId());
        t.setAssignedTo(d.getAssignedTo());
        t.setTitle(trim("Compromis : " + c.getLabel(), 255));
        t.setDescription(
                "Condition à lever avant l'acte"
                        + (ClosingConditionEntity.AGENCY.equals(c.getParty())
                                ? "."
                                : " (" + partyLabel(c.getParty()) + ")."));
        t.setDueDate(c.getDueDate() == null ? null : c.getDueDate().atTime(LocalTime.of(9, 0)));
        t.setPriority(priority);
        t.setStatus(TaskStatus.TODO);
        return tasks.save(t);
    }

    static String partyLabel(String party) {
        return switch (party) {
            case ClosingConditionEntity.BUYER -> "acquéreur";
            case ClosingConditionEntity.SELLER -> "vendeur";
            default -> "agence";
        };
    }

    private java.util.Optional<TaskEntity> task(ClosingConditionEntity c) {
        return c.getTaskId() == null ? java.util.Optional.empty() : tasks.findById(c.getTaskId());
    }

    private Dossier dossier(Long id) {
        String orgId = TenantContext.getOrgId();
        return dossiers.findById(id)
                .filter(d -> orgId != null && orgId.equals(d.getOrgId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private ClosingConditionEntity condition(Long id) {
        String orgId = TenantContext.getOrgId();
        return conditions
                .findById(id)
                .filter(c -> orgId != null && orgId.equals(c.getOrgId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static String party(String value) {
        String p = value == null ? ClosingConditionEntity.AGENCY : value.toUpperCase();
        if (!PARTIES.contains(p)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_PARTY");
        }
        return p;
    }

    private static String trim(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    static List<String> codes() {
        List<String> out = new ArrayList<>();
        DEFAULTS.forEach(t -> out.add(t.code()));
        return out;
    }
}
