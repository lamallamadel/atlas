package com.example.backend.learning;

import com.example.backend.brain.BrainProperties;
import java.time.Duration;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Appels au {@code brain} pour les modèles entraînés par Atlas (ADR 0014) : entraînement,
 * prédiction, versions. Seul client de ces routes, pour que les tests le remplacent par un double.
 */
@Component
public class ConversionModelClient {

    private static final Duration SHORT = Duration.ofSeconds(10);

    private final WebClient webClient;

    public ConversionModelClient(WebClient.Builder webClientBuilder, BrainProperties brain) {
        this.webClient =
                webClientBuilder
                        .clone()
                        .baseUrl(brain.getConversion().getBaseUrl())
                        .defaultHeader("X-API-Key", brain.getConversion().getApiKey())
                        // Le jeu d'entraînement et ses mesures dépassent les 256 Ko par défaut.
                        .codecs(c -> c.defaultCodecs().maxInMemorySize(4 * 1024 * 1024))
                        .build();
    }

    public Map<String, Object> train(Map<String, Object> body) {
        return post("/api/v1/model/train", body, Duration.ofMinutes(30));
    }

    public Map<String, Object> predict(Map<String, Object> body) {
        return post("/api/v1/predict", body, SHORT);
    }

    /** Modèle d'absences, à côté du modèle gagné / perdu (SF-27, A17). */
    public Map<String, Object> trainNoShow(Map<String, Object> body) {
        return post("/api/v1/model/train/no-show", body, Duration.ofMinutes(30));
    }

    public Map<String, Object> predictNoShow(Map<String, Object> body) {
        return post("/api/v1/model/predict/no-show", body, SHORT);
    }

    public Map<String, Object> rollback(String orgId, String version) {
        return post("/api/v1/model/rollback", Map.of("org_id", orgId, "version", version), SHORT);
    }

    public Map<String, Object> info(String orgId) {
        return get("/api/v1/model/info", orgId);
    }

    public Map<String, Object> featureImportance(String orgId) {
        return get("/api/v1/model/feature-importance", orgId);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> post(String path, Map<String, Object> body, Duration timeout) {
        return webClient
                .post()
                .uri(path)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(Map.class)
                .timeout(timeout)
                .block();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> get(String path, String orgId) {
        return webClient
                .get()
                .uri(uri -> uri.path(path).queryParam("org_id", orgId).build())
                .retrieve()
                .bodyToMono(Map.class)
                .timeout(SHORT)
                .block();
    }
}
