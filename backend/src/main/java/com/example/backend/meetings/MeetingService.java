package com.example.backend.meetings;

import com.example.backend.agenda.AgendaAccess;
import com.example.backend.agenda.AgendaConflicts;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.persistence.EntityManager;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cycle de vie des réunions d'équipe (SF-32, UC-MTG2). */
@Service
public class MeetingService {

    static final int MAX_PAGE = 50;
    private static final int CODE_TRIES = 10;
    private static final String CODE_LETTERS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final Set<MeetingStatus> OPEN =
            Set.of(MeetingStatus.PLANNED, MeetingStatus.LIVE);
    private static final Set<MeetingStatus> CLOSED =
            Set.of(MeetingStatus.ENDED, MeetingStatus.CANCELLED);

    /**
     * {@code participants} : identifiants des membres ; l'hôte est ajouté d'office. {@code weeks} :
     * nombre de semaines, nul pour une seule réunion ; sans effet quand on modifie, chaque
     * occurrence se modifie seule.
     */
    public record MeetingRequest(
            String title,
            LocalDateTime startTime,
            LocalDateTime endTime,
            List<String> participants,
            List<AgendaLine> agenda,
            String linkedKind,
            Long linkedId,
            Integer weeks) {}

    /** Un point sans numéro est nouveau ; un point gardé reste traité ou non. */
    public record AgendaLine(Long id, String title) {}

    public record MeetingSummary(
            Long id,
            String title,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String status,
            String hostId,
            String hostName,
            int participantCount,
            String myReply,
            boolean canEdit,
            boolean canEnter,
            boolean weekly) {}

    public record MeetingPage(
            List<MeetingSummary> content,
            int page,
            int totalPages,
            long totalElements,
            boolean videoReady) {}

    public record ParticipantView(
            Long id, String userId, String name, String reply, String attendance) {}

    public record AgendaItemView(Long id, String title, boolean done) {}

    public record DecisionView(Long id, String text) {}

    public record ActionView(
            Long id,
            String title,
            String assigneeId,
            String assigneeName,
            LocalDate dueDate,
            boolean sent,
            Long taskId) {}

    /** {@code title} nul : hors des droits du lecteur. */
    public record LinkView(String kind, Long id, String title) {}

    public record MeetingView(
            MeetingSummary meeting,
            String joinCode,
            List<ParticipantView> participants,
            List<AgendaItemView> agenda,
            List<DecisionView> decisions,
            List<ActionView> actions,
            LinkView link,
            boolean canNote,
            boolean videoReady) {}

    /**
     * {@code FREE}, {@code BUSY} ou {@code ABSENT}, sans dire pourquoi. {@code later} : les semaines
     * suivantes où ce membre est pris, absent du JSON s'il n'y en a pas.
     */
    public record Availability(
            String userId,
            String state,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<TakenDay> later) {}

    public record TakenDay(LocalDate date, String state) {}

    private final MeetingRepository meetings;
    private final MeetingParticipantRepository participants;
    private final MeetingAgendaItemRepository agendaItems;
    private final MeetingDecisionRepository decisions;
    private final MeetingActionRepository actions;
    private final MemberAbsenceRepository absences;
    private final MeetingAccess access;
    private final MeetingLinks links;
    private final MeetingNotices notices;
    private final AgendaAccess team;
    private final AgendaConflicts conflicts;
    private final VideoGateway video;
    private final RoomCleanup cleanup;
    private final EntityManager em;

    private final SecureRandom random = new SecureRandom();

    /** Codes faux par membre, sur une heure à partir du premier. */
    private final Cache<String, AtomicInteger> wrongCodes =
            Caffeine.newBuilder().expireAfterWrite(Duration.ofHours(1)).maximumSize(10_000).build();

    public MeetingService(
            MeetingRepository meetings,
            MeetingParticipantRepository participants,
            MeetingAgendaItemRepository agendaItems,
            MeetingDecisionRepository decisions,
            MeetingActionRepository actions,
            MemberAbsenceRepository absences,
            MeetingAccess access,
            MeetingLinks links,
            MeetingNotices notices,
            AgendaAccess team,
            AgendaConflicts conflicts,
            VideoGateway video,
            RoomCleanup cleanup,
            EntityManager em) {
        this.meetings = meetings;
        this.participants = participants;
        this.agendaItems = agendaItems;
        this.decisions = decisions;
        this.actions = actions;
        this.absences = absences;
        this.access = access;
        this.links = links;
        this.notices = notices;
        this.team = team;
        this.conflicts = conflicts;
        this.video = video;
        this.cleanup = cleanup;
        this.em = em;
    }

