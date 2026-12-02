package com.example.backend.service;

import com.example.backend.entity.MLModelVersion;
import com.example.backend.learning.LearningDataService;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.MLModelVersionRepository;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.reactive.function.client.WebClient;

@Service
public class ModelTrainingService {

    private static final Logger log = LoggerFactory.getLogger(ModelTrainingService.class);

    /**
     * Le modèle de conversion est commun à la plateforme : le volume d'une agence ne suffit pas.
     */
    public static final String PLATFORM = "platform";

    private final MLModelVersionRepository modelVersionRepository;
    private final WebClient webClient;
    private final LearningDataService learningData;
    private final OrgScope orgScope;
    private final boolean trainingEnabled;

    public ModelTrainingService(
            MLModelVersionRepository modelVersionRepository,
            WebClient.Builder webClientBuilder,
            LearningDataService learningData,
            OrgScope orgScope,
            @Value("${ml.service.url:http://localhost:5000}") String mlServiceUrl,
            @Value("${ml.training.enabled:false}") boolean trainingEnabled) {
        this.modelVersionRepository = modelVersionRepository;
        this.learningData = learningData;
        this.orgScope = orgScope;
        this.trainingEnabled = trainingEnabled;
        this.webClient = webClientBuilder.baseUrl(mlServiceUrl).build();
    }

    /** Entraînement mensuel, seulement si activé et si le seuil d'exemples est atteint. */
    @Scheduled(cron = "${ml.training.cron:0 0 2 1 * ?}")
    public void scheduledTraining() {
        if (!trainingEnabled) {
            log.info("ML training is disabled, skipping scheduled training");
            return;
        }
        try {
            trainPlatformModel();
        } catch (Exception e) {
            log.error("Scheduled ML training failed: {}", e.getMessage(), e);
        }
    }

