package com.example.backend.meetings;

import com.example.backend.agenda.AgendaAccess;
import com.example.backend.agenda.AgendaConflicts;
import com.example.backend.dto.AppointmentResponse;
import com.example.backend.service.AppointmentService;
import com.example.backend.service.NotificationService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Absences des membres : chacun les siennes, la direction celles dont elle gère l'agenda. */
@Service
public class AbsenceService {

    static final int MAX_DAYS = 60;
    static final int MONTHS_AHEAD = 12;
    private static final int MAX_READ_DAYS = 400;

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);

    /** {@code reason} est absent pour qui n'a pas le droit de le lire : l'écran dit « Absent ». */
    public record AbsenceView(
            Long id,
            String userId,
            String userName,
            LocalDate startDate,
            LocalDate endDate,
            @JsonInclude(JsonInclude.Include.NON_NULL) AbsenceReason reason,
            boolean canRemove) {}

    /**
     * Déjà prévu pendant l'absence : à déplacer par la personne, Atlas n'annule rien. Une réunion
     * que le lecteur n'ouvre pas arrive sans numéro ni titre (D-MTG-09).
     */
    public record Affected(Long id, LocalDateTime start, String title) {}

    public record AbsenceCreated(
            AbsenceView absence, List<Affected> appointments, List<Affected> meetings) {}

    /** Le motif arrive en texte : une valeur inconnue répond notre message. */
    public record AbsenceRequest(
            String userId, LocalDate startDate, LocalDate endDate, String reason) {}

    private final MemberAbsenceRepository absences;
    private final MeetingParticipantRepository participants;
    private final AppointmentService appointments;
    private final AgendaAccess access;
    private final AgendaConflicts conflicts;
    private final NotificationService notifications;
    private final MeetingAccess meetings;

    public AbsenceService(
            MemberAbsenceRepository absences,
            MeetingParticipantRepository participants,
            AppointmentService appointments,
            AgendaAccess access,
            AgendaConflicts conflicts,
            NotificationService notifications,
            MeetingAccess meetings) {
        this.absences = absences;
        this.participants = participants;
        this.appointments = appointments;
        this.access = access;
        this.conflicts = conflicts;
        this.notifications = notifications;
        this.meetings = meetings;
    }

    @Transactional(readOnly = true)
    public List<AbsenceView> between(LocalDate from, LocalDate to) {
        if (to.isBefore(from) || to.isAfter(from.plusDays(MAX_READ_DAYS))) {
            throw refused(HttpStatus.BAD_REQUEST, "ABSENCE_DATES: période trop longue.");
        }
        return absences.between(TenantContext.getOrgId(), from, to).stream()
                .map(this::view)
                .toList();
    }

    @Transactional
    public AbsenceCreated create(AbsenceRequest in) {
        String org = TenantContext.getOrgId();
        String me = CurrentUser.id().orElseThrow();
        String member = in.userId() == null || in.userId().isBlank() ? me : in.userId();
        access.requirePlanFor(member);
        AbsenceReason reason = reason(in.reason());
        checkDates(in.startDate(), in.endDate(), LocalDate.now());

        conflicts.lock(org);
        if (!absences.covering(org, List.of(member), in.startDate(), in.endDate()).isEmpty()) {
            throw refused(
                    HttpStatus.CONFLICT,
                    "ABSENCE_OVERLAP: une absence est déjà déclarée sur ces jours.");
        }
        MemberAbsence a = new MemberAbsence();
        a.setOrgId(org);
        a.setUserId(member);
        a.setStartDate(in.startDate());
        a.setEndDate(in.endDate());
        a.setReason(reason);
        absences.saveAndFlush(a);

        if (!member.equals(me)) {
            notifications.createInAppNotification(
                    org,
                    null,
                    member,
                    "Absence déclarée pour vous",
                    CurrentUser.displayName().orElse("La direction")
                            + " a déclaré votre absence "
                            + period(a)
                            + ".",
                    "/pro/reunions?onglet=absences");
        }
        LocalDateTime from = a.getStartDate().atStartOfDay();
        LocalDateTime to = a.getEndDate().plusDays(1).atStartOfDay();
        List<Meeting> met = participants.expected(org, member, from, to);
        Map<Long, String> titles =
                meetings.titles(org, met.stream().map(Meeting::getId).collect(Collectors.toSet()));
        return new AbsenceCreated(
                view(a),
                appointmentsOf(org, member, from, to),
                met.stream()
                        .map(
                                m ->
                                        new Affected(
                                                titles.containsKey(m.getId()) ? m.getId() : null,
                                                m.getStartTime(),
                                                titles.get(m.getId())))
                        .toList());
    }

    /** Tous, même sur un dossier que le lecteur n'ouvre pas : le nom du client manque alors. */
    private List<Affected> appointmentsOf(
            String org, String member, LocalDateTime from, LocalDateTime to) {
        Map<Long, AppointmentResponse> readable =
                appointments.readable(from, to).stream()
                        .collect(Collectors.toMap(AppointmentResponse::getId, r -> r));
        return conflicts.appointments(org, from, to).stream()
                .filter(b -> member.equals(b.owner()) && b.end().isAfter(LocalDateTime.now()))
                .map(b -> new Affected(b.appointmentId(), b.start(), client(readable, b)))
                .toList();
    }

    private static String client(
            Map<Long, AppointmentResponse> readable, AgendaConflicts.Busy appointment) {
        AppointmentResponse r = readable.get(appointment.appointmentId());
        return r == null ? null : r.getLeadName();
    }

    @Transactional
    public void remove(Long id) {
        MemberAbsence a =
                absences.findByIdAndOrgId(id, TenantContext.getOrgId())
                        .orElseThrow(
                                () ->
                                        refused(
                                                HttpStatus.NOT_FOUND,
                                                "ABSENCE_NOT_FOUND: absence introuvable."));
        if (!access.canManage(a.getUserId())) {
            throw refused(
                    HttpStatus.FORBIDDEN,
                    "AGENDA_NOT_YOURS: seuls ce membre et la direction retirent cette absence.");
        }
        if (a.getEndDate().isBefore(LocalDate.now())) {
            throw refused(
                    HttpStatus.CONFLICT, "ABSENCE_PAST: une absence passée ne se retire plus.");
        }
        absences.delete(a);
    }

    private AbsenceView view(MemberAbsence a) {
        boolean manages = access.canManage(a.getUserId());
        return new AbsenceView(
                a.getId(),
                a.getUserId(),
                access.nameOf(a.getUserId()),
                a.getStartDate(),
                a.getEndDate(),
                manages ? a.getReason() : null,
                manages && !a.getEndDate().isBefore(LocalDate.now()));
    }

    private static AbsenceReason reason(String value) {
        for (AbsenceReason r : AbsenceReason.values()) {
            if (r.name().equals(value)) {
                return r;
            }
        }
        throw refused(
                HttpStatus.BAD_REQUEST, "ABSENCE_REASON: choisissez Congé, Formation ou Autre.");
    }

    private static void checkDates(LocalDate start, LocalDate end, LocalDate today) {
        if (start == null || end == null || end.isBefore(start)) {
            throw refused(HttpStatus.BAD_REQUEST, "ABSENCE_DATES: la fin doit suivre le début.");
        }
        if (end.isBefore(today)) {
            throw refused(HttpStatus.BAD_REQUEST, "ABSENCE_DATES: ces jours sont déjà passés.");
        }
        if (start.isAfter(today.plusMonths(MONTHS_AHEAD))) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "ABSENCE_DATES: une absence se déclare 12 mois à l'avance au plus.");
        }
        if (end.isAfter(start.plusDays(MAX_DAYS - 1L))) {
            throw refused(
                    HttpStatus.BAD_REQUEST, "ABSENCE_DATES: une absence dure 60 jours au plus.");
        }
    }

    private static String period(MemberAbsence a) {
        return a.getStartDate().equals(a.getEndDate())
                ? "le " + DAY.format(a.getStartDate())
                : "du " + DAY.format(a.getStartDate()) + " au " + DAY.format(a.getEndDate());
    }

    private static ResponseStatusException refused(HttpStatus status, String reason) {
        return new ResponseStatusException(status, reason);
    }
}
