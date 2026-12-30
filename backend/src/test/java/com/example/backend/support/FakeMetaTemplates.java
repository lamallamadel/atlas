package com.example.backend.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Faux serveur Graph de Meta pour les modèles : garde ce qu'il reçoit, répond ce qu'on lui dit. */
public class FakeMetaTemplates implements AutoCloseable {

    /** Appel reçu ; {@code body} est nul pour une lecture. */
    public record Call(String method, String path, String authorization, JsonNode body) {}

    public final List<Call> calls = new CopyOnWriteArrayList<>();
    public final Map<String, Map<String, Object>> known = new LinkedHashMap<>();

    /** Refus à rendre au prochain envoi (corps d'erreur de Meta), sinon accepté. */
    public volatile String refusal;

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpServer server;
    private int sequence = 1000;

    public FakeMetaTemplates() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void decide(String id, String status, String reason) {
        known.get(id).put("status", status);
        known.get(id).put("rejected_reason", reason == null ? "NONE" : reason);
    }

    public List<Call> writes() {
        return calls.stream().filter(c -> "POST".equals(c.method())).toList();
    }

    private void handle(HttpExchange ex) throws IOException {
        String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String path = ex.getRequestURI().getPath();
        JsonNode body = raw.isBlank() ? null : mapper.readTree(raw);
        calls.add(
                new Call(
                        ex.getRequestMethod(),
                        path,
                        ex.getRequestHeaders().getFirst("Authorization"),
                        body));
        int status = 200;
        Object answer;
        if ("GET".equals(ex.getRequestMethod())) {
            answer = Map.of("data", new ArrayList<>(known.values()), "paging", Map.of());
        } else if (refusal != null) {
            status = 400;
            answer = mapper.readTree(refusal);
        } else if (path.endsWith("/message_templates")) {
            String id = String.valueOf(++sequence);
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("id", id);
            t.put("name", body.get("name").asText());
            t.put("language", body.get("language").asText());
            t.put("category", body.get("category").asText());
            t.put("status", "PENDING");
            t.put("rejected_reason", "NONE");
            known.put(id, t);
            answer = Map.of("id", id, "status", "PENDING", "category", t.get("category"));
        } else {
            answer = Map.of("success", true);
        }
        byte[] bytes = mapper.writeValueAsBytes(answer);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
