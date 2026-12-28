package com.example.backend.assistant;

import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * « À traiter aujourd'hui » de l'accueil d'Atlas IA : tiré des dossiers, rendez-vous et tâches de
 * l'utilisateur au moment de la lecture, sans modèle. Une carte sans rien à faire n'est pas montrée
 * ; chaque carte porte la question à poser à l'assistant.
 */
@Component
public class AssistantToday {

    /** Sans activité depuis ce nombre de jours, un dossier ouvert est à relancer. */
    static final int FOLLOW_UP_DAYS = 3;

    static final Set<DossierStatus> OPEN =
            Set.of(
                    DossierStatus.NEW,
                    DossierStatus.QUALIFYING,
                    DossierStatus.QUALIFIED,
                    DossierStatus.APPOINTMENT);

    private static final DateTimeFormatter HOUR =
            DateTimeFormatter.ofPattern("HH'h'mm", Locale.FRENCH);

    public record Card(
            String kind,
            String icon,
            long count,
            String title,
            String detail,
            String action,
            String prompt) {}

    private final AssistantWorkQueries queries;
    private final AppointmentRepository appointments;
    private final TaskRepository tasks;

    public AssistantToday(
            AssistantWorkQueries queries,
            AppointmentRepository appointments,
            TaskRepository tasks) {
        this.queries = queries;
        this.appointments = appointments;
        this.tasks = tasks;
    }

    @Transactional(readOnly = true)
    public List<Card> cards() {
        String user =
                CurrentUser.id()
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.FORBIDDEN, "USER_REQUIRED"));
        LocalDateTime now = LocalDateTime.now();
        List<Card> out = new ArrayList<>();

        Page<Dossier> late =
                queries.waitingForFollowUp(
                        user, OPEN, now.minusDays(FOLLOW_UP_DAYS), PageRequest.of(0, 3));
        if (late.getTotalElements() > 0) {
            long n = late.getTotalElements();
            out.add(
                    new Card(
                            "RELANCES",
                            "clock",
                            n,
                            n + (n > 1 ? " relances en retard" : " relance en retard"),
                            names(late.getContent())
                                    + (n > 1 ? " attendent" : " attend")
                                    + " depuis plus de "
                                    + FOLLOW_UP_DAYS
                                    + " jours.",
                            "Rédiger les relances",
                            AssistantSkill.MES_RELANCES.prompt()));
        }

        LocalDateTime dayStart = LocalDate.now().atStartOfDay();
        List<AppointmentEntity> visits =
                appointments
                        .findForAgent(
                                TenantContext.getOrgId(), user, dayStart, dayStart.plusDays(1))
                        .stream()
                        .filter(a -> !AppointmentStatus.NOT_HELD.contains(a.getStatus()))
                        .sorted(Comparator.comparing(AppointmentEntity::getStartTime))
                        .toList();
        if (!visits.isEmpty()) {
            int n = visits.size();
            out.add(
                    new Card(
                            "VISITES",
                            "calendar",
                            n,
                            n + (n > 1 ? " rendez-vous aujourd’hui" : " rendez-vous aujourd’hui"),
                            String.join(
                                            " ; ",
                                            visits.stream()
                                                    .limit(3)
                                                    .map(AssistantToday::visitLine)
                                                    .toList())
                                    + ".",
                            "Préparer les visites",
                            "Prépare mes rendez-vous d'aujourd'hui : pour chacun, le client, le bien,"
                                    + " l'historique et les questions à poser."));
        }

        Page<Dossier> fresh = queries.newFor(user, DossierStatus.NEW, PageRequest.of(0, 3));
        if (fresh.getTotalElements() > 0) {
            long n = fresh.getTotalElements();
            out.add(
                    new Card(
                            "NOUVEAUX",
                            "inbox",
                            n,
                            n
                                    + (n > 1
                                            ? " nouveaux dossiers à traiter"
                                            : " nouveau dossier à traiter"),
                            names(fresh.getContent()) + ".",
                            "Répondre",
                            "Quels nouveaux dossiers attendent une réponse ? Propose une première"
                                    + " réponse pour chacun."));
        }

        List<TaskEntity> overdue = tasks.findOverdueTasks(user, now);
        if (!overdue.isEmpty()) {
            int n = overdue.size();
            out.add(
                    new Card(
                            "TACHES",
                            "tasks",
                            n,
                            n + (n > 1 ? " tâches en retard" : " tâche en retard"),
                            String.join(
                                            " ; ",
                                            overdue.stream()
                                                    .limit(3)
                                                    .map(TaskEntity::getTitle)
                                                    .filter(Objects::nonNull)
                                                    .toList())
                                    + ".",
                            "Voir les tâches",
                            "Quelles sont mes tâches en retard, et par laquelle commencer ?"));
        }
        return out;
    }

    private static String names(List<Dossier> dossiers) {
        List<String> n =
                dossiers.stream()
                        .map(
                                d ->
                                        d.getLeadName() != null
                                                ? d.getLeadName()
                                                : "Dossier " + d.getId())
                        .toList();
        if (n.size() <= 1) {
            return n.isEmpty() ? "" : n.get(0);
        }
        return String.join(", ", n.subList(0, n.size() - 1)) + " et " + n.get(n.size() - 1);
    }

    private static String visitLine(AppointmentEntity a) {
        String who =
                a.getDossier() != null && a.getDossier().getLeadName() != null
                        ? " avec " + a.getDossier().getLeadName()
                        : "";
        String where =
                a.getLocation() != null && !a.getLocation().isBlank() ? ", " + a.getLocation() : "";
        return a.getStartTime().format(HOUR) + who + where;
    }
}
