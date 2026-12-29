package com.example.backend.meetings;

import com.example.backend.agenda.AgendaAccess;
import com.example.backend.dto.TaskCreateRequest;
import com.example.backend.entity.enums.TaskPriority;
import com.example.backend.service.TaskService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Compte rendu : points traités, décisions, actions, et leur passage en tâches (SF-32, UC-MTG5).
 * Chaque écriture réserve la réunion : ni note sur une réunion annulée entre-temps, ni tâche en
 * double.
 */
@Service
public class MeetingNotesService {

    static final int MAX_NOTES = 100;
    private static final int DECISION = 500;
    private static final int ACTION = 200;

    /** Fin de journée : une action pour aujourd'hui n'est pas en retard dès le matin. */
    private static final LocalTime DUE_AT = LocalTime.of(18, 0);

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);

    public record DoneRequest(boolean done) {}

    public record DecisionRequest(String text) {}

    public record ActionRequest(String title, String assigneeId, LocalDate dueDate) {}

    public record TasksCreated(int created) {}

    private final MeetingAgendaItemRepository agendaItems;
    private final MeetingDecisionRepository decisions;
    private final MeetingActionRepository actions;
    private final MeetingParticipantRepository participants;
    private final MeetingAccess access;
    private final MeetingService meetings;
    private final AgendaAccess team;
    private final TaskService tasks;

    public MeetingNotesService(
            MeetingAgendaItemRepository agendaItems,
            MeetingDecisionRepository decisions,
            MeetingActionRepository actions,
            MeetingParticipantRepository participants,
            MeetingAccess access,
            MeetingService meetings,
            AgendaAccess team,
            TaskService tasks) {
        this.agendaItems = agendaItems;
        this.decisions = decisions;
        this.actions = actions;
        this.participants = participants;
        this.access = access;
        this.meetings = meetings;
        this.team = team;
        this.tasks = tasks;
    }

    @Transactional
    public MeetingService.AgendaItemView setDone(Long id, Long itemId, boolean done) {
        Meeting m = access.requireNote(id);
        MeetingAgendaItem item =
                agendaItems
                        .findByIdAndMeetingId(itemId, m.getId())
                        .orElseThrow(() -> missing("point introuvable."));
        item.setDone(done);
        return new MeetingService.AgendaItemView(item.getId(), item.getTitle(), done);
    }

    @Transactional
    public MeetingService.DecisionView addDecision(Long id, String typed) {
        Meeting m = access.requireNote(id);
        String text = text(typed, DECISION, "Écrivez la décision.");
        checkRoom(decisions.countByMeetingId(m.getId()));
        MeetingDecision d = new MeetingDecision();
        d.setOrgId(m.getOrgId());
        d.setMeetingId(m.getId());
        d.setText(text);
        decisions.save(d);
        return new MeetingService.DecisionView(d.getId(), d.getText());
    }

    @Transactional
    public void removeDecision(Long id, Long decisionId) {
        Meeting m = access.requireNote(id);
        decisions.delete(
                decisions
                        .findByIdAndMeetingId(decisionId, m.getId())
                        .orElseThrow(() -> missing("décision introuvable.")));
    }

    @Transactional
    public MeetingService.ActionView addAction(Long id, ActionRequest in) {
        Meeting m = access.requireNote(id);
        String title = text(in.title(), ACTION, "Écrivez l'action.");
        if (in.assigneeId() == null
                || participants.findByMeetingIdAndUserId(m.getId(), in.assigneeId()).isEmpty()
                || !team.isActiveMember(in.assigneeId())) {
            throw refused("Choisissez un responsable parmi les participants encore dans l'équipe.");
        }
        if (in.dueDate() == null || in.dueDate().isBefore(LocalDate.now())) {
            throw refused("Choisissez une échéance à partir d'aujourd'hui.");
        }
        checkRoom(actions.countByMeetingId(m.getId()));
        MeetingAction a = new MeetingAction();
        a.setOrgId(m.getOrgId());
        a.setMeetingId(m.getId());
        a.setTitle(title);
        a.setAssigneeId(in.assigneeId());
        a.setDueDate(in.dueDate());
        return meetings.view(actions.save(a));
    }

    @Transactional
    public void removeAction(Long id, Long actionId) {
        Meeting m = access.requireNote(id);
        MeetingAction a =
                actions.findByIdAndMeetingId(actionId, m.getId())
                        .orElseThrow(() -> missing("action introuvable."));
        if (a.getSentAt() != null) {
            throw MeetingRules.refused(
                    HttpStatus.CONFLICT,
                    "MEETING_ACTION_SENT: cette action est déjà dans les tâches. Modifiez la"
                            + " tâche.");
        }
        actions.delete(a);
    }

    /**
     * Une tâche par action pas encore envoyée. C'est {@code sentAt} qui le dit, pas la tâche : la
     * supprimer ne la recrée pas. La liste des tâches se lit par toute l'agence : le titre de la
     * réunion n'y figure pas.
     */
    @Transactional
    public TasksCreated sendTasks(Long id) {
        Meeting m = access.requireReport(id);
        List<MeetingAction> waiting = actions.findByMeetingIdAndSentAtIsNullOrderById(m.getId());
        waiting.stream()
                .filter(a -> !team.isActiveMember(a.getAssigneeId()))
                .findFirst()
                .ifPresent(
                        a -> {
                            throw MeetingRules.refused(
                                    HttpStatus.CONFLICT,
                                    "MEETING_ACTION_ASSIGNEE: « "
                                            + a.getTitle()
                                            + " » revient à une personne qui n'est plus dans"
                                            + " l'équipe. Retirez cette action, puis notez-la pour"
                                            + " quelqu'un d'autre.");
                        });
        for (MeetingAction a : waiting) {
            TaskCreateRequest task = new TaskCreateRequest();
            task.setTitle(a.getTitle());
            task.setDescription(
                    "Action décidée en réunion d'équipe le " + DAY.format(m.getStartTime()) + ".");
            task.setAssignedTo(a.getAssigneeId());
            task.setDueDate(a.getDueDate().atTime(DUE_AT));
            task.setPriority(TaskPriority.MEDIUM);
            a.setTaskId(tasks.create(task).getId());
            a.setSentAt(LocalDateTime.now());
        }
        return new TasksCreated(waiting.size());
    }

    private static String text(String typed, int max, String empty) {
        String text = typed == null ? "" : typed.strip();
        if (text.isEmpty()) {
            throw refused(empty);
        }
        if (text.length() > max) {
            throw refused(max + " caractères au plus.");
        }
        return text;
    }

    private static void checkRoom(long already) {
        if (already >= MAX_NOTES) {
            throw refused("Un compte rendu garde 100 décisions et 100 actions au plus.");
        }
    }

    private static ResponseStatusException refused(String reason) {
        return MeetingRules.refused(HttpStatus.BAD_REQUEST, "MEETING_NOTE: " + reason);
    }

    private static ResponseStatusException missing(String reason) {
        return MeetingRules.refused(HttpStatus.NOT_FOUND, "MEETING_NOTE_NOT_FOUND: " + reason);
    }
}
