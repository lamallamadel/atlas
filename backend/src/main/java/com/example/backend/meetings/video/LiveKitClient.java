package com.example.backend.meetings.video;

import com.example.backend.meetings.MeetingRules;
import com.example.backend.meetings.VideoGateway;
import com.example.backend.meetings.VideoUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Component;

/** API {@code RoomService} de LiveKit (Twirp en JSON), sans SDK. */
@Component
public class LiveKitClient implements VideoGateway {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    /** Salle vide : ouverte sans personne, ou quittée par tous. */
    private static final int EMPTY_SECONDS = 600;

    private static final Pattern IDENTITY = Pattern.compile("p\\d{1,18}");

    private final LiveKitSettings settings;
    private final LiveKitTokens tokens;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    /**
     * Une requête d'Atlas garde sa connexion à la base pendant l'appel : un serveur de visio muet
     * ne doit pas toutes les prendre. Peu d'appels à la fois, et aucun juste après une panne.
     */
    private final Semaphore slots = new Semaphore(8);

    private volatile Duration pause = Duration.ofSeconds(10);
    private volatile Instant silentSince = Instant.EPOCH;

    public LiveKitClient(LiveKitSettings settings, LiveKitTokens tokens) {
        this.settings = settings;
        this.tokens = tokens;
    }

    /** Pour les tests : temps d'attente après une panne. */
    void resumeAfter(Duration pause) {
        this.pause = pause;
    }

    @Override
    public boolean ready() {
        return settings.ready();
    }

    @Override
    public void createRoom(String roomKey) {
        call(
                "CreateRoom",
                null,
                Map.of(
                        "name", roomKey,
                        "empty_timeout", EMPTY_SECONDS,
                        "departure_timeout", EMPTY_SECONDS,
                        "max_participants", MeetingRules.MAX_PARTICIPANTS));
    }

    @Override
    public void deleteRoom(String roomKey) {
        call("DeleteRoom", null, Map.of("room", roomKey));
    }

    @Override
    public void removeParticipant(String roomKey, Long participantId) {
        call("RemoveParticipant", roomKey, person(roomKey, participantId));
    }

    @Override
    public void muteMicrophone(String roomKey, Long participantId) {
        call("GetParticipant", roomKey, person(roomKey, participantId))
                .ifPresent(
                        p -> {
                            for (JsonNode t : p.path("tracks")) {
                                if ("MICROPHONE".equals(t.path("source").asText())) {
                                    call(
                                            "MutePublishedTrack",
                                            roomKey,
                                            Map.of(
                                                    "room",
                                                    roomKey,
                                                    "identity",
                                                    LiveKitTokens.identity(participantId),
                                                    "track_sid",
                                                    t.path("sid").asText(),
                                                    "muted",
                                                    true));
                                }
                            }
                        });
    }

    @Override
    public Set<String> liveRooms() {
        return call("ListRooms", null, Map.of())
                .map(r -> texts(r.path("rooms"), "name"))
                .orElse(Set.of());
    }

    @Override
    public Set<Long> people(String roomKey) {
        return call("ListParticipants", roomKey, Map.of("room", roomKey))
                .map(
                        r ->
                                texts(r.path("participants"), "identity").stream()
                                        .map(LiveKitClient::participantId)
                                        .flatMap(Optional::stream)
                                        .collect(Collectors.toSet()))
                .orElse(Set.of());
    }

    /** Vide si cette identité ne vient pas d'un jeton d'Atlas. */
    public static Optional<Long> participantId(String identity) {
        return identity != null && IDENTITY.matcher(identity).matches()
                ? Optional.of(Long.valueOf(identity.substring(1)))
                : Optional.empty();
    }

    private static Map<String, Object> person(String roomKey, Long participantId) {
        return Map.of("room", roomKey, "identity", LiveKitTokens.identity(participantId));
    }

    private static Set<String> texts(JsonNode list, String field) {
        return StreamSupport.stream(list.spliterator(), false)
                .map(n -> n.path(field).asText())
                .collect(Collectors.toSet());
    }

    /** Vide : la salle ou la personne n'existe pas. */
    private Optional<JsonNode> call(String method, String roomKey, Map<String, Object> body) {
        if (!ready()) {
            throw new VideoUnavailableException("serveur de visio non réglé", null);
        }
        if (Instant.now().isBefore(silentSince.plus(pause))) {
            throw new VideoUnavailableException(method + " : serveur muet à l'instant", null);
        }
        boolean mine = false;
        try {
            mine = slots.tryAcquire(1, TimeUnit.SECONDS);
            if (!mine) {
                throw new VideoUnavailableException(method + " : trop d'appels en cours", null);
            }
            HttpRequest request =
                    HttpRequest.newBuilder(
                                    URI.create(
                                            settings.apiUrl()
                                                    + "/twirp/livekit.RoomService/"
                                                    + method))
                            .timeout(TIMEOUT)
                            .header("Content-Type", "application/json")
                            .header("Authorization", "Bearer " + tokens.server(roomKey))
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(
                                            json.writeValueAsString(body)))
                            .build();
            HttpResponse<String> r = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() == 200) {
                return Optional.of(json.readTree(r.body()));
            }
            if (r.statusCode() == 404 && r.body().contains("\"not_found\"")) {
                return Optional.empty();
            }
            throw new VideoUnavailableException(method + " : réponse " + r.statusCode(), null);
        } catch (IOException e) {
            silentSince = Instant.now();
            throw new VideoUnavailableException(method + " : pas de réponse", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VideoUnavailableException(method + " : interrompu", e);
        } finally {
            if (mine) {
                slots.release();
            }
        }
    }
}
