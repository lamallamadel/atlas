package com.example.backend.meetings.video;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Faux serveur LiveKit local (SF-32) : l'API HTTP {@code RoomService} en JSON, avec les droits que
 * LiveKit exige du jeton (roomCreate pour créer et supprimer, roomList pour lister, roomAdmin sur
 * la salle pour le reste).
 */
public class FakeLiveKitServer implements AutoCloseable {

    public static final String KEY = "cle-visio";
    public static final String SECRET = "secret-de-visio-assez-long-pour-hs256";

    public record Call(String method, JsonNode body) {}

    public final List<Call> calls = new CopyOnWriteArrayList<>();

    /** Salles ouvertes et identités présentes. */
    public final Map<String, Set<String>> rooms = new ConcurrentHashMap<>();

    /** Pistes rendues pour chaque présent. */
    public volatile String tracks = "[]";

    public volatile boolean down = false;

    private final ObjectMapper json = new ObjectMapper();
    private final HttpServer server;

    public FakeLiveKitServer() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/twirp/livekit.RoomService/", this::handle);
        server.start();
    }

    public String url() {
        return "ws://127.0.0.1:" + server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    public void reset() {
        calls.clear();
        rooms.clear();
        tracks = "[]";
        down = false;
    }

    public List<Call> calls(String method) {
        return calls.stream().filter(c -> c.method().equals(method)).toList();
    }

    public void enter(String room, String identity) {
        rooms.computeIfAbsent(room, k -> ConcurrentHashMap.newKeySet()).add(identity);
    }

    /** En-tête {@code Authorization} que LiveKit joint à ce message. */
    public static String signature(byte[] body, String key, String secret, long validSeconds) {
        try {
            byte[] sha = MessageDigest.getInstance("SHA-256").digest(body);
            long now = System.currentTimeMillis();
            return Jwts.builder()
                    .issuer(key)
                    .claim("sha256", Base64.getEncoder().encodeToString(sha))
                    .notBefore(new Date(now - 400_000))
                    .expiration(new Date(now + validSeconds * 1000))
                    .signWith(
                            Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)),
                            Jwts.SIG.HS256)
                    .compact();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static Claims read(String token) {
        return Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = path.substring(path.lastIndexOf('/') + 1);
        JsonNode body = json.readTree(ex.getRequestBody().readAllBytes());
        calls.add(new Call(method, body));
        if (down) {
            answer(ex, 503, "indisponible");
            return;
        }
        if (!allowed(ex, method, body)) {
            answer(ex, 401, "{\"code\":\"unauthenticated\",\"msg\":\"permissions denied\"}");
            return;
        }
        String room = body.path("room").asText();
        String who = body.path("identity").asText();
        switch (method) {
            case "CreateRoom" -> {
                rooms.computeIfAbsent(
                        body.path("name").asText(), k -> ConcurrentHashMap.newKeySet());
                answer(ex, 200, "{}");
            }
            case "ListRooms" -> {
                List<Map<String, String>> all = new ArrayList<>();
                rooms.keySet().forEach(r -> all.add(Map.of("name", r)));
                answer(ex, 200, json.writeValueAsString(Map.of("rooms", all)));
            }
            case "DeleteRoom" -> reply(ex, rooms.remove(room) != null, "{}");
            case "ListParticipants" -> {
                List<Map<String, String>> all = new ArrayList<>();
                rooms.getOrDefault(room, Set.of()).forEach(p -> all.add(Map.of("identity", p)));
                answer(ex, 200, json.writeValueAsString(Map.of("participants", all)));
            }
            case "GetParticipant" ->
                    reply(
                            ex,
                            rooms.getOrDefault(room, Set.of()).contains(who),
                            "{\"identity\":\"" + who + "\",\"tracks\":" + tracks + "}");
            case "RemoveParticipant" ->
                    reply(ex, rooms.containsKey(room) && rooms.get(room).remove(who), "{}");
            case "MutePublishedTrack" -> answer(ex, 200, "{}");
            default -> answer(ex, 404, "{\"code\":\"bad_route\"}");
        }
    }

    private boolean allowed(HttpExchange ex, String method, JsonNode body) {
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        if (auth == null || !auth.startsWith("Bearer ")) {
            return false;
        }
        Claims claims = read(auth.substring(7));
        Map<?, ?> video = claims.get("video", Map.class);
        return KEY.equals(claims.getIssuer())
                && switch (method) {
                    case "CreateRoom", "DeleteRoom" -> Boolean.TRUE.equals(video.get("roomCreate"));
                    case "ListRooms" -> Boolean.TRUE.equals(video.get("roomList"));
                    default ->
                            Boolean.TRUE.equals(video.get("roomAdmin"))
                                    && body.path("room").asText().equals(video.get("room"));
                };
    }

    private void reply(HttpExchange ex, boolean found, String body) throws IOException {
        answer(
                ex,
                found ? 200 : 404,
                found ? body : "{\"code\":\"not_found\",\"msg\":\"does not exist\"}");
    }

    private static void answer(HttpExchange ex, int status, String body) throws IOException {
        byte[] out = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, out.length);
        ex.getResponseBody().write(out);
        ex.close();
    }
}
