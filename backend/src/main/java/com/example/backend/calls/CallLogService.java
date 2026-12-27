package com.example.backend.calls;

import com.example.backend.dto.TaskCreateRequest;
import com.example.backend.dto.TaskResponse;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.ActivityVisibility;
import com.example.backend.entity.enums.TaskPriority;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.TaskService;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.service.UserService;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Appels notés par l'agent sur un dossier. L'appel se passe sur son téléphone (lien {@code tel:} ou
 * WhatsApp) ; Atlas en garde l'issue, la durée et la note, comme activité {@code CALL_LOGGED} datée
 * de l'heure de l'appel. Elle compte comme premier contact (même sans réponse) pour les analyses,
 * les suggestions et le modèle. « À rappeler » crée une tâche pour l'agent.
 */
@Service
public class CallLogService {

    public enum Outcome {
        ANSWERED("Joint"),
        NO_ANSWER("Pas de réponse"),
        VOICEMAIL("Messagerie"),
        BUSY("Occupé"),
        WRONG_NUMBER("Mauvais numéro");

        final String label;

        Outcome(String label) {
            this.label = label;
        }
    }

    public enum Channel {
        PHONE,
        WHATSAPP
    }

    public enum Direction {
        OUTBOUND,
        INBOUND
    }

    /**
     * Un appel noté par l'agent. Heure de l'appel par défaut : maintenant.
     *
     * @param minutesAgo début de l'appel en minutes avant maintenant, quand l'agent n'a pas choisi
     *     d'heure ({@code calledAt} vide) : ne dépend pas du fuseau de son appareil
     */
    public record CallRequest(
            String outcome,
            String direction,
            String channel,
            Integer durationMinutes,
            String note,
            LocalDateTime calledAt,
            LocalDateTime callbackAt,
            Integer minutesAgo) {

        public CallRequest(
                String outcome,
                String direction,
                String channel,
                Integer durationMinutes,
                String note,
                LocalDateTime calledAt,
                LocalDateTime callbackAt) {
            this(outcome, direction, channel, durationMinutes, note, calledAt, callbackAt, null);
        }
    }

    public record CallView(
            Long id,
            LocalDateTime calledAt,
            String outcome,
            String outcomeLabel,
            String direction,
            String channel,
            Integer durationMinutes,
            String note,
            String by,
            LocalDateTime callbackAt,
            Long taskId) {}

    static final int MAX_DURATION_MINUTES = 600;
    static final int MAX_BACKDATE_DAYS = 7;
    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("d MMM 'à' HH'h'mm", Locale.FRENCH);

    private final DossierRepository dossiers;
    private final ActivityRepository activities;
    private final TaskService tasks;
    private final UserService users;
    private final TeamDirectoryService team;

    public CallLogService(
            DossierRepository dossiers,
            ActivityRepository activities,
            TaskService tasks,
            UserService users,
            TeamDirectoryService team,
            com.example.backend.workflow.DossierProgress progress) {
        this.dossiers = dossiers;
        this.activities = activities;
        this.tasks = tasks;
        this.users = users;
        this.team = team;
        this.progress = progress;
    }

    private final com.example.backend.workflow.DossierProgress progress;

    @Transactional
    public CallView log(Long dossierId, CallRequest in) {
        return log(dossierId, in, LocalDateTime.now());
    }

    /** Appel noté par Atlas pour un agent (appel passé par la téléphonie de l'agence). */
    @Transactional
    public CallView logFor(Long dossierId, CallRequest in, String author) {
        return log(dossierId, in, LocalDateTime.now(), author);
    }

    CallView log(Long dossierId, CallRequest in, LocalDateTime now) {
        return log(dossierId, in, now, null);
    }

