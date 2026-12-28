package com.example.backend.meetings;

import com.example.backend.agenda.AgendaAccess;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Qui lit, modifie et note une réunion (SF-32 § 7). */
@Component
public class MeetingAccess {

    private final MeetingRepository meetings;
    private final MeetingParticipantRepository participants;
    private final VideoGateway video;
    private final AgendaAccess agenda;

    public MeetingAccess(
            MeetingRepository meetings,
            MeetingParticipantRepository participants,
            VideoGateway video,
            AgendaAccess agenda) {
        this.meetings = meetings;
        this.participants = participants;
        this.video = video;
        this.agenda = agenda;
    }

    /**
     * Un invité, ou qui gère l'agenda de l'hôte : un manager n'ouvre pas les réunions de
     * l'administrateur où il n'est pas invité (D-MTG-09).
     */
    public boolean readable(Meeting m) {
        return leads(m) || mine(m).isPresent();
    }

    /** Titres de celles que le membre connecté peut lire. */
    public Map<Long, String> titles(String org, Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String me = CurrentUser.id().orElse(null);
        Set<Long> invited =
                participants.findByMeetingIdIn(ids).stream()
                        .filter(p -> p.getUserId().equals(me))
                        .map(MeetingParticipant::getMeetingId)
                        .collect(Collectors.toSet());
        return meetings.findByOrgIdAndIdIn(org, ids).stream()
                .filter(m -> invited.contains(m.getId()) || leads(m))
                .collect(Collectors.toMap(Meeting::getId, Meeting::getTitle));
    }

    public boolean canEdit(Meeting m) {
        return open(m) && leads(m);
    }

    /** Un participant présent pendant la réunion ; l'hôte et la direction jusqu'après la fin. */
    public boolean canNote(Meeting m) {
        if (leads(m)) {
            return m.getStatus() != MeetingStatus.CANCELLED;
        }
        return m.getStatus() == MeetingStatus.LIVE
                && mine(m).filter(p -> p.getJoinedAt() != null && p.getLeftAt() == null)
                        .isPresent();
    }

    /** La salle ouvre 10 minutes avant, pour les invités seulement. */
    boolean canEnter(Meeting m, boolean invited) {
        return invited
                && open(m)
                && video.ready()
                && !LocalDateTime.now()
                        .isBefore(m.getStartTime().minusMinutes(MeetingRules.OPENS_MINUTES_BEFORE));
    }

    public Meeting requireReadable(Long id) {
        return requireReadable(() -> meetings.findByIdAndOrgId(id, TenantContext.getOrgId()));
    }

    /** Réservée à cette transaction, sans autre droit que la lecture. */
    Meeting lockReadable(Long id) {
        return requireReadable(() -> meetings.lock(id, TenantContext.getOrgId()));
    }

    /** Hôte ou direction, réunion ni terminée ni annulée ; réservée à cette transaction. */
    public Meeting requireEdit(Long id) {
        Meeting m = lockReadable(id);
        if (!leads(m)) {
            throw MeetingRules.refused(
                    HttpStatus.FORBIDDEN,
                    AccessPolicy.isManagerOrAdmin()
                            ? "MEETING_NOT_HOST: seul l'administrateur modifie cette réunion."
                            : "MEETING_NOT_HOST: seuls l'hôte et la direction modifient cette"
                                    + " réunion.");
        }
        requireOpen(m);
        return m;
    }

    /** Qui peut noter ({@link #canNote}) ; réservée à cette transaction. */
    Meeting requireNote(Long id) {
        Meeting m = lockReadable(id);
        requireNotCancelled(m);
        if (!canNote(m)) {
            throw MeetingRules.refused(
                    HttpStatus.FORBIDDEN,
                    "MEETING_NOTE: seuls l'hôte et la direction complètent ce compte rendu.");
        }
        return m;
    }

    /** L'hôte ou la direction, même après la fin ; réservée à cette transaction. */
    Meeting requireReport(Long id) {
        Meeting m = lockReadable(id);
        requireNotCancelled(m);
        if (!leads(m)) {
            throw MeetingRules.refused(
                    HttpStatus.FORBIDDEN,
                    "MEETING_NOT_HOST: seuls l'hôte et la direction ajoutent les actions aux"
                            + " tâches.");
        }
        return m;
    }

    private static void requireNotCancelled(Meeting m) {
        if (m.getStatus() == MeetingStatus.CANCELLED) {
            requireOpen(m);
        }
    }

    static void requireOpen(Meeting m) {
        if (!open(m)) {
            throw MeetingRules.refused(
                    HttpStatus.CONFLICT,
                    m.getStatus() == MeetingStatus.CANCELLED
                            ? "MEETING_CLOSED: cette réunion est annulée."
                            : "MEETING_CLOSED: cette réunion est terminée.");
        }
    }

    private Meeting requireReadable(Supplier<Optional<Meeting>> read) {
        return read.get().filter(this::readable).orElseThrow(MeetingAccess::notFound);
    }

    private static ResponseStatusException notFound() {
        return MeetingRules.refused(
                HttpStatus.NOT_FOUND, "MEETING_NOT_FOUND: réunion introuvable.");
    }

    private Optional<MeetingParticipant> mine(Meeting m) {
        return CurrentUser.id().flatMap(me -> participants.findByMeetingIdAndUserId(m.getId(), me));
    }

    private boolean leads(Meeting m) {
        return agenda.canManage(m.getHostId());
    }

    private static boolean open(Meeting m) {
        return m.getStatus() == MeetingStatus.PLANNED || m.getStatus() == MeetingStatus.LIVE;
    }
}
