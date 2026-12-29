package com.example.backend.branding;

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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Domaines propres déclarés chez Cloudflare for SaaS (SF-13, EX-MB-005) : Cloudflare reçoit le
 * trafic du domaine de l'agence (son CNAME vise le nom réglé dans {@code
 * atlas.custom-domains.cname-target}), émet et renouvelle le certificat, puis passe la requête au
 * serveur d'Atlas comme pour son propre domaine.
 *
 * <p>Appels utilisés : création d'un nom d'hôte personnalisé (validation du certificat par HTTP),
 * recherche par nom (un nom déjà déclaré n'est pas recréé) et suppression. Le jeton (permission «
 * SSL and Certificates : Edit » sur la zone) et les réponses ne sont jamais journalisés.
 */
@Component
public class CloudflareCustomHostnames {

    private static final Logger log = LoggerFactory.getLogger(CloudflareCustomHostnames.class);

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String zoneId;
    private final String apiToken;
    private String baseUrl;

    public CloudflareCustomHostnames(
            @Value(
                            "${atlas.custom-domains.tls.cloudflare.api-url:https://api.cloudflare.com/client/v4}")
                    String baseUrl,
            @Value("${atlas.custom-domains.tls.cloudflare.zone-id:}") String zoneId,
            @Value("${atlas.custom-domains.tls.cloudflare.api-token:}") String apiToken) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.zoneId = zoneId == null ? "" : zoneId.trim();
        this.apiToken = apiToken == null ? "" : apiToken.trim();
    }

    /** Pour les tests : faux serveur Cloudflare. */
    void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    /** Vrai quand la zone et le jeton sont réglés. */
    public boolean configured() {
        return !zoneId.isEmpty() && !apiToken.isEmpty();
    }

    /**
     * Déclare le domaine et renvoie l'identifiant que Cloudflare lui donne ; reprend celui d'une
     * déclaration déjà faite pour ce nom.
     */
    public String register(String domain) {
        String existing = find(domain);
        if (existing != null) {
            return existing;
        }
        Map<String, Object> body =
                Map.of("hostname", domain, "ssl", Map.of("method", "http", "type", "dv"));
        JsonNode r = call("POST", "/custom_hostnames", body);
        String id = r.path("result").path("id").asText("");
        if (id.isEmpty()) {
            throw new IllegalStateException("Cloudflare n'a pas renvoyé d'identifiant");
        }
        return id;
    }

    /** Retire la déclaration (et le certificat qu'elle porte). Rien pour une référence vide. */
    public void unregister(String reference) {
        if (reference == null || reference.isBlank()) {
            return;
        }
        call("DELETE", "/custom_hostnames/" + encode(reference), null);
    }

    private String find(String domain) {
        JsonNode r = call("GET", "/custom_hostnames?hostname=" + encode(domain), null);
        for (JsonNode h : r.path("result")) {
            if (domain.equalsIgnoreCase(h.path("hostname").asText(""))) {
                String id = h.path("id").asText("");
                return id.isEmpty() ? null : id;
            }
        }
        return null;
    }

    private JsonNode call(String method, String path, Object body) {
        if (!configured()) {
            throw new IllegalStateException(
                    "Cloudflare : zone ou jeton absent (ATLAS_CLOUDFLARE_ZONE_ID,"
                            + " ATLAS_CLOUDFLARE_API_TOKEN)");
        }
        try {
            HttpRequest.Builder b =
                    HttpRequest.newBuilder(URI.create(baseUrl + "/zones/" + encode(zoneId) + path))
                            .timeout(Duration.ofSeconds(20))
                            .header("Authorization", "Bearer " + apiToken)
                            .header("Content-Type", "application/json");
            b =
                    body == null
                            ? b.method(method, HttpRequest.BodyPublishers.noBody())
                            : b.method(
                                    method,
                                    HttpRequest.BodyPublishers.ofString(
                                            json.writeValueAsString(body)));
            HttpResponse<String> res = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 404 && "DELETE".equals(method)) {
                return json.createObjectNode();
            }
            if (res.statusCode() / 100 != 2) {
                log.warn("Cloudflare a répondu {} à {} {}", res.statusCode(), method, path);
                throw new IllegalStateException("Cloudflare a répondu " + res.statusCode());
            }
            return json.readTree(res.body() == null || res.body().isBlank() ? "{}" : res.body());
        } catch (IOException e) {
            throw new IllegalStateException("Cloudflare injoignable : " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Appel à Cloudflare interrompu", e);
        }
    }

    private static String encode(String v) {
        return URLEncoder.encode(v, StandardCharsets.UTF_8);
    }
}
