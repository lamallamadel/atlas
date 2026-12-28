package com.example.backend.meetings;

import com.example.backend.meetings.video.LiveKitClient;
import com.example.backend.meetings.video.LiveKitSettings;
import com.example.backend.meetings.video.LiveKitTokens;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Salle d'une réunion (SF-32, UC-MTG3 et 4) : entrée, micro coupé, et présences tirées des messages
 * de LiveKit. Aucun appel au serveur de visio ne se fait pendant une transaction.
 */
@Service
public class MeetingRoomService {

    private static final Logger log = LoggerFactory.getLogger(MeetingRoomService.class);

    /** Salle vide depuis ce temps : la réunion est finie. */
    private static final int EMPTY_MINUTES = 10;

    /** Panne de visio : on laisse ce temps après l'heure de fin avant de clore. */
    private static final int OUTAGE_MINUTES = 60;

    public record RoomPerson(Long id, String name) {}

    /** {@code participants} : les noms à montrer, jamais ceux que déclare un navigateur. */
    public record RoomAccess(String url, String token, List<RoomPerson> participants) {}

    private final MeetingRepository meetings;
    private final MeetingParticipantRepository participants;
    private final MeetingAccess access;
    private final MeetingService service;
    private final VideoGateway video;
    private final LiveKitTokens tokens;
    private final LiveKitSettings settings;
    private final TransactionTemplate tx;

    /** Salles de réunions en cours absentes du serveur, et depuis quand. */
    private final Map<String, LocalDateTime> missing = new ConcurrentHashMap<>();

    public MeetingRoomService(
            MeetingRepository meetings,
            MeetingParticipantRepository participants,
            MeetingAccess access,
            MeetingService service,
            VideoGateway video,
            LiveKitTokens tokens,
            LiveKitSettings settings,
            PlatformTransactionManager transactions) {
        this.meetings = meetings;
        this.participants = participants;
        this.access = access;
        this.service = service;
        this.video = video;
        this.tokens = tokens;
        this.settings = settings;
        this.tx = new TransactionTemplate(transactions);
    }

    /** Ouvre la salle, puis donne au membre connecté un accès personnel de 5 minutes. */
    public RoomAccess open(Long id) {
        String room = tx.execute(s -> access.requireEnter(id).getRoomKey());
        orUnavailable(() -> video.createRoom(room));
        return tx.execute(
                s -> {
                    // Relue : terminée, ou invitation retirée, pendant l'ouverture de la salle.
                    Meeting m = access.requireEnter(id);
                    MeetingParticipant mine = access.mine(m).orElseThrow(MeetingAccess::notInvited);
                    mine.setReply(MeetingReply.ACCEPTED);
                    return new RoomAccess(
                            settings.url(),
                            tokens.participant(room, mine.getId()),
                            participants.findByMeetingIdOrderById(id).stream()
                                    .map(
                                            p ->
                                                    new RoomPerson(
                                                            p.getId(), service.name(p.getUserId())))
                                    .toList());
                });
    }

    /** Coupe le micro d'un participant ; sans effet s'il n'est pas dans la salle. */
    public void mute(Long id, Long participantId) {
        String room =
                tx.execute(
                        s -> {
                            Meeting m = access.requireEdit(id);
                            participants
                                    .findById(participantId)
                                    .filter(p -> p.getMeetingId().equals(id))
                                    .orElseThrow(
                                            () ->
                                                    MeetingRules.refused(
                                                            HttpStatus.NOT_FOUND,
                                                            "MEETING_PARTICIPANT: participant"
                                                                    + " introuvable."));
                            return m.getRoomKey();
                        });
        orUnavailable(() -> video.muteMicrophone(room, participantId));
    }

    // ------------------------------------------------------------------ ce que dit LiveKit

