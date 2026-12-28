package com.example.backend.meetings.video;

import static com.example.backend.meetings.video.FakeLiveKitServer.KEY;
import static com.example.backend.meetings.video.FakeLiveKitServer.SECRET;
import static com.example.backend.meetings.video.FakeLiveKitServer.signature;
import static org.assertj.core.api.Assertions.assertThat;

import io.jsonwebtoken.Claims;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LiveKitTokensTest {

    private static final byte[] BODY = "{\"event\":\"x\"}".getBytes(StandardCharsets.UTF_8);

    private final LiveKitTokens tokens = tokens("wss://visio.exemple.ma", KEY, SECRET);

    private static LiveKitTokens tokens(String url, String key, String secret) {
        return new LiveKitTokens(new LiveKitSettings(url, key, secret));
    }

    @Test
    void participantTokenOpensOneRoomForFiveMinutes() {
        Claims c = FakeLiveKitServer.read(tokens.participant("salle", 42L));
        assertThat(c.getIssuer()).isEqualTo(KEY);
        assertThat(c.getSubject()).isEqualTo("p42");
        assertThat(c.getExpiration().getTime() - c.getNotBefore().getTime()).isEqualTo(300_000);
        assertThat(c.get("video", Map.class))
                .isEqualTo(
                        Map.of(
                                "roomJoin", true,
                                "room", "salle",
                                "canPublish", true,
                                "canSubscribe", true,
                                "canPublishData", true,
                                "canUpdateOwnMetadata", true));
        assertThat(c).containsOnlyKeys("iss", "sub", "nbf", "exp", "video");
    }

    @Test
    void webhookNeedsValidSignatureAndBodyHash() {
        assertThat(tokens.verifyWebhook(signature(BODY, KEY, SECRET, 300), BODY)).isTrue();
        assertThat(tokens.verifyWebhook("Bearer " + signature(BODY, KEY, SECRET, 300), BODY))
                .isTrue();
        assertThat(tokens.verifyWebhook(signature(BODY, KEY, SECRET, 300), new byte[] {1}))
                .isFalse();
        assertThat(tokens.verifyWebhook(signature(BODY, "autre", SECRET, 300), BODY)).isFalse();
        assertThat(tokens.verifyWebhook(signature(BODY, KEY, SECRET + "x", 300), BODY)).isFalse();
        assertThat(tokens.verifyWebhook(signature(BODY, KEY, SECRET, -200), BODY)).isFalse();
        assertThat(tokens.verifyWebhook(null, BODY)).isFalse();
        assertThat(tokens.verifyWebhook("n'importe quoi", BODY)).isFalse();
    }

    /** Un jeton d'entrée est signé de la même clé : il ne doit pas passer pour un message. */
    @Test
    void participantTokenIsNotAWebhookSignature() {
        assertThat(tokens.verifyWebhook(tokens.participant("salle", 1L), BODY)).isFalse();
    }

    @Test
    void incompleteOrUnsafeSettingsAreNotReady() {
        assertThat(new LiveKitSettings("wss://v.ma", KEY, SECRET).ready()).isTrue();
        assertThat(new LiveKitSettings("ws://127.0.0.1:7880", KEY, SECRET).ready()).isTrue();
        assertThat(new LiveKitSettings("ws://v.ma", KEY, SECRET).ready()).isFalse();
        assertThat(new LiveKitSettings("ws://localhost.pirate.ma", KEY, SECRET).ready()).isFalse();
        assertThat(new LiveKitSettings("https://v.ma", KEY, SECRET).ready()).isFalse();
        assertThat(new LiveKitSettings("", KEY, SECRET).ready()).isFalse();
        assertThat(new LiveKitSettings("wss://v.ma", "", SECRET).ready()).isFalse();
        assertThat(new LiveKitSettings("wss://v.ma", KEY, "trop-court").ready()).isFalse();
        assertThat(tokens("", "", "").verifyWebhook(signature(BODY, KEY, SECRET, 300), BODY))
                .isFalse();
    }
}
