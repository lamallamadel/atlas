package com.example.backend.meetings.video;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/** Jetons HS256 de LiveKit : entrée d'un participant, pilotage par Atlas, messages reçus. */
@Component
public class LiveKitTokens {

    private static final Duration VALIDITY = Duration.ofMinutes(5);
    private static final long CLOCK_SKEW_SECONDS = 60;

    private final LiveKitSettings settings;

    public LiveKitTokens(LiveKitSettings settings) {
        this.settings = settings;
    }

    static String identity(Long participantId) {
        return "p" + participantId;
    }

    /** Une seule salle, sans nom ni e-mail ni droit d'administration ou d'enregistrement. */
    public String participant(String roomKey, Long participantId) {
        Map<String, Object> video = new LinkedHashMap<>();
        video.put("roomJoin", true);
        video.put("room", roomKey);
        video.put("canPublish", true);
        video.put("canSubscribe", true);
        video.put("canPublishData", true);
        // La main levée est un attribut du participant.
        video.put("canUpdateOwnMetadata", true);
        return sign(identity(participantId), video);
    }

    /** Pour Atlas seulement ; {@code roomKey} nul : créer, supprimer et lister les salles. */
    String server(String roomKey) {
        return sign(
                null,
                roomKey == null
                        ? Map.of("roomCreate", true, "roomList", true)
                        : Map.of("roomAdmin", true, "room", roomKey));
    }

    /** Signé de notre clé, pas expiré, et pour ce corps exactement. */
    public boolean verifyWebhook(String authorization, byte[] body) {
        if (!settings.ready() || authorization == null) {
            return false;
        }
        try {
            Claims claims =
                    Jwts.parser()
                            .verifyWith(key())
                            .requireIssuer(settings.key())
                            .clockSkewSeconds(CLOCK_SKEW_SECONDS)
                            .build()
                            .parseSignedClaims(authorization.replaceFirst("^Bearer ", ""))
                            .getPayload();
            String sha = claims.get("sha256", String.class);
            return sha != null
                    && MessageDigest.isEqual(
                            sha.getBytes(StandardCharsets.UTF_8),
                            Base64.getEncoder()
                                    .encode(MessageDigest.getInstance("SHA-256").digest(body)));
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String sign(String subject, Map<String, Object> video) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(settings.key())
                .subject(subject)
                .notBefore(Date.from(now))
                .expiration(Date.from(now.plus(VALIDITY)))
                .claim("video", video)
                .signWith(key(), Jwts.SIG.HS256)
                .compact();
    }

    private SecretKey key() {
        return Keys.hmacShaKeyFor(settings.secret());
    }
}
