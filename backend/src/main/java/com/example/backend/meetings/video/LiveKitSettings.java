package com.example.backend.meetings.video;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Réglages du serveur de visio (ADR 0016) : {@code LIVEKIT_URL|API_KEY|API_SECRET}. */
@Component
public class LiveKitSettings {

    /** HS256 n'accepte pas de clé plus courte. */
    private static final int MIN_SECRET_BYTES = 32;

    private static final Set<String> LOCAL = Set.of("localhost", "127.0.0.1");

    private final String url;
    private final String key;
    private final String secret;

    public LiveKitSettings(
            @Value("${atlas.video.url:}") String url,
            @Value("${atlas.video.api-key:}") String key,
            @Value("${atlas.video.api-secret:}") String secret) {
        this.url = url.strip().replaceAll("/+$", "");
        this.key = key.strip();
        this.secret = secret.strip();
    }

    /** Complets, et en clair seulement vers cette machine : l'adresse part avec des jetons. */
    public boolean ready() {
        return !key.isEmpty()
                && secret.getBytes(StandardCharsets.UTF_8).length >= MIN_SECRET_BYTES
                && safe();
    }

    private boolean safe() {
        try {
            URI u = URI.create(url);
            return u.getHost() != null
                    && ("wss".equals(u.getScheme())
                            || ("ws".equals(u.getScheme()) && LOCAL.contains(u.getHost())));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Adresse pour le navigateur : {@code wss://…}. */
    public String url() {
        return url;
    }

    /** La même pour l'API : {@code https://…}. */
    String apiUrl() {
        return url.replaceFirst("^ws", "http");
    }

    String key() {
        return key;
    }

    byte[] secret() {
        return secret.getBytes(StandardCharsets.UTF_8);
    }
}
