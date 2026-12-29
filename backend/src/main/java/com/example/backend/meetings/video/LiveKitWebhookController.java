package com.example.backend.meetings.video;

import com.example.backend.mandate.OrgScope;
import com.example.backend.meetings.MeetingRoomService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Messages de LiveKit : entrées, sorties, fin de salle (SF-32 § 8). Public comme les autres
 * webhooks, mais signé de notre clé sur le corps exact. L'agence est celle de la salle.
 */
@RestController
@RequestMapping("/api/v1/webhooks/livekit")
public class LiveKitWebhookController {

    private static final Logger log = LoggerFactory.getLogger(LiveKitWebhookController.class);

    private final LiveKitSettings settings;
    private final LiveKitTokens tokens;
    private final MeetingRoomService rooms;
    private final OrgScope scope;
    private final ObjectMapper json = new ObjectMapper();

    public LiveKitWebhookController(
            LiveKitSettings settings,
            LiveKitTokens tokens,
            MeetingRoomService rooms,
            OrgScope scope) {
        this.settings = settings;
        this.tokens = tokens;
        this.rooms = rooms;
        this.scope = scope;
    }

    /** Le corps est lu brut : l'empreinte porte sur ses octets. */
    @PostMapping
    public ResponseEntity<Map<String, String>> receive(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody byte[] body)
            throws IOException {
        if (!settings.ready()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "Le serveur de visio n'est pas configuré"));
        }
        if (!tokens.verifyWebhook(authorization, body)) {
            log.warn("Message LiveKit refusé : signature absente ou invalide");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "signature invalide"));
        }
        JsonNode e = json.readTree(body);
        LocalDateTime at =
                LocalDateTime.ofInstant(
                        Instant.ofEpochSecond(e.path("createdAt").asLong()),
                        ZoneId.systemDefault());
        scope.unfiltered(
                () -> {
                    rooms.received(
                            e.path("event").asText(),
                            e.path("room").path("name").asText(),
                            e.path("participant").path("identity").asText(),
                            at);
                    return null;
                });
        return ResponseEntity.ok(Map.of("status", "ok"));
    }
}
