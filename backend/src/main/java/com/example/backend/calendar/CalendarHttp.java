package com.example.backend.calendar;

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

/** Appels HTTP communs aux fournisseurs d'agenda. Jetons et réponses jamais journalisés. */
final class CalendarHttp {

    static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private CalendarHttp() {}

    static String form(Map<String, String> params) {
        return params.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(Collectors.joining("&"));
    }

    static String enc(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }

    static JsonNode postForm(String url, Map<String, String> params) {
        HttpRequest req =
                HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(20))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form(params)))
                        .build();
        return send(req, true);
    }

    static JsonNode call(
            String method,
            String url,
            String accessToken,
            Object body,
            Map<String, String> headers) {
        HttpRequest.Builder b =
                HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(20))
                        .header("Authorization", "Bearer " + accessToken);
        headers.forEach(b::header);
        try {
            if (body == null) {
                b.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                b.header("Content-Type", "application/json")
                        .method(
                                method,
                                HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
            }
        } catch (IOException e) {
            throw new CalendarProvider.ProviderException("Requête illisible.");
        }
        return send(b.build(), false);
    }

    /** Raisons Google d'un 403 qui est une limite de débit, pas un refus d'accès. */
    static boolean rateLimited(String body) {
        return body != null
                && (body.contains("rateLimitExceeded")
                        || body.contains("userRateLimitExceeded")
                        || body.contains("RATE_LIMIT_EXCEEDED"));
    }

    /** En-tête {@code Retry-After} en secondes ; une date ou une valeur illisible est ignorée. */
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
            throw new CalendarProvider.ProviderException("Fournisseur d'agenda injoignable.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CalendarProvider.ProviderException("Appel interrompu.");
        }
        int s = r.statusCode();
        // Limite de débit : 429, ou 403 « rateLimitExceeded » chez Google. Panne passagère, jamais
        // un accès retiré (EX-INT-008, R-INT-08).
        if (s == 429 || (s == 403 && rateLimited(r.body()))) {
            throw new CalendarProvider.ProviderException(
                    "RATE_LIMITED", retryAfter(r.headers().firstValue("Retry-After").orElse(null)));
        }
        // Jeton refusé, ou « invalid_grant » au renouvellement : accès retiré.
        if (s == 401
                || s == 403
                || (tokenEndpoint && s == 400 && r.body().contains("invalid_grant"))) {
            throw new CalendarProvider.AuthException("Accès à l'agenda refusé par le fournisseur.");
        }
        if (s == 404 || s == 410) {
            return null;
        }
        if (s >= 300) {
            throw new CalendarProvider.ProviderException(
                    "Le fournisseur d'agenda a répondu " + s + ".", null, s);
        }
        if (r.body() == null || r.body().isBlank()) {
            return JSON.createObjectNode();
        }
        try {
            return JSON.readTree(r.body());
        } catch (IOException e) {
            throw new CalendarProvider.ProviderException("Réponse illisible du fournisseur.");
        }
    }
}