    /**
     * Entraîne le modèle commun sur les dossiers clos (gagné contre perdu) de toute la plateforme.
     * Renvoie {@code null} tant que le seuil n'est pas atteint.
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public MLModelVersion trainPlatformModel() {
        LearningDataService.DataQuality quality = learningData.forPlatform();
        if (!quality.readyToTrain()) {
            log.info(
                    "Not enough learning data yet: {} won and {} lost samples (need {} with {} per"
                            + " outcome)",
                    quality.learnableWon(),
                    quality.learnableLost(),
                    quality.minSamples(),
                    quality.minPerClass());
            return null;
        }
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("org_id", PLATFORM);
        requestBody.put("feature_version", quality.featureVersion());
        requestBody.put("samples", learningData.trainingSet());

        Map<String, Object> trainingResult =
                webClient
                        .post()
                        .uri("/api/v1/model/train")
                        .bodyValue(requestBody)
                        .retrieve()
                        .bodyToMono(Map.class)
                        .timeout(Duration.ofMinutes(30))
                        .block();
        if (trainingResult == null) {
            throw new IllegalStateException("Null response from ML training service");
        }
        String status = (String) trainingResult.get("status");
        if ("insufficient_data".equals(status)) {
            log.warn("ML service refused training: {}", trainingResult.get("message"));
            return null;
        }
        if (!"success".equals(status)) {
            throw new IllegalStateException("Training failed: " + trainingResult.get("error"));
        }

        return orgScope.unfiltered(
                () -> {
                    modelVersionRepository
                            .findActiveModel(PLATFORM)
                            .ifPresent(
                                    active -> {
                                        active.setIsActive(false);
                                        active.setDeactivatedAt(LocalDateTime.now());
                                        modelVersionRepository.save(active);
                                    });
                    MLModelVersion version = new MLModelVersion();
                    version.setOrgId(PLATFORM);
                    version.setVersion((String) trainingResult.get("version"));
                    version.setModelType("RandomForestClassifier");
                    version.setIsActive(true);
                    Object metrics = trainingResult.get("metrics");
                    if (metrics instanceof Map<?, ?> m) {
                        Map<String, Object> stored = new HashMap<>((Map<String, Object>) m);
                        stored.put("feature_version", quality.featureVersion());
                        version.setMetrics(stored);
                    }
                    Object size = trainingResult.get("training_data_size");
                    version.setTrainingDataSize(size instanceof Number n ? n.intValue() : null);
                    LocalDateTime now = LocalDateTime.now();
                    version.setTrainedAt(now);
                    version.setActivatedAt(now);
                    MLModelVersion saved = modelVersionRepository.save(version);
                    log.info(
                            "Platform conversion model {} trained on {} samples: {}",
                            saved.getVersion(),
                            size,
                            metrics);
                    return saved;
                });
    }

    @Transactional(readOnly = true)
    public List<MLModelVersion> getModelVersions(String orgId) {
        return orgScope.unfiltered(
                () -> modelVersionRepository.findByOrgIdOrderByTrainedAtDesc(orgId));
    }

    @Transactional
    public MLModelVersion rollbackToVersion(String orgId, String version) {
        return orgScope.unfiltered(() -> doRollback(orgId, version));
    }

    private MLModelVersion doRollback(String orgId, String version) {
        MLModelVersion targetVersion =
                modelVersionRepository
                        .findByVersionAndOrgId(version, orgId)
                        .orElseThrow(
                                () -> new RuntimeException("Version " + version + " not found"));

        try {
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("org_id", orgId);
            requestBody.put("version", version);

            Map<String, Object> result =
                    webClient
                            .post()
                            .uri("/api/v1/model/rollback")
                            .bodyValue(requestBody)
                            .retrieve()
                            .bodyToMono(Map.class)
                            .timeout(Duration.ofSeconds(10))
                            .block();

            if (result == null || !"success".equals(result.get("status"))) {
                throw new RuntimeException("Rollback failed on ML service");
            }

            modelVersionRepository
                    .findActiveModel(orgId)
                    .ifPresent(
                            activeModel -> {
                                activeModel.setIsActive(false);
                                activeModel.setDeactivatedAt(LocalDateTime.now());
                                activeModel.setUpdatedAt(LocalDateTime.now());
                                modelVersionRepository.save(activeModel);
                            });

            targetVersion.setIsActive(true);
            targetVersion.setActivatedAt(LocalDateTime.now());
            targetVersion.setUpdatedAt(LocalDateTime.now());

            MLModelVersion rolled = modelVersionRepository.save(targetVersion);

            log.info("Rolled back to model version {} for org {}", version, orgId);

            return rolled;

        } catch (Exception e) {
            log.error("Error rolling back model for org {}: {}", orgId, e.getMessage(), e);
            throw new RuntimeException("Failed to rollback model", e);
        }
    }

    @Transactional(readOnly = true)
    public MLModelVersion getActiveModel(String orgId) {
        return modelVersionRepository.findActiveModel(orgId).orElse(null);
    }

    public double predictNoShowProbability(
            String orgId, Long appointmentId, Map<String, Object> features) {
        log.debug(
                "Predicting no-show probability for appointment {} in org {}",
                appointmentId,
                orgId);

        MLModelVersion activeModel = getActiveModel(orgId);
        if (activeModel == null) {
            log.warn("No active model found for org {}. Returning default probability.", orgId);
            return 0.3;
        }

        try {
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("org_id", orgId);
            requestBody.put("appointment_id", appointmentId);
            requestBody.put("features", features);

            Map<String, Object> predictionResult =
                    webClient
                            .post()
                            .uri("/api/v1/model/predict/no-show")
                            .bodyValue(requestBody)
                            .retrieve()
                            .bodyToMono(Map.class)
                            .timeout(Duration.ofSeconds(5))
                            .block();

            if (predictionResult == null) {
                log.warn(
                        "Null response from ML prediction service for appointment {}",
                        appointmentId);
                return 0.3;
            }

            Object probabilityObj = predictionResult.get("probability");
            if (probabilityObj instanceof Number) {
                double probability = ((Number) probabilityObj).doubleValue();
                log.debug(
                        "Predicted no-show probability for appointment {}: {}",
                        appointmentId,
                        probability);
                return probability;
            }

            log.warn(
                    "Invalid probability format in prediction response for appointment {}",
                    appointmentId);
            return 0.3;

        } catch (Exception e) {
            log.error(
                    "Error predicting no-show probability for appointment {}: {}",
                    appointmentId,
                    e.getMessage(),
                    e);
            return 0.3;
        }
    }
}
