package com.example.backend.meetings.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.backend.meetings.VideoUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LiveKitClientTest {

    private final FakeLiveKitServer server = new FakeLiveKitServer();
    private final LiveKitClient client = client(server.url());

    private static LiveKitClient client(String url) {
        LiveKitSettings s =
                new LiveKitSettings(url, FakeLiveKitServer.KEY, FakeLiveKitServer.SECRET);
        return new LiveKitClient(s, new LiveKitTokens(s));
    }

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void createRoomSendsTimeoutsAndLimit() {
        client.createRoom("salle");
        JsonNode body = server.calls("CreateRoom").getFirst().body();
        assertThat(body.path("name").asText()).isEqualTo("salle");
        assertThat(body.path("empty_timeout").asInt()).isEqualTo(600);
        assertThat(body.path("departure_timeout").asInt()).isEqualTo(600);
        assertThat(body.path("max_participants").asInt()).isEqualTo(30);
        assertThat(client.liveRooms()).containsExactly("salle");
    }

    @Test
    void muteFindsMicrophoneTrackOnly() {
        server.enter("salle", "p7");
        server.tracks =
                "[{\"sid\":\"TR_cam\",\"source\":\"CAMERA\"},"
                        + "{\"sid\":\"TR_mic\",\"source\":\"MICROPHONE\"},"
                        + "{\"sid\":\"TR_son\",\"source\":\"SCREEN_SHARE_AUDIO\"}]";
        client.muteMicrophone("salle", 7L);
        assertThat(server.calls("MutePublishedTrack")).hasSize(1);
        JsonNode body = server.calls("MutePublishedTrack").getFirst().body();
        assertThat(body.path("track_sid").asText()).isEqualTo("TR_mic");
        assertThat(body.path("identity").asText()).isEqualTo("p7");
        assertThat(body.path("muted").asBoolean()).isTrue();
    }

    @Test
    void whoIsNotThereIsNotAnError() {
        client.deleteRoom("absente");
        client.removeParticipant("absente", 1L);
        client.muteMicrophone("absente", 1L);
        assertThat(client.people("absente")).isEmpty();
        assertThat(server.calls("MutePublishedTrack")).isEmpty();
    }

    @Test
    void peopleAreParticipantNumbers() {
        server.enter("salle", "p7");
        server.enter("salle", "intrus");
        assertThat(client.people("salle")).containsExactly(7L);
        client.removeParticipant("salle", 7L);
        assertThat(client.people("salle")).isEmpty();
        client.deleteRoom("salle");
        assertThat(client.liveRooms()).isEmpty();
    }

    @Test
    void outageBecomesVideoUnavailable() {
        server.down = true;
        assertThatThrownBy(client::liveRooms).isInstanceOf(VideoUnavailableException.class);
        server.close();
        assertThatThrownBy(() -> client.createRoom("s"))
                .isInstanceOf(VideoUnavailableException.class);
        assertThatThrownBy(() -> client("").liveRooms())
                .isInstanceOf(VideoUnavailableException.class);
    }

    /** Serveur muet : on ne refait pas attendre chaque personne, puis on réessaie. */
    @Test
    void aSilentServerIsNotCalledAgainAtOnce() throws Exception {
        java.util.concurrent.atomic.AtomicInteger seen =
                new java.util.concurrent.atomic.AtomicInteger();
        try (java.net.ServerSocket mute = new java.net.ServerSocket(0)) {
            Thread.ofVirtual()
                    .start(
                            () -> {
                                while (!mute.isClosed()) {
                                    try (java.net.Socket s = mute.accept()) {
                                        seen.incrementAndGet();
                                    } catch (java.io.IOException e) {
                                        return;
                                    }
                                }
                            });
            LiveKitSettings to =
                    new LiveKitSettings(
                            "ws://127.0.0.1:" + mute.getLocalPort(),
                            FakeLiveKitServer.KEY,
                            FakeLiveKitServer.SECRET);
            LiveKitClient client = new LiveKitClient(to, new LiveKitTokens(to));
            assertThatThrownBy(client::liveRooms).isInstanceOf(VideoUnavailableException.class);
            Thread.sleep(200);
            int first = seen.get();
            assertThat(first).isPositive();
            assertThatThrownBy(client::liveRooms).isInstanceOf(VideoUnavailableException.class);
            Thread.sleep(200);
            assertThat(seen.get()).isEqualTo(first);
            client.resumeAfter(java.time.Duration.ZERO);
            assertThatThrownBy(client::liveRooms).isInstanceOf(VideoUnavailableException.class);
            Thread.sleep(200);
            assertThat(seen.get()).isGreaterThan(first);
        }
    }
}
