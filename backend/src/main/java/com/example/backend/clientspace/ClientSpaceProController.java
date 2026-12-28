package com.example.backend.clientspace;

import com.example.backend.clientspace.ClientSpaceViews.ProView;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDateTime;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Onglet « Espace client » du dossier (membres de l'agence). */
@RestController
@RequestMapping("/api/v1/dossiers/{dossierId}/client-space")
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
@Tag(name = "Client space (agence)", description = "Accès et échanges de l'espace client")
public class ClientSpaceProController {

    private final ClientSpaceProService service;

    public ClientSpaceProController(ClientSpaceProService service) {
        this.service = service;
    }

    public record InviteBody(String channel) {}

    public record MessageBody(String body) {}

    public record AcceptBody(
            LocalDateTime start,
            LocalDateTime end,
            String location,
            String message,
            Boolean confirmOutsideHours) {}

    public record DeclineBody(String message) {}

    @GetMapping
    public ProView view(@PathVariable Long dossierId) {
        return service.view(dossierId);
    }

    @PostMapping("/invitations")
    public ProView invite(
            @PathVariable Long dossierId, @RequestBody(required = false) InviteBody body) {
        return service.invite(dossierId, body == null ? null : body.channel());
    }

    @DeleteMapping("/link")
    public ProView revoke(@PathVariable Long dossierId) {
        return service.revoke(dossierId);
    }

    @PostMapping("/co-holders/{contactId}/link")
    public ProView inviteCoHolder(@PathVariable Long dossierId, @PathVariable Long contactId) {
        return service.inviteCoHolder(dossierId, contactId);
    }

    @DeleteMapping("/co-holders/{contactId}/link")
    public ProView revokeCoHolder(@PathVariable Long dossierId, @PathVariable Long contactId) {
        return service.revokeCoHolder(dossierId, contactId);
    }

    @PostMapping("/messages")
    public ProView reply(
            @PathVariable Long dossierId, @RequestBody(required = false) MessageBody body) {
        return service.reply(dossierId, body == null ? null : body.body());
    }

    @PostMapping("/messages/read")
    public ProView read(@PathVariable Long dossierId) {
        return service.markRead(dossierId);
    }

    @PostMapping("/appointment-requests/{requestId}/accept")
    public ProView accept(
            @PathVariable Long dossierId,
            @PathVariable Long requestId,
            @RequestBody(required = false) AcceptBody body) {
        AcceptBody b = body == null ? new AcceptBody(null, null, null, null, null) : body;
        return service.accept(
                dossierId,
                requestId,
                b.start(),
                b.end(),
                b.location(),
                b.message(),
                b.confirmOutsideHours());
    }

    @PostMapping("/appointment-requests/{requestId}/decline")
    public ProView decline(
            @PathVariable Long dossierId,
            @PathVariable Long requestId,
            @RequestBody(required = false) DeclineBody body) {
        return service.decline(dossierId, requestId, body == null ? null : body.message());
    }

    @PostMapping("/surveys")
    public ProView survey(@PathVariable Long dossierId) {
        return service.requestSurvey(dossierId);
    }
}