    // ------------------------------------------------------------------ lire

    /** Ses invitations, et les réunions de ceux dont il gère l'agenda. */
    @Transactional(readOnly = true)
    public MeetingPage list(boolean past, int page, int size) {
        String org = TenantContext.getOrgId();
        Optional<Set<String>> hosts = team.readable(meetings.hosts(org));
        PageRequest asked =
                PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, MAX_PAGE)));
        Page<Meeting> found =
                past
                        ? meetings.past(
                                org, CLOSED, hosts.isEmpty(), hosts.orElse(Set.of()), me(), asked)
                        : meetings.upcoming(
                                org, OPEN, hosts.isEmpty(), hosts.orElse(Set.of()), me(), asked);
        Map<Long, List<MeetingParticipant>> guests =
                participants.findByMeetingIdIn(found.map(Meeting::getId).getContent()).stream()
                        .collect(Collectors.groupingBy(MeetingParticipant::getMeetingId));
        return new MeetingPage(
                found.getContent().stream()
                        .map(m -> summary(m, guests.getOrDefault(m.getId(), List.of())))
                        .toList(),
                found.getNumber(),
                found.getTotalPages(),
                found.getTotalElements(),
                video.ready());
    }

    @Transactional(readOnly = true)
    public MeetingView get(Long id) {
        return view(access.requireReadable(id));
    }

    @Transactional(readOnly = true)
    public List<Availability> availability(
            LocalDateTime start, LocalDateTime end, Long except, Integer weeks) {
        int times = MeetingRules.occurrences(weeks);
        if (!end.isAfter(start)) {
            throw MeetingRules.refused(
                    HttpStatus.BAD_REQUEST, "MEETING_DURATION: la fin doit suivre le début.");
        }
        String org = TenantContext.getOrgId();
        List<String> members = team.activeMembers();
        Map<String, String> first = taken(org, members, start, end, except);
        Map<String, List<TakenDay>> later = new HashMap<>();
        for (int week = 1; week < times; week++) {
            LocalDate day = start.plusWeeks(week).toLocalDate();
            taken(org, members, start.plusWeeks(week), end.plusWeeks(week), except)
                    .forEach(
                            (u, state) ->
                                    later.computeIfAbsent(u, k -> new ArrayList<>())
                                            .add(new TakenDay(day, state)));
        }
        return members.stream()
                .map(
                        u ->
                                new Availability(
                                        u,
                                        first.getOrDefault(u, "FREE"),
                                        later.getOrDefault(u, List.of())))
                .toList();
    }

    /** Membres pris sur ce créneau : {@code ABSENT}, sinon {@code BUSY}. */
    private Map<String, String> taken(
            String org,
            Collection<String> members,
            LocalDateTime start,
            LocalDateTime end,
            Long except) {
        Map<String, String> out = new HashMap<>();
        conflicts.busyMembers(org, start, end, except).forEach(u -> out.put(u, "BUSY"));
        absent(org, members, start.toLocalDate(), end.minusNanos(1).toLocalDate())
                .forEach(u -> out.put(u, "ABSENT"));
        return out;
    }

    // ------------------------------------------------------------------ planifier

    @Transactional
    public MeetingView create(MeetingRequest in) {
        LocalDateTime now = LocalDateTime.now();
        String title = MeetingRules.title(in.title());
        int times = MeetingRules.occurrences(in.weeks());
        MeetingRules.checkTime(in.startTime(), in.endTime(), now);
        for (int week = 1; week < times; week++) {
            MeetingRules.checkTime(
                    in.startTime().plusWeeks(week), in.endTime().plusWeeks(week), now);
        }
        Set<String> members = members(me(), in.participants(), Set.of());

        Meeting first = plan(in, title, 0, null, members, now);
        if (times == 1) {
            notices.invited(first, members);
            return view(first);
        }
        first.setSeriesId(first.getId());
        for (int week = 1; week < times; week++) {
            plan(in, title, week, first.getId(), members, now);
        }
        notices.invitedWeekly(first, members, times);
        return view(first);
    }

    private Meeting plan(
            MeetingRequest in,
            String title,
            int week,
            Long series,
            Set<String> members,
            LocalDateTime now) {
        Meeting m = open(title, in.startTime().plusWeeks(week), in.endTime().plusWeeks(week), now);
        m.setSeriesId(series);
        links.apply(m, in.linkedKind(), in.linkedId());
        meetings.saveAndFlush(m);
        invite(m, members);
        saveAgenda(m, in.agenda());
        return m;
    }

    /** Commence maintenant, avec toute l'équipe active. */
    @Transactional
    public MeetingView instant() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        List<String> active = team.activeMembers();
        if (active.size() > MeetingRules.MAX_PARTICIPANTS) {
            throw MeetingRules.refused(
                    HttpStatus.BAD_REQUEST,
                    "MEETING_TEAM_TOO_LARGE: votre équipe dépasse 30 personnes. Planifiez une"
                            + " réunion et choisissez vos invités.");
        }
        Set<String> members = members(me(), active, Set.of());
        Meeting m =
                open(
                        "Réunion instantanée",
                        now,
                        now.plusMinutes(MeetingRules.INSTANT_MINUTES),
                        now);
        meetings.saveAndFlush(m);
        invite(m, members);
        notices.startedNow(m, members);
        return view(m);
    }

    @Transactional
    public MeetingView update(Long id, MeetingRequest in) {
        Meeting m = access.requireEdit(id);
        LocalDateTime now = LocalDateTime.now();
        m.setTitle(MeetingRules.title(in.title()));
        boolean live = m.getStatus() == MeetingStatus.LIVE;
        boolean roomOpen = mayHaveRoom(m);
        // Commencée : changer la seule heure de fin prolonge la réunion, sans redemander à chacun.
        boolean extended =
                m.getStartTime().equals(in.startTime())
                        && !m.getEndTime().equals(in.endTime())
                        && (live || !m.getStartTime().isAfter(now));
        boolean moved =
                !extended
                        && !(m.getStartTime().equals(in.startTime())
                                && m.getEndTime().equals(in.endTime()));
        if (extended) {
            MeetingRules.checkNewEnd(m.getStartTime(), in.endTime(), now);
            m.setEndTime(in.endTime());
        }
        if (moved) {
            requireNotLive(m, "seule son heure de fin peut changer.");
            if (roomOpen) {
                cleanup.close(m);
            }
            MeetingRules.checkTime(in.startTime(), in.endTime(), now);
            m.setStartTime(in.startTime());
            m.setEndTime(in.endTime());
            m.setRemindedAt(alreadyTold(in.startTime(), now));
        }
        links.apply(m, in.linkedKind(), in.linkedId());

        List<MeetingParticipant> before = participants.findByMeetingIdOrderById(id);
        Set<String> known =
                before.stream().map(MeetingParticipant::getUserId).collect(Collectors.toSet());
        Set<String> wanted = members(m.getHostId(), in.participants(), known);
        List<MeetingParticipant> gone =
                before.stream().filter(p -> !wanted.contains(p.getUserId())).toList();
        List<MeetingParticipant> kept =
                before.stream().filter(p -> wanted.contains(p.getUserId())).toList();
        participants.deleteAll(gone);
        participants.flush();
        if (moved) {
            kept.stream()
                    .filter(p -> !p.getUserId().equals(m.getHostId()))
                    .forEach(p -> p.setReply(MeetingReply.PENDING));
        }
        List<String> added = wanted.stream().filter(u -> !known.contains(u)).toList();
        invite(m, added);
        saveAgenda(m, in.agenda());

        if (roomOpen) {
            cleanup.remove(m, gone);
        }
        notices.removed(m, userIds(gone));
        notices.invited(m, added);
        if (moved) {
            notices.moved(m, userIds(kept));
        }
        if (extended) {
            notices.newEnd(m, userIds(kept));
        }
        return view(m);
    }

    @Transactional
    public MeetingView cancel(Long id) {
        Meeting m = access.requireEdit(id);
        requireNotLive(m, "terminez-la au lieu de l'annuler.");
        if (mayHaveRoom(m)) {
            cleanup.close(m);
        }
        m.setStatus(MeetingStatus.CANCELLED);
        notices.cancelled(m, coming(m));
        return view(m);
    }

    @Transactional
    public MeetingView reply(Long id, String value, boolean confirmTaken) {
        Meeting m = access.lockReadable(id);
        MeetingAccess.requireOpen(m);
        MeetingParticipant mine =
                participants
                        .findByMeetingIdAndUserId(id, me())
                        .orElseThrow(MeetingAccess::notInvited);
        if (m.getHostId().equals(mine.getUserId())) {
            throw MeetingRules.refused(
                    HttpStatus.BAD_REQUEST,
                    "MEETING_REPLY: l'hôte ne décline pas, il annule la réunion.");
        }
        MeetingReply reply = reply(value);
        if (reply == mine.getReply()) {
            return view(m);
        }
        if (reply == MeetingReply.ACCEPTED && !confirmTaken) {
            requireOwnSlotFree(m, mine.getUserId());
        }
        boolean back = mine.getReply() == MeetingReply.DECLINED;
        mine.setReply(reply);
        if (reply == MeetingReply.DECLINED) {
            notices.declined(m, name(mine.getUserId()));
        } else if (back) {
            notices.back(m, name(mine.getUserId()));
        }
        return view(m);
    }

    /** Accepter reste possible, mais en le sachant. */
    private void requireOwnSlotFree(Meeting m, String member) {
        Map<String, String> taken =
                taken(
                        m.getOrgId(),
                        List.of(member),
                        m.getStartTime(),
                        m.getEndTime(),
                        m.getId());
        if (taken.containsKey(member)) {
            throw MeetingRules.refused(
                    HttpStatus.CONFLICT,
                    "ABSENT".equals(taken.get(member))
                            ? "MEETING_SLOT_TAKEN: vous avez une absence déclarée ce jour-là."
                            : "MEETING_SLOT_TAKEN: vous avez déjà un autre engagement à cette"
                                    + " heure.");
        }
    }

    /** Numéro de la réunion de ce code ; un non-invité lit la même réponse qu'un code faux. */
    @Transactional(readOnly = true)
    public Long join(String typed) {
        String org = TenantContext.getOrgId();
        String member = org + "|" + me();
        AtomicInteger wrong = wrongCodes.getIfPresent(member);
        if (wrong != null && wrong.get() >= CODE_TRIES) {
            throw MeetingRules.refused(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "MEETING_CODE_TRIES: trop de codes faux. Réessayez dans une heure.");
        }
        return meetings.joinable(org, normalized(typed), me())
                .orElseThrow(
                        () -> {
                            wrongCodes.get(member, k -> new AtomicInteger()).incrementAndGet();
                            return MeetingRules.refused(
                                    HttpStatus.NOT_FOUND,
                                    "MEETING_CODE_UNKNOWN: code inconnu. Vérifiez-le auprès de"
                                            + " l'hôte.");
                        });
    }

    // ------------------------------------------------------------------ finir, rappeler

    @Transactional
    public MeetingView end(Long id) {
        Meeting m = access.requireEdit(id);
        if (m.getStatus() == MeetingStatus.PLANNED
                && m.getStartTime().isAfter(LocalDateTime.now())) {
            throw MeetingRules.refused(
                    HttpStatus.CONFLICT,
                    "MEETING_NOT_STARTED: cette réunion n'a pas commencé. Pour y renoncer,"
                            + " annulez-la.");
        }
        cleanup.close(m);
        end(m);
        return view(m);
    }

    /**
     * Termine la réunion ; faux si c'était déjà fait. Les présences ne se relèvent que si quelqu'un
     * est entré dans la salle : sans visio, Atlas ne déduit rien (EX-MTG-041).
     */
    @Transactional
    public boolean end(Meeting m) {
        if (meetings.end(m.getId(), m.getOrgId(), LocalDateTime.now()) == 0) {
            return false;
        }
        if (em.contains(m)) {
            em.refresh(m);
        }
        List<MeetingParticipant> all = participants.findByMeetingIdOrderById(m.getId());
        if (all.stream().allMatch(p -> p.getJoinedAt() == null)) {
            return true;
        }
        LocalDate day = m.getStartTime().toLocalDate();
        Set<String> absent = absent(m.getOrgId(), userIds(all), day, day);
        for (MeetingParticipant p : all) {
            boolean excused =
                    p.getReply() == MeetingReply.DECLINED || absent.contains(p.getUserId());
            p.setAttendance(
                    p.getJoinedAt() != null
                            ? MeetingAttendance.PRESENT
                            : excused ? MeetingAttendance.EXCUSED : MeetingAttendance.ABSENT);
        }
        participants.saveAll(all);
        return true;
    }

    /** Heure passée et personne n'est entré ; relue sous verrou, quelqu'un a pu entrer. */
    @Transactional
    public void endUnattended(Long id, String org, LocalDateTime now) {
        access.lock(id, org)
                .filter(m -> m.getStatus() == MeetingStatus.PLANNED)
                .filter(m -> !m.getEndTime().isAfter(now))
                .ifPresent(this::end);
    }

    @Transactional
    public void remind(Long id, String org, LocalDateTime now) {
        access.lock(id, org)
                .filter(m -> m.getStatus() == MeetingStatus.PLANNED && m.getRemindedAt() == null)
                // Relu sous verrou : elle a pu être reportée entre-temps.
                .filter(m -> MeetingRules.startsSoon(m.getStartTime(), now))
                .ifPresent(
                        m -> {
                            m.setRemindedAt(now);
                            notices.soon(m, coming(m));
                        });
    }

    // ------------------------------------------------------------------ outils

    private static void requireNotLive(Meeting m, String advice) {
        if (m.getStatus() == MeetingStatus.LIVE) {
            throw MeetingRules.refused(
                    HttpStatus.CONFLICT, "MEETING_STARTED: cette réunion a commencé, " + advice);
        }
    }

    /** Quelqu'un a pu demander l'accès : la salle peut exister. */
    private static boolean mayHaveRoom(Meeting m) {
        return m.getStatus() == MeetingStatus.LIVE
                || !LocalDateTime.now().isBefore(MeetingRules.opening(m.getStartTime()));
    }

    private Meeting open(String title, LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        Meeting m = new Meeting();
        m.setOrgId(TenantContext.getOrgId());
        m.setHostId(me());
        m.setTitle(title);
        m.setStartTime(start);
        m.setEndTime(end);
        m.setRemindedAt(alreadyTold(start, now));
        m.setJoinCode(newCode(m.getOrgId()));
        byte[] key = new byte[32];
        random.nextBytes(key);
        m.setRoomKey(HexFormat.of().formatHex(key));
        return m;
    }

    /** Dans moins de 10 minutes : l'invitation vaut rappel. */
    private static LocalDateTime alreadyTold(LocalDateTime start, LocalDateTime now) {
        return start.isAfter(now.plusMinutes(MeetingRules.OPENS_MINUTES_BEFORE)) ? null : now;
    }

    private String newCode(String org) {
        String code;
        do {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                s.append(i == 4 ? "-" : "")
                        .append(CODE_LETTERS.charAt(random.nextInt(CODE_LETTERS.length())));
            }
            code = s.toString();
        } while (meetings.existsByOrgIdAndJoinCode(org, code));
        return code;
    }

    /** Casse, tirets et espaces ignorés. */
    private static String normalized(String typed) {
        String c = typed == null ? "" : typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        return c.length() == 8 ? c.substring(0, 4) + "-" + c.substring(4) : "";
    }

    /** Hôte compris. Un membre déjà invité reste, même parti ; un nouveau doit être actif. */
    private Set<String> members(String host, List<String> asked, Set<String> known) {
        Set<String> all = new LinkedHashSet<>();
        all.add(host);
        if (asked != null) {
            asked.stream().filter(Objects::nonNull).forEach(all::add);
        }
        MeetingRules.checkCount(all.size());
        for (String u : all) {
            if (!u.equals(host) && !known.contains(u) && !team.isActiveMember(u)) {
                throw MeetingRules.refused(
                        HttpStatus.BAD_REQUEST,
                        "MEETING_PARTICIPANTS: invitez seulement des membres actifs de votre"
                                + " agence.");
            }
        }
        return all;
    }

    private void invite(Meeting m, Collection<String> members) {
        for (String u : members) {
            MeetingParticipant p = new MeetingParticipant();
            p.setOrgId(m.getOrgId());
            p.setMeetingId(m.getId());
            p.setUserId(u);
            p.setReply(u.equals(m.getHostId()) ? MeetingReply.ACCEPTED : MeetingReply.PENDING);
            participants.save(p);
        }
        participants.flush();
    }

    private void saveAgenda(Meeting m, List<AgendaLine> lines) {
        Map<Long, MeetingAgendaItem> before = new HashMap<>();
        agendaItems
                .findByMeetingIdOrderByPosition(m.getId())
                .forEach(i -> before.put(i.getId(), i));
        List<AgendaLine> wanted =
                lines == null
                        ? List.of()
                        : lines.stream()
                                .filter(l -> l != null && l.title() != null && !l.title().isBlank())
                                .toList();
        if (wanted.size() > MeetingRules.MAX_AGENDA) {
            throw MeetingRules.refusedAgenda();
        }
        List<MeetingAgendaItem> after = new ArrayList<>();
        for (AgendaLine line : wanted) {
            MeetingAgendaItem item = line.id() == null ? null : before.remove(line.id());
            if (item == null) {
                item = new MeetingAgendaItem();
                item.setOrgId(m.getOrgId());
                item.setMeetingId(m.getId());
            }
            item.setTitle(MeetingRules.agendaTitle(line.title().strip()));
            item.setPosition(after.size());
            after.add(item);
        }
        agendaItems.deleteAll(before.values());
        agendaItems.saveAllAndFlush(after);
    }

    private Set<String> absent(
            String org, Collection<String> members, LocalDate from, LocalDate to) {
        return absences.covering(org, members, from, to).stream()
                .map(MemberAbsence::getUserId)
                .collect(Collectors.toSet());
    }

    /** Ceux qui n'ont pas décliné, hôte compris. */
    private List<String> coming(Meeting m) {
        return participants.findByMeetingIdOrderById(m.getId()).stream()
                .filter(p -> p.getReply() != MeetingReply.DECLINED)
                .map(MeetingParticipant::getUserId)
                .toList();
    }

    private static List<String> userIds(List<MeetingParticipant> list) {
        return list.stream().map(MeetingParticipant::getUserId).toList();
    }

    private static MeetingReply reply(String value) {
        if (MeetingReply.ACCEPTED.name().equals(value)) {
            return MeetingReply.ACCEPTED;
        }
        if (MeetingReply.DECLINED.name().equals(value)) {
            return MeetingReply.DECLINED;
        }
        throw MeetingRules.refused(
                HttpStatus.BAD_REQUEST, "MEETING_REPLY: acceptez ou déclinez l'invitation.");
    }

    String name(String member) {
        if (team.hasLeft(member)) {
            return "Ancien membre";
        }
        String name = team.nameOf(member);
        return name == null ? "Membre" : name;
    }

    private MeetingSummary summary(Meeting m, List<MeetingParticipant> guests) {
        String me = me();
        MeetingParticipant mine =
                guests.stream().filter(p -> p.getUserId().equals(me)).findFirst().orElse(null);
        return new MeetingSummary(
                m.getId(),
                m.getTitle(),
                m.getStartTime(),
                m.getEndTime(),
                m.getStatus().name(),
                m.getHostId(),
                name(m.getHostId()),
                guests.size(),
                mine == null ? null : mine.getReply().name(),
                access.canEdit(m),
                access.canEnter(m, mine != null),
                m.getSeriesId() != null);
    }

    ActionView view(MeetingAction a) {
        return new ActionView(
                a.getId(),
                a.getTitle(),
                a.getAssigneeId(),
                name(a.getAssigneeId()),
                a.getDueDate(),
                a.getSentAt() != null,
                a.getTaskId());
    }

    private MeetingView view(Meeting m) {
        List<MeetingParticipant> guests = participants.findByMeetingIdOrderById(m.getId());
        return new MeetingView(
                summary(m, guests),
                m.getJoinCode(),
                guests.stream()
                        .map(
                                p ->
                                        new ParticipantView(
                                                p.getId(),
                                                p.getUserId(),
                                                name(p.getUserId()),
                                                p.getReply().name(),
                                                p.getAttendance() == null
                                                        ? null
                                                        : p.getAttendance().name()))
                        .toList(),
                agendaItems.findByMeetingIdOrderByPosition(m.getId()).stream()
                        .map(i -> new AgendaItemView(i.getId(), i.getTitle(), i.isDone()))
                        .toList(),
                decisions.findByMeetingIdOrderById(m.getId()).stream()
                        .map(d -> new DecisionView(d.getId(), d.getText()))
                        .toList(),
                actions.findByMeetingIdOrderById(m.getId()).stream().map(this::view).toList(),
                links.view(m),
                access.canNote(m),
                video.ready());
    }

    private static String me() {
        return CurrentUser.id().orElseThrow();
    }
}
