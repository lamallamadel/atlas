package com.example.backend.meetings;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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

    public record ReplyRequest(String reply) {}

    public record JoinRequest(String code) {}

    public record Joined(Long id) {}

    private final MeetingService meetings;

    public MeetingController(MeetingService meetings) {
        this.meetings = meetings;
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
            @RequestParam(required = false) Long except) {
        return meetings.availability(start, end, except);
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
        return meetings.reply(id, body.reply());
    }

    @PostMapping("/{id}/cancel")
    public MeetingService.MeetingView cancel(@PathVariable Long id) {
        return meetings.cancel(id);
    }

    @PostMapping("/{id}/end")
    public MeetingService.MeetingView end(@PathVariable Long id) {
        return meetings.end(id);
    }
}
