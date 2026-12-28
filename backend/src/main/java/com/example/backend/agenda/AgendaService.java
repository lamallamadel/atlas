package com.example.backend.agenda;

import com.example.backend.dto.AppointmentResponse;
import com.example.backend.service.AppointmentService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** L'agenda de l'agence tel que le membre connecté a le droit de le lire. */
@Service
public class AgendaService {

    static final int MAX_DAYS = 62;

    public static final String APPOINTMENT = "APPOINTMENT";
    public static final String PERSONAL = "PERSONAL";
    public static final String BUSY = "BUSY";

    /**
     * Une ligne d'agenda. {@code BUSY} ne porte que l'heure et le membre : ni client, ni lieu, ni
     * titre, ni identifiant.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Entry(
            String kind,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String userId,
            String userName,
            Long blockId,
            String title,
            AppointmentResponse appointment) {}

    public record BlockRequest(String title, LocalDateTime startTime, LocalDateTime endTime) {}

    private final AppointmentService appointments;
    private final AgendaBlockRepository blocks;
    private final AgendaConflicts conflicts;
    private final AgendaAccess access;

    public AgendaService(
            AppointmentService appointments,
            AgendaBlockRepository blocks,
            AgendaConflicts conflicts,
            AgendaAccess access) {
        this.appointments = appointments;
        this.blocks = blocks;
        this.conflicts = conflicts;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<Entry> between(LocalDateTime from, LocalDateTime to) {
        if (!to.isAfter(from) || to.isAfter(from.plusDays(MAX_DAYS))) {
            throw AgendaRules.refused(
                    HttpStatus.BAD_REQUEST, "AGENDA_PERIOD: 62 jours au plus, du début à la fin.");
        }
        String org = TenantContext.getOrgId();
        String me = me();
        List<Entry> out = new ArrayList<>();
        Set<Long> shown = new HashSet<>();
        for (AppointmentResponse a : appointments.readable(from, to)) {
            shown.add(a.getId());
            out.add(
                    new Entry(
                            APPOINTMENT,
                            a.getStartTime(),
                            a.getEndTime(),
                            a.getOwnerId(),
                            access.nameOf(a.getOwnerId()),
                            null,
                            null,
                            a));
        }
        for (AgendaConflicts.Busy b : conflicts.appointments(org, from, to)) {
            if (!shown.contains(b.appointmentId())) {
                out.add(busy(b.owner(), b.start(), b.end()));
            }
        }
        for (AgendaBlock b : blocks.between(org, from, to)) {
            out.add(
                    b.getUserId().equals(me)
                            ? personal(b)
                            : busy(b.getUserId(), b.getStartTime(), b.getEndTime()));
        }
        out.sort(Comparator.comparing(Entry::startTime));
        return out;
    }

    @Transactional
    public Entry create(BlockRequest in) {
        AgendaBlock b = new AgendaBlock();
        b.setOrgId(TenantContext.getOrgId());
        b.setUserId(me());
        b.setCreatedAt(LocalDateTime.now());
        return write(b, in);
    }

    @Transactional
    public Entry update(Long id, BlockRequest in) {
        return write(mine(id), in);
    }

    @Transactional
    public void delete(Long id) {
        blocks.delete(mine(id));
    }

    private Entry write(AgendaBlock b, BlockRequest in) {
        String title = in.title() == null ? "" : in.title().strip();
        if (title.isEmpty() || title.length() > 120) {
            throw AgendaRules.refused(
                    HttpStatus.BAD_REQUEST,
                    "AGENDA_TITLE: donnez un titre de 120 caractères au plus.");
        }
        AgendaRules.checkBlock(in.startTime(), in.endTime(), LocalDateTime.now());
        conflicts.lock(b.getOrgId());
        conflicts.requireMemberFree(
                b.getOrgId(), b.getUserId(), in.startTime(), in.endTime(), null, b.getId());
        b.setTitle(title);
        b.setStartTime(in.startTime());
        b.setEndTime(in.endTime());
        b.setUpdatedAt(LocalDateTime.now());
        return personal(blocks.saveAndFlush(b));
    }

    private AgendaBlock mine(Long id) {
        return blocks.findByIdAndOrgIdAndUserId(id, TenantContext.getOrgId(), me())
                .orElseThrow(
                        () ->
                                AgendaRules.refused(
                                        HttpStatus.NOT_FOUND,
                                        "AGENDA_BLOCK_NOT_FOUND: créneau introuvable."));
    }

    private Entry personal(AgendaBlock b) {
        return new Entry(
                PERSONAL,
                b.getStartTime(),
                b.getEndTime(),
                b.getUserId(),
                access.nameOf(b.getUserId()),
                b.getId(),
                b.getTitle(),
                null);
    }

    private Entry busy(String owner, LocalDateTime start, LocalDateTime end) {
        return new Entry(BUSY, start, end, owner, access.nameOf(owner), null, null, null);
    }

    private static String me() {
        return CurrentUser.id()
                .orElseThrow(
                        () ->
                                AgendaRules.refused(
                                        HttpStatus.FORBIDDEN, "AGENDA_NOT_YOURS: accès refusé."));
    }
}
