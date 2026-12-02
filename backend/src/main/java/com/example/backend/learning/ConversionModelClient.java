package com.example.backend.learning;

import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Appels au {@code ml-service} pour le modèle de conversion : entraînement et prédiction. Isolé ici
 * pour que les tests remplacent le service par un double.
 */
@Component
public class ConversionModelClient {

    private final WebClient webClient;

    public ConversionModelClient(
            WebClient.Builder webClientBuilder,
            @Value("${ml.service.url:http://localhost:5000}") String mlServiceUrl) {
        this.webClient = webClientBuilder.baseUrl(mlServiceUrl).build();
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> train(Map<String, Object> body) {
        return webClient
                .post()
                .uri("/api/v1/model/train")
                .bodyValue(body)
                .retrieve()
                .bodyToMono(Map.class)
                .timeout(Duration.ofMinutes(30))
                .block();
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> predict(Map<String, Object> body) {
        return webClient
                .post()
                .uri("/api/v1/predict")
                .bodyValue(body)
                .retrieve()
                .bodyToMono(Map.class)
                .timeout(Duration.ofSeconds(10))
                .block();
    }
}
