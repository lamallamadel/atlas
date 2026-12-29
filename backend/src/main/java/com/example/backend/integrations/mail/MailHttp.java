package com.example.backend.integrations.mail;

import com.example.backend.integrations.connections.IntegrationAuthException;
import com.example.backend.integrations.connections.IntegrationConnector;
import com.example.backend.integrations.connections.IntegrationTransientException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Appels HTTP de Gmail et d'Outlook, sans SDK. Lecture seule en dehors des jetons (R-MEL-03).
 * Erreurs traduites pour le socle : accès retiré ({@link IntegrationAuthException}), panne ou
 * limite de débit ({@link IntegrationTransientException}). Jetons et contenus jamais journalisés.
 */
final class MailHttp {

    static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** Réponse 404 ou 410 : l'objet n'existe pas (ou plus) chez l'éditeur. */
    static final class Gone extends RuntimeException {
        Gone() {
            super("absent chez l'éditeur", null, false, false);
        }
    }

    private MailHttp() {}

    static String form(Map<String, String> params) {
        return params.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(Collectors.joining("&"));
    }

    static String enc(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8).replace("+", "%20");
    }

    static IntegrationConnector.Tokens tokens(String url, Map<String, String> params, String old) {
        HttpRequest req =
                HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(20))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form(params)))
                        .build();
        JsonNode r = send(req, true);
        if (r == null || r.path("access_token").asText("").isEmpty()) {
            throw new IntegrationTransientException(
                    "UNEXPECTED_RESPONSE", "Jeton d'accès absent de la réponse.");
        }
        String refresh = r.path("refresh_token").asText("");
        return new IntegrationConnector.Tokens(
                r.path("access_token").asText(),
                refresh.isEmpty() ? old : refresh,
                r.path("expires_in").asLong(3600),
                r.path("scope").asText(""));
    }

    /** GET ; {@code null} si l'objet est absent (404, 410). */
    static JsonNode get(String url, String accessToken, String... headers) {
        HttpRequest.Builder b =
                HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(30))
                        .header("Authorization", "Bearer " + accessToken)
                        .header("Accept", "application/json")
                        .GET();
        for (int i = 0; i + 1 < headers.length; i += 2) {
            b.header(headers[i], headers[i + 1]);
        }
        return send(b.build(), false);
    }

    /** Raisons Google d'un 403 qui est une limite de débit, pas un refus d'accès. */
    static boolean rateLimited(String body) {
        return body != null
                && (body.contains("rateLimitExceeded")
                        || body.contains("userRateLimitExceeded")
                        || body.contains("RATE_LIMIT_EXCEEDED")
                        || body.contains("RESOURCE_EXHAUSTED")
                        || body.contains("ApplicationThrottled")
                        || body.contains("MailboxConcurrency"));
    }

    static Duration retryAfter(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        try {
            long seconds = Long.parseLong(header.trim());
            return seconds > 0 ? Duration.ofSeconds(Math.min(seconds, 86_400)) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static JsonNode send(HttpRequest req, boolean tokenEndpoint) {
        HttpResponse<String> r;
        try {
            r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IntegrationTransientException("UNREACHABLE", "Éditeur injoignable.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IntegrationTransientException("INTERRUPTED", "Appel interrompu.");
        }
        int s = r.statusCode();
        if (s == 429 || ((s == 403 || s == 503) && rateLimited(r.body()))) {
            throw new IntegrationTransientException(
                    "HTTP_429",
                    "Limite de débit de l'éditeur.",
                    retryAfter(r.headers().firstValue("Retry-After").orElse(null)));
        }
        if (s == 401
                || s == 403
                || (tokenEndpoint
                        && s == 400
                        && r.body() != null
                        && r.body().contains("invalid_grant"))) {
            throw new IntegrationAuthException("Accès à la boîte e-mail refusé par l'éditeur.");
        }
        if (s == 404 || s == 410) {
            throw new Gone();
        }
        if (s >= 300) {
            throw new IntegrationTransientException(
                    "HTTP_" + s, "La messagerie a répondu " + s + ".");
        }
        if (r.body() == null || r.body().isBlank()) {
            return JSON.createObjectNode();
        }
        try {
            return JSON.readTree(r.body());
        } catch (IOException e) {
            throw new IntegrationTransientException(
                    "UNEXPECTED_RESPONSE", "Réponse illisible de la messagerie.");
        }
    }
}
