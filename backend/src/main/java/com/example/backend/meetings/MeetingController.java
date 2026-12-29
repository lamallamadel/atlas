package com.example.backend.meetings;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Réunions d'équipe (SF-32 § 8). */
@RestController
@RequestMapping("/api/v1/meetings")
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
@RequiresFeature(Feature.MODULE_MEETING)
public class MeetingController {

    public enum View {
        UPCOMING,
        PAST
    }

    /** {@code confirmTaken} : accepter bien que ce créneau soit déjà pris. */
    public record ReplyRequest(String reply, Boolean confirmTaken) {}

    public record JoinRequest(String code) {}

    public record Joined(Long id) {}

    private final MeetingService meetings;
    private final MeetingNotesService notes;
    private final MeetingRoomService rooms;

    public MeetingController(
            MeetingService meetings, MeetingNotesService notes, MeetingRoomService rooms) {
        this.meetings = meetings;
        this.notes = notes;
        this.rooms = rooms;
    }

    @GetMapping
    public MeetingService.MeetingPage list(
            @RequestParam(defaultValue = "UPCOMING") View view,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return meetings.list(view == View.PAST, page, size);
    }

    @GetMapping("/availability")
    public List<MeetingService.Availability> availability(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end,
            @RequestParam(required = false) Long except,
            @RequestParam(required = false) Integer weeks) {
        return meetings.availability(start, end, except, weeks);
    }

    @GetMapping("/{id}")
    public MeetingService.MeetingView get(@PathVariable Long id) {
        return meetings.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MeetingService.MeetingView create(@RequestBody MeetingService.MeetingRequest body) {
        return meetings.create(body);
    }

    @PostMapping("/instant")
    @ResponseStatus(HttpStatus.CREATED)
    public MeetingService.MeetingView instant() {
        return meetings.instant();
    }

    @PostMapping("/join")
    public Joined join(@RequestBody JoinRequest body) {
        return new Joined(meetings.join(body.code()));
    }

    @PutMapping("/{id}")
    public MeetingService.MeetingView update(
            @PathVariable Long id, @RequestBody MeetingService.MeetingRequest body) {
        return meetings.update(id, body);
    }

    @PutMapping("/{id}/reply")
    public MeetingService.MeetingView reply(@PathVariable Long id, @RequestBody ReplyRequest body) {
        return meetings.reply(id, body.reply(), Boolean.TRUE.equals(body.confirmTaken()));
    }

    @PostMapping("/{id}/cancel")
    public MeetingService.MeetingView cancel(@PathVariable Long id) {
        return meetings.cancel(id);
    }

    @PostMapping("/{id}/end")
    public MeetingService.MeetingView end(@PathVariable Long id) {
        return meetings.end(id);
    }

    // ------------------------------------------------------------------ salle

    @PostMapping("/{id}/room")
    public MeetingRoomService.RoomAccess room(@PathVariable Long id) {
        return rooms.open(id);
    }

    /** Couper seulement : personne ne rouvre le micro d'un autre. */
    @PostMapping("/{id}/participants/{participantId}/mute")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void mute(@PathVariable Long id, @PathVariable Long participantId) {
        rooms.mute(id, participantId);
    }

    // ------------------------------------------------------------------ compte rendu

    @PutMapping("/{id}/agenda/{itemId}")
    public MeetingService.AgendaItemView setDone(
            @PathVariable Long id,
            @PathVariable Long itemId,
            @RequestBody MeetingNotesService.DoneRequest body) {
        return notes.setDone(id, itemId, body.done());
    }

    @PostMapping("/{id}/decisions")
    @ResponseStatus(HttpStatus.CREATED)
    public MeetingService.DecisionView addDecision(
            @PathVariable Long id, @RequestBody MeetingNotesService.DecisionRequest body) {
        return notes.addDecision(id, body.text());
    }

    @DeleteMapping("/{id}/decisions/{decisionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeDecision(@PathVariable Long id, @PathVariable Long decisionId) {
        notes.removeDecision(id, decisionId);
    }

    @PostMapping("/{id}/actions")
    @ResponseStatus(HttpStatus.CREATED)
    public MeetingService.ActionView addAction(
            @PathVariable Long id, @RequestBody MeetingNotesService.ActionRequest body) {
        return notes.addAction(id, body);
    }

    @DeleteMapping("/{id}/actions/{actionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeAction(@PathVariable Long id, @PathVariable Long actionId) {
        notes.removeAction(id, actionId);
    }

    /** Une tâche par action pas encore envoyée ; sans effet la deuxième fois. */
    @PostMapping("/{id}/actions/tasks")
    public MeetingNotesService.TasksCreated sendTasks(@PathVariable Long id) {
        return notes.sendTasks(id);
    }
}