    /**
     * Message signé de LiveKit. L'ordre d'arrivée n'est pas garanti et un message peut venir deux
     * fois : une sortie ou une fin de salle est vérifiée auprès du serveur avant d'être crue.
     */
    public void received(String event, String roomKey, String identity, LocalDateTime at) {
        Optional<MeetingRepository.Room> found = meetings.rooms(Set.of(roomKey)).stream().findAny();
        if (found.isEmpty()) {
            return;
        }
        MeetingRepository.Room room = found.get();
        Optional<Long> who = LiveKitClient.participantId(identity);
        switch (event) {
            case "participant_joined" -> who.ifPresent(p -> entered(room, p, at));
            case "participant_left" ->
                    who.filter(p -> !inside(roomKey, p)).ifPresent(p -> left(room, p, at));
            case "room_finished" -> {
                if (!stillOpen(roomKey)) {
                    finish(room, LocalDateTime.now());
                }
            }
            default -> {
                // Pistes et autres messages : rien à noter.
            }
        }
    }

    /** Rattrape ce qu'un message perdu n'a pas dit ; ne touche pas aux salles inconnues. */
    public void sweep(LocalDateTime now) {
        if (!video.ready()) {
            endOverdue(now);
            return;
        }
        Set<String> open;
        try {
            open = video.liveRooms();
        } catch (VideoUnavailableException e) {
            log.warn("Salles non vérifiées : {}", e.getMessage());
            endOverdue(now.minusMinutes(OUTAGE_MINUTES));
            return;
        }
        if (!open.isEmpty()) {
            each(meetings.rooms(open), r -> check(r, now));
        }
        List<MeetingRepository.Room> live = meetings.liveRooms();
        Set<String> gone =
                live.stream()
                        .map(MeetingRepository.Room::roomKey)
                        .filter(k -> !open.contains(k))
                        .collect(Collectors.toCollection(HashSet::new));
        missing.keySet().retainAll(gone);
        each(
                live.stream().filter(r -> gone.contains(r.roomKey())).toList(),
                r -> {
                    LocalDateTime since = missing.computeIfAbsent(r.roomKey(), k -> now);
                    if (!since.plusMinutes(EMPTY_MINUTES).isAfter(now)) {
                        finish(r, now);
                    }
                });
    }

    /** Sans serveur pour dire que la salle est vide, une réunion finit d'après son heure. */
    private void endOverdue(LocalDateTime limit) {
        each(meetings.liveRooms(), r -> endIf(r, m -> !m.getEndTime().isAfter(limit)));
    }

    private void check(MeetingRepository.Room r, LocalDateTime now) {
        if (r.status() == MeetingStatus.ENDED || r.status() == MeetingStatus.CANCELLED) {
            video.deleteRoom(r.roomKey());
            return;
        }
        // Lus avant la salle : qui entre entre les deux lectures n'est pas pris pour un parti.
        Set<Long> present =
                participants.findByMeetingIdOrderById(r.id()).stream()
                        .filter(p -> p.getJoinedAt() != null && p.getLeftAt() == null)
                        .map(MeetingParticipant::getId)
                        .collect(Collectors.toSet());
        Set<Long> inside = video.people(r.roomKey());
        inside.stream().filter(p -> !present.contains(p)).forEach(p -> entered(r, p, now));
        present.stream().filter(p -> !inside.contains(p)).forEach(p -> left(r, p, now));
    }

    private void entered(MeetingRepository.Room room, Long participantId, LocalDateTime at) {
        boolean expected =
                change(
                        room,
                        participantId,
                        at,
                        (m, p) -> {
                            if (p.getJoinedAt() == null || at.isBefore(p.getJoinedAt())) {
                                p.setJoinedAt(at);
                            }
                            if (p.getLeftAt() != null && !at.isBefore(p.getLeftAt())) {
                                p.setLeftAt(null);
                            }
                            start(m, at);
                        });
        if (!expected) {
            // Retiré, ou réunion reportée, alors que son accès de 5 minutes marchait encore.
            try {
                video.removeParticipant(room.roomKey(), participantId);
            } catch (VideoUnavailableException e) {
                log.warn("Réunion {} : {}", room.id(), e.getMessage());
            }
        }
    }

