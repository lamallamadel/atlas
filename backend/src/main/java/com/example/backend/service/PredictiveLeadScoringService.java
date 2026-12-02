package com.example.backend.service;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.MLPrediction;
import com.example.backend.learning.ConversionFeatures;
import com.example.backend.repository.MLPredictionRepository;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.reactive.function.client.WebClient;

@Service
public class PredictiveLeadScoringService {

    private static final Logger log = LoggerFactory.getLogger(PredictiveLeadScoringService.class);

    private final MLPredictionRepository predictionRepository;
    private final ConversionFeatures conversionFeatures;
    private final WebClient webClient;

    public PredictiveLeadScoringService(
            MLPredictionRepository predictionRepository,
            ConversionFeatures conversionFeatures,
            WebClient.Builder webClientBuilder,
            @Value("${ml.service.url:http://localhost:5000}") String mlServiceUrl) {
        this.predictionRepository = predictionRepository;
        this.conversionFeatures = conversionFeatures;
        this.webClient = webClientBuilder.baseUrl(mlServiceUrl).build();
    }

    /**
     * Prédit l'issue d'un dossier avec le modèle commun, à partir des mêmes variables que
     * l'entraînement ({@link ConversionFeatures}). Un dossier plus jeune que l'horizon n'est pas
     * encore prédictible.
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public MLPrediction predictLeadConversion(Dossier dossier) {
        if (!conversionFeatures.observable(dossier, LocalDateTime.now())) {
            throw new IllegalStateException(
                    "Dossier "
                            + dossier.getId()
                            + " is younger than the "
                            + conversionFeatures.horizonHours()
                            + " h observation horizon");
        }
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("org_id", ModelTrainingService.PLATFORM);
        requestBody.put("feature_version", conversionFeatures.version());
        requestBody.put("features", conversionFeatures.extract(dossier));

        try {
            Map<String, Object> result =
                    webClient
                            .post()
                            .uri("/api/v1/predict")
                            .bodyValue(requestBody)
                            .retrieve()
                            .bodyToMono(Map.class)
                            .timeout(Duration.ofSeconds(10))
                            .block();
            if (result == null) {
                throw new IllegalStateException("Null response from ML service");
            }

            MLPrediction prediction = new MLPrediction();
            prediction.setDossierId(dossier.getId());
            prediction.setOrgId(dossier.getOrgId());
            prediction.setModelVersion(String.valueOf(result.get("model_version")));
            prediction.setPrediction(((Number) result.get("prediction")).intValue());
            prediction.setConversionProbability(
                    ((Number) result.get("conversion_probability")).doubleValue());
            prediction.setConfidence(((Number) result.get("confidence")).doubleValue());
            prediction.setRecommendedAction((String) result.get("recommended_action"));
            Map<String, Object> details = new HashMap<>();
            details.put("level", result.get("level"));
            details.put("feature_version", result.get("feature_version"));
            details.put("top", result.get("feature_contributions"));
            prediction.setFeatureContributions(details);
            prediction.setPredictedAt(LocalDateTime.now());

            MLPrediction saved = predictionRepository.save(prediction);
            log.info(
                    "ML prediction for dossier {}: probability={}, level={}",
                    dossier.getId(),
                    saved.getConversionProbability(),
                    result.get("level"));
            return saved;
        } catch (Exception e) {
            log.error(
                    "Error getting ML prediction for dossier {}: {}",
                    dossier.getId(),
                    e.getMessage(),
                    e);
            throw new RuntimeException("Failed to get ML prediction", e);
        }
    }

    @Transactional(readOnly = true)
    public MLPrediction getLatestPrediction(Long dossierId) {
        return predictionRepository
                .findTopByDossierIdOrderByPredictedAtDesc(dossierId)
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<MLPrediction> getPredictionHistory(Long dossierId) {
        return predictionRepository.findByDossierIdOrderByPredictedAtDesc(dossierId);
    }

    public Map<String, Object> getFeatureImportance(String orgId) {
        try {
            return webClient
                    .get()
                    .uri(
                            uriBuilder ->
                                    uriBuilder
                                            .path("/api/v1/model/feature-importance")
                                            .queryParam("org_id", orgId)
                                            .build())
                    .retrieve()
                    .bodyToMono(Map.class)
                    .timeout(Duration.ofSeconds(10))
                    .block();
        } catch (Exception e) {
            log.error("Error getting feature importance: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to get feature importance", e);
        }
    }

    public Map<String, Object> getModelInfo(String orgId) {
        try {
            return webClient
                    .get()
                    .uri(
                            uriBuilder ->
                                    uriBuilder
                                            .path("/api/v1/model/info")
                                            .queryParam("org_id", orgId)
                                            .build())
                    .retrieve()
                    .bodyToMono(Map.class)
                    .timeout(Duration.ofSeconds(10))
                    .block();
        } catch (Exception e) {
            log.error("Error getting model info: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to get model info", e);
        }
    }

    @Transactional
    public void recordActualOutcome(Long dossierId, Integer outcome) {
        MLPrediction prediction =
                predictionRepository
                        .findTopByDossierIdOrderByPredictedAtDesc(dossierId)
                        .orElse(null);

        if (prediction != null) {
            prediction.setActualOutcome(outcome);
            prediction.setOutcomeRecordedAt(LocalDateTime.now());
            prediction.setUpdatedAt(LocalDateTime.now());
            predictionRepository.save(prediction);

            log.info("Recorded actual outcome for dossier {}: {}", dossierId, outcome);
        }
    }
}
