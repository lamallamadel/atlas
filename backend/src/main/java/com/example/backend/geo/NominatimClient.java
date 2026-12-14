package com.example.backend.geo;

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
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Recherche d'adresse OpenStreetMap (Nominatim), sans SDK. La politique d'usage du service exige un
 * identifiant d'application (en-tête User-Agent, sans donnée de l'agence) et une requête par
 * seconde au plus. Les adresses recherchées ne sont jamais journalisées.
 */
@Component
public class NominatimClient {

    public record Candidate(
            String label, double latitude, double longitude, String district, String city) {}

    /** Service absent, désactivé ou en erreur : on ne devine jamais une position. */
    public static class UnavailableException extends RuntimeException {
        public UnavailableException(String message) {
            super(message);
        }
    }

    private static final long MIN_INTERVAL_MS = 1100;
    private static final long MAX_WAIT_MS = 2500;

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final boolean enabled;
    private final String countryCodes;
    private String baseUrl;
    private long nextSlot;

    public NominatimClient(
            @Value("${atlas.geocoding.enabled:true}") boolean enabled,
            @Value("${atlas.geocoding.base-url:https://nominatim.openstreetmap.org}")
                    String baseUrl,
            @Value("${atlas.geocoding.country-codes:ma}") String countryCodes) {
        this.enabled = enabled;
        this.baseUrl = baseUrl;
        this.countryCodes = countryCodes;
    }

    /** Pour les tests : faux Nominatim. */
    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public List<Candidate> search(String query) {
        if (!enabled) {
            throw new UnavailableException("La recherche d'adresse n'est pas activée.");
        }
        throttle();
        String url =
                baseUrl
                        + "/search?format=jsonv2&addressdetails=1&limit=5&countrycodes="
                        + URLEncoder.encode(countryCodes, StandardCharsets.UTF_8)
                        + "&q="
                        + URLEncoder.encode(query, StandardCharsets.UTF_8);
        HttpRequest request =
                HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(8))
                        .header("User-Agent", "atlas-crm-geocoder/1.0")
                        .header("Accept", "application/json")
                        .GET()
                        .build();
        try {
            HttpResponse<String> r = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) {
                throw new UnavailableException("La recherche d'adresse a échoué.");
            }
            JsonNode root = json.readTree(r.body());
            List<Candidate> out = new ArrayList<>();
            for (JsonNode n : root) {
                double lat = Double.parseDouble(n.path("lat").asText());
                double lon = Double.parseDouble(n.path("lon").asText());
                JsonNode a = n.path("address");
                String district = first(a, "suburb", "neighbourhood", "city_district", "quarter");
                String city = first(a, "city", "town", "village", "municipality");
                out.add(new Candidate(n.path("display_name").asText(), lat, lon, district, city));
            }
            return out;
        } catch (IOException | NumberFormatException e) {
            throw new UnavailableException("La recherche d'adresse a échoué.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UnavailableException("La recherche d'adresse a été interrompue.");
        }
    }

    private static String first(JsonNode a, String... keys) {
        for (String k : keys) {
            String v = a.path(k).asText("");
            if (!v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    /**
     * Réserve le prochain créneau sans tenir de verrou pendant l'attente ; au-delà de {@link
     * #MAX_WAIT_MS} d'attente, la recherche est refusée (503) plutôt que d'immobiliser un fil. La
     * limite vaut pour cette instance : plusieurs instances partagent le quota de Nominatim.
     */
    private void throttle() {
        long now = System.currentTimeMillis();
        long slot;
        synchronized (this) {
            slot = Math.max(now, nextSlot);
            if (slot - now > MAX_WAIT_MS) {
                throw new UnavailableException(
                        "Trop de recherches d'adresse en même temps, réessayez dans un instant.");
            }
            nextSlot = slot + MIN_INTERVAL_MS;
        }
        long wait = slot - now;
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new UnavailableException("La recherche d'adresse a été interrompue.");
            }
        }
    }
}