    private void left(MeetingRepository.Room room, Long participantId, LocalDateTime at) {
        change(
                room,
                participantId,
                at,
                (m, p) -> {
                    if (p.getJoinedAt() == null) {
                        p.setJoinedAt(at);
                    }
                    if (p.getLeftAt() == null || at.isAfter(p.getLeftAt())) {
                        p.setLeftAt(at);
                    }
                    start(m, at);
                });
    }

    private interface Change {
        void apply(Meeting m, MeetingParticipant p);
    }

    /**
     * Faux : ce participant n'est pas, ou plus, de cette réunion, ou elle n'est pas encore ouverte.
     * Finie, elle ne change plus.
     */
    private boolean change(
            MeetingRepository.Room room, Long participantId, LocalDateTime at, Change change) {
        return Boolean.TRUE.equals(
                tx.execute(
                        s -> {
                            Optional<Meeting> m = access.lock(room.id(), room.orgId());
                            Optional<MeetingParticipant> p =
                                    participants
                                            .findById(participantId)
                                            .filter(x -> x.getMeetingId().equals(room.id()));
                            if (m.filter(x -> tooEarly(x, at)).isPresent()) {
                                return false;
                            }
                            if (m.isPresent() && p.isPresent() && MeetingAccess.open(m.get())) {
                                change.apply(m.get(), p.get());
                                participants.save(p.get());
                                meetings.save(m.get());
                            }
                            return p.isPresent();
                        }));
    }

    private static boolean tooEarly(Meeting m, LocalDateTime at) {
        return m.getStatus() == MeetingStatus.PLANNED
                && at.isBefore(MeetingRules.opening(m.getStartTime()));
    }

    private static void start(Meeting m, LocalDateTime at) {
        if (m.getStatus() == MeetingStatus.PLANNED) {
            m.setStatus(MeetingStatus.LIVE);
            m.setStartedAt(at);
        }
    }

    /**
     * La salle s'est vidée. Avant l'heure, ou dans les 10 premières minutes, d'autres peuvent
     * encore venir : {@link #sweep} finira la réunion si la salle ne rouvre pas.
     */
    private void finish(MeetingRepository.Room room, LocalDateTime now) {
        endIf(room, m -> !m.getStartTime().plusMinutes(EMPTY_MINUTES).isAfter(now));
    }

    private void endIf(MeetingRepository.Room room, Predicate<Meeting> over) {
        tx.executeWithoutResult(
                s ->
                        access.lock(room.id(), room.orgId())
                                .filter(m -> m.getStatus() == MeetingStatus.LIVE)
                                .filter(over)
                                .ifPresent(
                                        m -> {
                                            service.end(m);
                                            missing.remove(room.roomKey());
                                        }));
    }

    /** Sans réponse, on ne croit ni un départ ni une fin : {@link #sweep} les retrouvera. */
    private boolean inside(String roomKey, Long participantId) {
        try {
            return video.people(roomKey).contains(participantId);
        } catch (VideoUnavailableException e) {
            return true;
        }
    }

    private boolean stillOpen(String roomKey) {
        try {
            return video.liveRooms().contains(roomKey);
        } catch (VideoUnavailableException e) {
            return true;
        }
    }

    private static void each(
            List<MeetingRepository.Room> list, Consumer<MeetingRepository.Room> work) {
        for (MeetingRepository.Room r : list) {
            try {
                work.accept(r);
            } catch (RuntimeException e) {
                log.warn("Salle de la réunion {} non traitée : {}", r.id(), e.getMessage());
            }
        }
    }

    private static void orUnavailable(Runnable call) {
        try {
            call.run();
        } catch (VideoUnavailableException e) {
            log.warn("Visio indisponible : {}", e.getMessage());
            throw MeetingAccess.noVideo();
        }
    }
}
