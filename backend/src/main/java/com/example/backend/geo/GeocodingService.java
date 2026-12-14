package com.example.backend.geo;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.text.Normalizer;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Adresse → points candidats. Rien n'est enregistré : l'agent choisit, puis sauve l'annonce. */
@Service
public class GeocodingService {

    private final NominatimClient client;
    private final Cache<String, List<NominatimClient.Candidate>> cache =
            Caffeine.newBuilder().maximumSize(2_000).expireAfterWrite(Duration.ofDays(1)).build();

    public GeocodingService(NominatimClient client) {
        this.client = client;
    }

    public List<NominatimClient.Candidate> search(String address, String city) {
        String q = join(address, city);
        if (q.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "ADDRESS_REQUIRED: saisissez une adresse ou une ville");
        }
        String key = Normalizer.normalize(q, Normalizer.Form.NFD).toLowerCase(Locale.ROOT);
        List<NominatimClient.Candidate> hit = cache.getIfPresent(key);
        if (hit != null) {
            return hit;
        }
        try {
            List<NominatimClient.Candidate> found = client.search(q);
            cache.put(key, found);
            return found;
        } catch (NominatimClient.UnavailableException e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "GEOCODING_UNAVAILABLE: " + e.getMessage());
        }
    }

    private static String join(String address, String city) {
        String a = address == null ? "" : address.trim();
        String c = city == null ? "" : city.trim();
        return (a + (a.isEmpty() || c.isEmpty() ? "" : ", ") + c).trim();
    }
}
