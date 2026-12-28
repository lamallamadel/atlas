package com.example.backend.daylist;

import com.example.backend.agenda.AgendaAccess;
import com.example.backend.dto.BuyerInboxItem;
import com.example.backend.dto.BuyerInboxResponse;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.BuyerInboxService;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Page « Relances et visites » : tout ce qui attend l'agent. Aux réponses des clients sur les biens
 * proposés ({@link BuyerInboxService}) s'ajoutent les nouveaux clients sans réponse, les tâches et
 * rappels du jour, les clients sans nouvelles et tous les rendez-vous de la semaine.
 */
@Service
public class DayListService {

    /** Sans activité depuis ce nombre de jours, un client est à relancer. */
    static final int SILENT_DAYS = 3;

    static final int APPOINTMENT_DAYS = 7;
    static final Pageable MAX = PageRequest.of(0, 100);

    private static final Set<ActivityType> CONTACT =
            Set.of(
                    ActivityType.CALL_LOGGED,
                    ActivityType.MESSAGE_SENT,
                    ActivityType.CONVERSATION_REPLY);
    private static final Set<DossierStatus> OPEN =
            Set.of(
                    DossierStatus.NEW,
                    DossierStatus.QUALIFYING,
                    DossierStatus.QUALIFIED,
                    DossierStatus.APPOINTMENT);
    private static final Set<TaskStatus> TODO = Set.of(TaskStatus.TODO, TaskStatus.IN_PROGRESS);

    /** {@code unassigned} : personne ne s'en occupe encore. */
    public record ClientLine(
            Long dossierId,
            String name,
            String phone,
            String source,
            LocalDateTime since,
            boolean unassigned) {}

    public record TaskLine(
            Long id,
            String title,
            LocalDateTime dueAt,
            boolean late,
            Long dossierId,
            String name) {}

    public record AppointmentLine(
            Long id,
            Long dossierId,
            String name,
            String phone,
            LocalDateTime startTime,
            String location) {}

    public record DayList(
            List<BuyerInboxItem> items,
            Map<String, Integer> counts,
            List<ClientLine> unanswered,
            List<TaskLine> tasks,
            List<ClientLine> silent,
            List<AppointmentLine> appointments) {}

    private final BuyerInboxService inbox;
    private final DayListQueries queries;
    private final DossierRepository dossiers;
    private final AgendaAccess access;

    public DayListService(
            BuyerInboxService inbox,
            DayListQueries queries,
            DossierRepository dossiers,
            AgendaAccess access) {
        this.inbox = inbox;
        this.queries = queries;
        this.dossiers = dossiers;
        this.access = access;
    }

    /**
     * @param agent si non nul, seulement ce qui attend cet agent (et les nouveaux clients que
     *     personne n'a pris)
     */
    @Transactional(readOnly = true)
    public DayList day(String agent, LocalDateTime now) {
        BuyerInboxResponse replies = inbox.inbox(agent, now);
        String org = TenantContext.getOrgId();
        String user = agent == null ? "" : agent;

        List<ClientLine> unanswered =
                queries
                        .unanswered(
                                org,
                                user,
                                DossierStatus.NEW,
                                CONTACT,
                                MessageDirection.OUTBOUND,
                                AppointmentStatus.PLANNED,
                                now,
                                MAX)
                        .stream()
                        .map(d -> client(d, d.getCreatedAt()))
                        .toList();
        List<TaskEntity> due =
                queries.tasksDue(
                        org, user, TODO, now.toLocalDate().plusDays(1).atStartOfDay(), MAX);
        Map<Long, Dossier> known =
                dossiers
                        .findAllById(
                                due.stream()
                                        .map(TaskEntity::getDossierId)
                                        .filter(Objects::nonNull)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(Collectors.toMap(Dossier::getId, Function.identity()));
        List<TaskLine> tasks =
                due.stream()
                        .map(
                                t -> {
                                    Dossier d =
                                            t.getDossierId() == null
                                                    ? null
                                                    : known.get(t.getDossierId());
                                    return new TaskLine(
                                            t.getId(),
                                            t.getTitle(),
                                            t.getDueDate(),
                                            t.getDueDate().isBefore(now),
                                            d == null ? null : d.getId(),
                                            d == null ? null : d.getLeadName());
                                })
                        .toList();
        // Un client déjà cité plus haut n'est pas répété parmi les silencieux.
        Set<Long> cited =
                java.util.stream.Stream.concat(
                                replies.items().stream()
                                        .filter(
                                                i ->
                                                        !BuyerInboxService.UPCOMING_VISIT.equals(
                                                                i.section()))
                                        .map(BuyerInboxItem::dossierId),
                                tasks.stream().map(TaskLine::dossierId).filter(Objects::nonNull))
                        .collect(Collectors.toSet());
        List<ClientLine> silent =
                queries
                        .silent(
                                org,
                                user,
                                OPEN,
                                DossierStatus.NEW,
                                CONTACT,
                                MessageDirection.OUTBOUND,
                                AppointmentStatus.PLANNED,
                                TODO,
                                now.minusDays(SILENT_DAYS),
                                now,
                                MAX)
                        .stream()
                        .filter(d -> !cited.contains(d.getId()))
                        .map(d -> client(d, d.getUpdatedAt()))
                        .toList();
        List<AppointmentLine> appointments =
                queries
                        .appointments(
                                org,
                                user,
                                AppointmentStatus.PLANNED,
                                now.minusHours(1),
                                now.plusDays(APPOINTMENT_DAYS),
                                MAX)
                        .stream()
                        // « Toute l'agence » ne montre pas l'agenda qu'on n'a pas le droit de lire.
                        .filter(a -> access.canManage(AgendaAccess.ownerOf(a)))
                        .map(
                                a ->
                                        new AppointmentLine(
                                                a.getId(),
                                                a.getDossier().getId(),
                                                a.getDossier().getLeadName(),
                                                a.getDossier().getLeadPhone(),
                                                a.getStartTime(),
                                                a.getLocation()))
                        .toList();

        Map<String, Integer> counts = new LinkedHashMap<>(replies.counts());
        counts.put("UNANSWERED", unanswered.size());
        counts.put("TASK", tasks.size());
        counts.put("SILENT", silent.size());
        counts.put("APPOINTMENT", appointments.size());
        return new DayList(replies.items(), counts, unanswered, tasks, silent, appointments);
    }

    /** Clients de l'agence sans nouvelles depuis {@value #SILENT_DAYS} jours, sans suite prévue. */
    @Transactional(readOnly = true)
    public List<Dossier> silentClients(String org, LocalDateTime now, int max) {
        return queries.silent(
                org,
                "",
                OPEN,
                DossierStatus.NEW,
                CONTACT,
                MessageDirection.OUTBOUND,
                AppointmentStatus.PLANNED,
                TODO,
                now.minusDays(SILENT_DAYS),
                now,
                PageRequest.of(0, max));
    }

    private static ClientLine client(Dossier d, LocalDateTime since) {
        return new ClientLine(
                d.getId(),
                d.getLeadName(),
                d.getLeadPhone(),
                d.getLeadSource(),
                since,
                d.getAssignedTo() == null);
    }
}