    private CallView log(Long dossierId, CallRequest in, LocalDateTime now, String author) {
        Dossier dossier = dossier(dossierId);
        Outcome outcome = parse(Outcome.class, in == null ? null : in.outcome(), null, "OUTCOME");
        Direction direction =
                parse(Direction.class, in.direction(), Direction.OUTBOUND, "DIRECTION");
        Channel channel = parse(Channel.class, in.channel(), Channel.PHONE, "CHANNEL");
        Integer duration = in.durationMinutes();
        if (duration != null && (duration < 0 || duration > MAX_DURATION_MINUTES)) {
            throw bad("INVALID_DURATION", "durée entre 0 et " + MAX_DURATION_MINUTES + " minutes.");
        }
        if (outcome != Outcome.ANSWERED) {
            duration = null;
        }
        LocalDateTime calledAt =
                in.calledAt() != null
                        ? in.calledAt().truncatedTo(ChronoUnit.MINUTES)
                        : in.minutesAgo() != null ? now.minusMinutes(in.minutesAgo()) : now;
        if (calledAt.isAfter(now.plusMinutes(1))) {
            throw bad("INVALID_TIME", "l'appel ne peut pas être dans le futur.");
        }
        if (calledAt.isBefore(now.minusDays(MAX_BACKDATE_DAYS))) {
            throw bad("INVALID_TIME", "un appel se note dans les 7 jours.");
        }
        if (dossier.getCreatedAt() != null && !calledAt.isAfter(dossier.getCreatedAt())) {
            // Pas d'appel avant l'arrivée du dossier ; la seconde suivante évite qu'un arrondi de
            // la base place l'appel juste avant.
            calledAt = dossier.getCreatedAt().truncatedTo(ChronoUnit.SECONDS).plusSeconds(1);
        }
        LocalDateTime callback = in.callbackAt();
        if (callback != null && !callback.isAfter(now)) {
            throw bad("INVALID_CALLBACK", "le rappel doit être dans le futur.");
        }
        String note = in.note() == null || in.note().isBlank() ? null : in.note().trim();
        if (note != null && note.length() > 2000) {
            throw bad("NOTE_TOO_LONG", "2 000 caractères au plus.");
        }

        Long taskId = null;
        if (callback != null) {
            TaskCreateRequest task = new TaskCreateRequest();
            task.setDossierId(dossierId);
            task.setAssignedTo(currentUser());
            task.setTitle("Rappeler " + leadName(dossier));
            task.setDescription(
                    "Rappel prévu après l'appel du "
                            + calledAt.format(WHEN)
                            + (note != null ? " : " + note : "."));
            task.setDueDate(callback);
            task.setPriority(TaskPriority.MEDIUM);
            task.setStatus(TaskStatus.TODO);
            TaskResponse created = tasks.create(task);
            taskId = created.getId();
        }

        Map<String, Object> meta = new HashMap<>();
        meta.put("outcome", outcome.name());
        meta.put("direction", direction.name());
        meta.put("channel", channel.name());
        meta.put("calledAt", calledAt.toString());
        if (duration != null) {
            meta.put("durationMinutes", duration);
        }
        if (callback != null) {
            meta.put("callbackAt", callback.toString());
        }
        if (taskId != null) {
            meta.put("taskId", taskId);
        }
        if (note != null) {
            meta.put("note", note);
        }

        ActivityEntity a = new ActivityEntity();
        a.setOrgId(dossier.getOrgId());
        a.setDossier(dossier);
        a.setType(ActivityType.CALL_LOGGED);
        a.setVisibility(ActivityVisibility.INTERNAL);
        a.setContent(summary(outcome, direction, channel, duration, note));
        a.setMetadata(meta);
        a.setCreatedAt(calledAt);
        a.setUpdatedAt(now);
        if (author != null) {
            a.setCreatedBy(author);
        }
        ActivityEntity saved = activities.save(a);
        if (author != null) {
            saved.setCreatedBy(author);
        } else if (saved.getCreatedBy() == null) {
            saved.setCreatedBy(currentUser());
        }
        if (outcome == Outcome.ANSWERED) {
            progress.contacted(dossier);
        }
        return view(saved);
    }

    @Transactional(readOnly = true)
    public List<CallView> forDossier(Long dossierId) {
        dossier(dossierId);
        return activities
                .findByDossierIdAndTypeOrderByCreatedAtDesc(dossierId, ActivityType.CALL_LOGGED)
                .stream()
                .map(this::view)
                .toList();
    }

    /** « Appel sortant (WhatsApp) : joint, 6 min. Intéressé par le T3. » */
    static String summary(
            Outcome outcome, Direction direction, Channel channel, Integer duration, String note) {
        StringBuilder sb =
                new StringBuilder(direction == Direction.INBOUND ? "Appel reçu" : "Appel sortant");
        if (channel == Channel.WHATSAPP) {
            sb.append(" (WhatsApp)");
        }
        sb.append("\u00a0: ").append(outcome.label.toLowerCase(Locale.FRENCH));
        if (duration != null) {
            sb.append(", ").append(duration).append("\u00a0min");
        }
        sb.append('.');
        if (note != null) {
            sb.append(' ').append(note);
        }
        return sb.toString();
    }

    private CallView view(ActivityEntity a) {
        Map<String, Object> m = a.getMetadata() == null ? Map.of() : a.getMetadata();
        Outcome outcome = safe(Outcome.class, m.get("outcome"), Outcome.ANSWERED);
        return new CallView(
                a.getId(),
                a.getCreatedAt(),
                outcome.name(),
                outcome.label,
                String.valueOf(m.getOrDefault("direction", Direction.OUTBOUND.name())),
                String.valueOf(m.getOrDefault("channel", Channel.PHONE.name())),
                m.get("durationMinutes") instanceof Number n ? n.intValue() : null,
                m.get("note") == null ? null : String.valueOf(m.get("note")),
                author(a),
                m.get("callbackAt") == null
                        ? null
                        : LocalDateTime.parse(String.valueOf(m.get("callbackAt"))),
                m.get("taskId") instanceof Number n ? n.longValue() : null);
    }

    /** Qui a noté l'appel : annuaire, sinon équipe de l'agence ; rien plutôt qu'un faux nom. */
    private String author(ActivityEntity a) {
        String id = a.getCreatedBy();
        if (id == null || id.isBlank() || "system".equals(id)) {
            return null;
        }
        String name = users.getUserDisplayName(id);
        if (name != null && !name.isBlank() && !UserService.UNKNOWN_USER.equals(name)) {
            return name;
        }
        return team.team(a.getOrgId()).find(id).map(m -> m.name()).orElse(null);
    }

    private Dossier dossier(Long id) {
        String orgId = TenantContext.getOrgId();
        return dossiers.findById(id)
                .filter(d -> orgId != null && orgId.equals(d.getOrgId()))
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Dossier introuvable"));
    }

    private static String leadName(Dossier d) {
        return d.getLeadName() == null || d.getLeadName().isBlank()
                ? "le client"
                : d.getLeadName().trim();
    }

    private static <E extends Enum<E>> E parse(
            Class<E> type, String value, E fallback, String field) {
        if (value == null || value.isBlank()) {
            if (fallback == null) {
                throw bad("INVALID_" + field, "indiquez l'issue de l'appel.");
            }
            return fallback;
        }
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw bad("INVALID_" + field, "valeur inconnue : " + value);
        }
    }

    private static <E extends Enum<E>> E safe(Class<E> type, Object value, E fallback) {
        try {
            return value == null ? fallback : Enum.valueOf(type, String.valueOf(value));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private static ResponseStatusException bad(String code, String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, code + ": " + message);
    }

    private static String currentUser() {
        String user = TenantContext.getUserId();
        if (user != null) {
            return user;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }
}
