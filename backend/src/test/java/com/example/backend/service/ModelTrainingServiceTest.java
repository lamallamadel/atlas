package com.example.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.entity.MLModelVersion;
import com.example.backend.learning.LearningDataService;
import com.example.backend.learning.LearningDataService.DataQuality;
import com.example.backend.learning.LearningDataService.Sample;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.MLModelVersionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.reactive.MockClientHttpRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;

/** Entraînement du modèle commun : seuil d'exemples, contenu envoyé, version enregistrée. */
class ModelTrainingServiceTest {

    private final MLModelVersionRepository versions = mock(MLModelVersionRepository.class);
    private final LearningDataService learningData = mock(LearningDataService.class);
    private final OrgScope orgScope = mock(OrgScope.class);
    private final AtomicReference<String> sentUrl = new AtomicReference<>();
    private final AtomicReference<String> sentBody = new AtomicReference<>();
    private ModelTrainingService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(orgScope.unfiltered(any()))
                .thenAnswer(inv -> ((Supplier<Object>) inv.getArgument(0)).get());
        when(versions.save(any())).thenAnswer(inv -> inv.getArgument(0));
        WebClient.Builder builder =
                WebClient.builder()
                        .exchangeFunction(
                                request -> {
                                    sentUrl.set(request.url().toString());
                                    MockClientHttpRequest captured =
                                            new MockClientHttpRequest(
                                                    request.method(), request.url());
                                    return request.body()
                                            .insert(captured, context())
                                            .then(
                                                    reactor.core.publisher.Mono.defer(
                                                            captured::getBodyAsString))
                                            .map(
                                                    body -> {
                                                        sentBody.set(body);
                                                        return response();
                                                    });
                                });
        com.example.backend.brain.BrainProperties brain =
                new com.example.backend.brain.BrainProperties();
        brain.getConversion().setBaseUrl("http://brain:8000");
        brain.getConversion().setApiKey("cle");
        service =
                new ModelTrainingService(
                        versions,
                        learningData,
                        orgScope,
                        new com.example.backend.learning.ConversionModelClient(builder, brain),
                        true);
    }

    private static org.springframework.web.reactive.function.BodyInserter.Context context() {
        ExchangeStrategies strategies = ExchangeStrategies.withDefaults();
        return new org.springframework.web.reactive.function.BodyInserter.Context() {
            @Override
            public List<org.springframework.http.codec.HttpMessageWriter<?>> messageWriters() {
                return strategies.messageWriters();
            }

            @Override
            public Optional<org.springframework.http.server.reactive.ServerHttpRequest>
                    serverRequest() {
                return Optional.empty();
            }

            @Override
            public Map<String, Object> hints() {
                return Map.of();
            }
        };
    }

    private static ClientResponse response() {
        return ClientResponse.create(HttpStatus.OK)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .body(
                        "{\"status\":\"success\",\"version\":\"20261202\",\"training_data_size\":320,"
                                + "\"metrics\":{\"roc_auc\":0.74,\"brier_score\":0.19}}")
                .build();
    }

    private static DataQuality quality(long won, long lost, boolean ready) {
        return new DataQuality(
                won + lost,
                won,
                lost,
                won + lost,
                1.0,
                won + lost,
                0,
                won,
                lost,
                300,
                30,
                ready,
                "v2-h72",
                72);
    }

    @Test
    void belowTheThreshold_nothingIsSent() {
        when(learningData.forPlatform()).thenReturn(quality(12, 40, false));

        assertThat(service.trainPlatformModel()).isNull();
        assertThat(sentUrl.get()).isNull();
        verify(versions, never()).save(any());
    }

    @Test
    void aboveTheThreshold_sendsWonVsLostSamples_andActivatesThePlatformVersion() throws Exception {
        when(learningData.forPlatform()).thenReturn(quality(120, 200, true));
        when(learningData.trainingSet())
                .thenReturn(
                        List.of(
                                new Sample(Map.of("appointments", 1.0), 1),
                                new Sample(Map.of("appointments", 0.0), 0)));
        MLModelVersion previous = new MLModelVersion();
        previous.setIsActive(true);
        when(versions.findActiveModel(ModelTrainingService.PLATFORM))
                .thenReturn(Optional.of(previous));

        MLModelVersion saved = service.trainPlatformModel();

        assertThat(sentUrl.get()).isEqualTo("http://brain:8000/api/v1/model/train");
        JsonNode body = new ObjectMapper().readTree(sentBody.get());
        assertThat(body.get("org_id").asText()).isEqualTo("platform");
        assertThat(body.get("feature_version").asText()).isEqualTo("v2-h72");
        assertThat(body.get("samples")).hasSize(2);
        assertThat(body.get("samples").get(0).get("label").asInt()).isEqualTo(1);

        assertThat(previous.getIsActive()).isFalse();
        assertThat(saved.getOrgId()).isEqualTo("platform");
        assertThat(saved.getIsActive()).isTrue();
        assertThat(saved.getTrainingDataSize()).isEqualTo(320);
        assertThat(saved.getMetrics()).containsEntry("feature_version", "v2-h72");
    }
}
