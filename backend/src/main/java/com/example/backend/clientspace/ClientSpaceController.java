package com.example.backend.clientspace;

import com.example.backend.clientspace.ClientSpaceViews.ClientView;
import com.example.backend.controller.ConsentRequestController;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Espace client, sans compte : le jeton du lien personnel passe dans l'en-tête {@code
 * X-Client-Token} (pas dans l'URL de l'API, pour rester hors des journaux du serveur).
 */
@RestController
@RequestMapping("/api/v1/portal/espace-client")
@Tag(name = "Client space", description = "Suivi du dossier par le client")
public class ClientSpaceController {

    public static final String TOKEN_HEADER = "X-Client-Token";

    private final ClientSpaceService service;

    public ClientSpaceController(ClientSpaceService service) {
        this.service = service;
    }

    public record MessageBody(String body) {}

    public record AppointmentBody(
            LocalDateTime start, LocalDateTime end, String location, String notes) {}

    public record InterestBody(Boolean interested) {}

    public record SurveyBody(
            Integer overall,
            Integer communication,
            Integer responsiveness,
            Integer professionalism,
            String comments) {}

    public record ConsentBody(String channel, String type, Boolean granted) {}

    @GetMapping
    public ClientView view(@RequestHeader(value = TOKEN_HEADER, required = false) String token) {
        return service.view(token);
    }

    @PostMapping("/messages")
    public ClientView send(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @RequestBody(required = false) MessageBody body) {
        return service.sendMessage(token, body == null ? null : body.body());
    }

    @PostMapping("/appointment-requests")
    public ClientView requestAppointment(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @RequestBody(required = false) AppointmentBody body) {
        AppointmentBody b = body == null ? new AppointmentBody(null, null, null, null) : body;
        return service.requestAppointment(token, b.start(), b.end(), b.location(), b.notes());
    }

    @PostMapping("/appointment-requests/{id}/cancel")
    public ClientView cancelRequest(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @PathVariable Long id) {
        return service.cancelRequest(token, id);
    }

    @GetMapping("/documents/{id}")
    public ResponseEntity<InputStreamResource> document(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @PathVariable Long id) {
        ClientSpaceService.Download d = service.document(token, id);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(
                ContentDisposition.attachment()
                        .filename(d.name() == null ? "document" : d.name(), StandardCharsets.UTF_8)
                        .build());
        MediaType type;
        try {
            type = MediaType.parseMediaType(d.contentType());
        } catch (RuntimeException e) {
            type = MediaType.APPLICATION_OCTET_STREAM;
        }
        headers.setContentType(type);
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setCacheControl("no-store");
        ResponseEntity.BodyBuilder ok = ResponseEntity.ok().headers(headers);
        if (d.size() != null && d.size() > 0) {
            ok = ok.contentLength(d.size());
        }
        return ok.body(new InputStreamResource(d.data()));
    }

    @PostMapping("/recommendations/{annonceId}/interest")
    public ClientView interest(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @PathVariable Long annonceId,
            @RequestBody(required = false) InterestBody body) {
        if (body == null || body.interested() == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Indiquez si le bien vous intéresse.");
        }
        return service.recommendationInterest(token, annonceId, body.interested());
    }

    @PostMapping("/surveys/{id}")
    public ClientView survey(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @PathVariable Long id,
            @RequestBody(required = false) SurveyBody body) {
        SurveyBody b = body == null ? new SurveyBody(null, null, null, null, null) : body;
        return service.answerSurvey(
                token,
                id,
                b.overall(),
                b.communication(),
                b.responsiveness(),
                b.professionalism(),
                b.comments());
    }

    @PostMapping("/consents")
    public ClientView consent(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @RequestBody(required = false) ConsentBody body,
            HttpServletRequest request) {
        if (body == null || body.granted() == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Indiquez le canal, l'usage et votre choix.");
        }
        return service.setConsent(
                token,
                body.channel(),
                body.type(),
                body.granted(),
                ConsentRequestController.clientIp(request),
                request.getHeader("User-Agent"));
    }
}
