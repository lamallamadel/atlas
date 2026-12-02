package com.example.backend.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MLModelVersion;
import com.example.backend.entity.MLPrediction;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.learning.ConversionScoreService.LevelOutcome;
import com.example.backend.learning.ConversionScoreService.Production;
import com.example.backend.learning.ConversionScoreService.ScoreView;
import com.example.backend.learning.ConversionScoreService.Status;
import com.example.backend.repository.MLModelVersionRepository;
import com.example.backend.repository.MLPredictionRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.service.ModelTrainingService;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Chances de conclure (phase 5). Le {@code ml-service} est remplacé par un double : on vérifie la
 * barrière de qualité côté plateforme, la notation des dossiers observables, ce que voit l'agent
 * selon le mode de l'agence, et la mesure des notes face à l'issue réelle.
 */
@BackendE2ETest
@TestPropertySource(properties = {"atlas.learning.min-samples=4", "atlas.learning.min-per-class=2"})
class ConversionScoreBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "score-agence";
    private static final String OFF_ORG = "score-arret";

    @MockitoBean private ConversionModelClient model;

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private ConversionScoreService scores;
    @Autowired private ModelTrainingService training;
    @Autowired private MLModelVersionRepository versions;
    @Autowired private MLPredictionRepository predictions;
    @Autowired private DossierOutcomeRepository outcomes;
    @Autowired private OrganizationRepository organizations;
    @Autowired private OrganizationSettingsRepository settings;
    @Autowired private ConversionFeatures features;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void agencies() {
        reset(model);
        agency(ORG, null);
        agency(OFF_ORG, "OFF");
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private void agency(String orgId, String mode) {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(orgId);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence " + orgId);
        organizations.save(o);
        if (mode != null) {
            setMode(orgId, mode);
        }
    }

    private void setMode(String orgId, String mode) {
        OrganizationSettings s = settings.findByOrgId(orgId).orElseGet(OrganizationSettings::new);
        s.setOrgId(orgId);
        Map<String, Object> all = new HashMap<>();
        all.put("learning", Map.of("conversionScore", mode));
        s.setSettings(all);
        settings.save(s);
    }

    private MLModelVersion activeModel(String version) {
        MLModelVersion v = new MLModelVersion();
        v.setOrgId(ModelTrainingService.PLATFORM);
        v.setVersion(version);
        v.setModelType("CalibratedRandomForest");
        v.setIsActive(true);
        v.setMetrics(new HashMap<>(Map.of("roc_auc", 0.78, "brier_skill", 0.12, "base_rate", 0.2)));
        v.setTrainedAt(LocalDateTime.now().minusDays(2));
        v.setActivatedAt(LocalDateTime.now().minusDays(2));
        return versions.save(v);
    }

    /** Dossier arrivé il y a {@code hoursAgo} heures. */
    private Dossier dossier(String orgId, int hoursAgo, DossierStatus status) {
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(orgId)
                        .withLeadName("Lead " + hoursAgo)
                        .withStatus(status)
                        .persist();
        entityManager.flush();
        jdbc.update(
                "UPDATE dossier SET created_at = ? WHERE id = ?",
                LocalDateTime.now().minusHours(hoursAgo),
                d.getId());
        entityManager.clear();
        return d;
    }

    private Map<String, Object> prediction(String version) {
        Map<String, Object> r = new HashMap<>();
        r.put("prediction", 0);
        r.put("conversion_probability", 0.42);
        r.put("confidence", 0.58);
        r.put("level", "HIGH");
        r.put("base_rate", 0.2);
        r.put("model_version", version);
        r.put("feature_version", features.version());
        r.put("recommended_action", "NURTURE");
        r.put(
                "feature_contributions",
                List.of(
                        Map.of(
                                "feature",
                                "appointments",
                                "value",
                                2.0,
                                "reference",
                                0.0,
                                "effect",
                                0.18),
                        Map.of(
                                "feature",
                                "first_contact_minutes",
                                "value",
                                2880.0,
                                "reference",
                                30.0,
                                "effect",
                                -0.09)));
        return r;
    }

    @Test
    void aModelThatFailsTheQualityGateIsKeptButNeverReplacesTheActiveOne() {
        for (int i = 0; i < 4; i++) {
            Dossier d = dossier(ORG, 200, i % 2 == 0 ? DossierStatus.WON : DossierStatus.LOST);
            DossierOutcomeEntity o = new DossierOutcomeEntity();
            o.setOrgId(ORG);
            o.setDossierId(d.getId());
            o.setOutcome(i % 2 == 0 ? DossierOutcomeEntity.WON : DossierOutcomeEntity.LOST);
            o.setDossierCreatedAt(LocalDateTime.now().minusDays(9));
            o.setClosedAt(LocalDateTime.now().minusDays(1));
            o.setDaysToClose(8);
            o.setLearnable(true);
            o.setFeatureVersion(features.version());
            o.setFeatures(new HashMap<>(Map.of("appointments", (double) (i % 2))));
            outcomes.save(o);
        }
        when(model.train(any()))
                .thenReturn(
                        Map.of(
                                "status",
                                "success",
                                "version",
                                "20261201",
                                "model_type",
                                "CalibratedRandomForest",
                                "metrics",
                                Map.of("roc_auc", 0.8, "brier_skill", 0.15, "base_rate", 0.5),
                                "gate",
                                Map.of("passed", true, "reasons", List.of()),
                                "training_data_size",
                                4))
                .thenReturn(
                        Map.of(
                                "status",
                                "rejected",
                                "version",
                                "20261202",
                                "metrics",
                                Map.of("roc_auc", 0.52, "brier_skill", -0.01),
                                "gate",
                                Map.of(
                                        "passed",
                                        false,
                                        "reasons",
                                        List.of("AUC 0.52 < 0.65", "Brier skill -0.01 < 0.05")),
                                "training_data_size",
                                4));

        MLModelVersion first = training.trainPlatformModel();
        MLModelVersion second = training.trainPlatformModel();

        assertThat(first.getIsActive()).isTrue();
        assertThat(first.getMetrics()).containsKey("gate");
        assertThat(second.getIsActive()).isFalse();
        assertThat(second.getNotes()).contains("AUC 0.52 < 0.65");
        assertThat(versions.findActiveModel(ModelTrainingService.PLATFORM))
                .get()
                .extracting(MLModelVersion::getVersion)
                .isEqualTo("20261201");

        ConversionScoreService.ModelStatus status = scores.modelStatus();
        assertThat(status.state()).isEqualTo("ACTIVE");
        assertThat(status.version()).isEqualTo("20261201");
        assertThat(status.auc()).isEqualTo(0.8);
        assertThat(status.lastRejected().version()).isEqualTo("20261202");
    }

    @Test
    void withoutAModelNothingIsScoredAndTheStatusSaysWhy() {
        dossier(ORG, 100, DossierStatus.NEW);
        assertThat(scores.scoreDue(LocalDateTime.now())).isZero();
        verify(model, never()).predict(any());
        assertThat(scores.modelStatus().state()).isEqualTo("NOT_ENOUGH_DATA");

        setMode(ORG, "ON");
        TenantContext.setOrgId(ORG);
        Dossier d = dossier(ORG, 100, DossierStatus.NEW);
        assertThat(scores.forDossier(d.getId()).status()).isEqualTo(Status.NO_MODEL);
    }

    @Test
    void scoresObservableOpenDossiersOfAgenciesThatAreNotOff() {
        activeModel("v1");
        when(model.predict(any())).thenReturn(prediction("v1"));
        Dossier old = dossier(ORG, 100, DossierStatus.NEW);
        Dossier young = dossier(ORG, 10, DossierStatus.NEW);
        Dossier closed = dossier(ORG, 100, DossierStatus.WON);
        Dossier stopped = dossier(OFF_ORG, 100, DossierStatus.NEW);

        // Agence en observation (par défaut) : notée sans rien montrer.
        assertThat(scores.scoreDue(LocalDateTime.now())).isEqualTo(1);
        assertThat(predictions.findTopByDossierIdOrderByPredictedAtDesc(old.getId())).isPresent();
        assertThat(predictions.findTopByDossierIdOrderByPredictedAtDesc(young.getId())).isEmpty();
        assertThat(predictions.findTopByDossierIdOrderByPredictedAtDesc(closed.getId())).isEmpty();
        assertThat(predictions.findTopByDossierIdOrderByPredictedAtDesc(stopped.getId())).isEmpty();
        // Note du jour : pas de nouvel appel.
        assertThat(scores.scoreDue(LocalDateTime.now())).isZero();
        verify(model, times(1)).predict(any());

        TenantContext.setOrgId(ORG);
        assertThat(scores.forDossier(old.getId()).status()).isEqualTo(Status.HIDDEN);
    }

    @Test
    void theAgentSeesTheScoreWithItsReasonsOnceTheAgencyShowsIt() {
        activeModel("v1");
        setMode(ORG, "ON");
        when(model.predict(any())).thenReturn(prediction("v1"));
        TenantContext.setOrgId(ORG);
        Dossier old = dossier(ORG, 100, DossierStatus.QUALIFIED);

        ScoreView v = scores.forDossier(old.getId());

        assertThat(v.status()).isEqualTo(Status.READY);
        assertThat(v.probability()).isEqualTo(0.42);
        assertThat(v.baseRate()).isEqualTo(0.2);
        assertThat(v.level()).isEqualTo("HIGH");
        assertThat(v.modelVersion()).isEqualTo("v1");
        assertThat(v.factors()).hasSize(2);
        assertThat(v.factors().get(0).direction()).isEqualTo("UP");
        assertThat(v.factors().get(0).label()).isEqualTo("2 rendez-vous pris (habituel : 0)");
        assertThat(v.factors().get(1).direction()).isEqualTo("DOWN");
        assertThat(v.factors().get(1).label())
                .isEqualTo("Premier contact après 2 j (habituel : 30 min)");
        // Deuxième affichage : la note du jour sert, pas de nouvel appel au modèle.
        scores.forDossier(old.getId());
        verify(model, times(1)).predict(any());

        Dossier young = dossier(ORG, 10, DossierStatus.NEW);
        ScoreView early = scores.forDossier(young.getId());
        assertThat(early.status()).isEqualTo(Status.TOO_EARLY);
        assertThat(early.availableAt()).isAfter(LocalDateTime.now().plusHours(60));

        assertThat(scores.forDossier(dossier(ORG, 100, DossierStatus.LOST).getId()).status())
                .isEqualTo(Status.CLOSED);
    }

    @Test
    void anUnreachableModelServiceShowsUnavailableInsteadOfAGuess() {
        activeModel("v1");
        setMode(ORG, "ON");
        when(model.predict(any())).thenThrow(new IllegalStateException("connexion refusée"));
        TenantContext.setOrgId(ORG);
        Dossier old = dossier(ORG, 100, DossierStatus.NEW);

        ScoreView v = scores.forDossier(old.getId());

        assertThat(v.status()).isEqualTo(Status.UNAVAILABLE);
        assertThat(v.probability()).isNull();
    }

    @Test
    void productionMeasureComparesScoresWithRealOutcomesFromFiveClosedDossiers() {
        for (int i = 0; i < 6; i++) {
            saveScored("HIGH", 0.7, i < 5 ? 1 : 0);
        }
        for (int i = 0; i < 6; i++) {
            saveScored("LOW", 0.1, i < 1 ? 1 : 0);
        }
        saveScored("MEDIUM", 0.3, 1);
        saveScored("MEDIUM", 0.3, 0);

        Production p = scores.production(ORG, 12);

        assertThat(p.closed()).isEqualTo(14);
        assertThat(p.brier()).isNotNull().isLessThan(p.brierBaseline());
        LevelOutcome high = p.levels().get(0);
        assertThat(high.level()).isEqualTo("HIGH");
        assertThat(high.closed()).isEqualTo(6);
        assertThat(high.winRate()).isEqualTo(0.833);
        assertThat(p.levels().get(2).winRate()).isEqualTo(0.167);
        // Moins de 5 dossiers clos : pas de taux.
        LevelOutcome medium = p.levels().get(1);
        assertThat(medium.closed()).isEqualTo(2);
        assertThat(medium.winRate()).isNull();
    }

    private void saveScored(String level, double probability, int outcome) {
        Dossier d = dossier(ORG, 300, outcome == 1 ? DossierStatus.WON : DossierStatus.LOST);
        MLPrediction p = new MLPrediction();
        p.setOrgId(ORG);
        p.setDossierId(d.getId());
        p.setModelVersion("v1");
        p.setPrediction(probability >= 0.5 ? 1 : 0);
        p.setConversionProbability(probability);
        p.setConfidence(0.6);
        p.setFeatureContributions(new HashMap<>(Map.of("level", level)));
        p.setPredictedAt(LocalDateTime.now().minusDays(5));
        p.setActualOutcome(outcome);
        p.setOutcomeRecordedAt(LocalDateTime.now().minusDays(1));
        predictions.save(p);
    }

    @Test
    void theDossierEndpointAnswersForTheAgencyOnly() throws Exception {
        Dossier d = dossier(ORG, 100, DossierStatus.NEW);
        mockMvc.perform(
                        get("/api/v1/dossiers/" + d.getId() + "/conversion-score")
                                .header("X-Org-Id", ORG)
                                .with(jwtWithRoles(ORG, "PRO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HIDDEN"));
        mockMvc.perform(
                        get("/api/v1/dossiers/" + d.getId() + "/conversion-score")
                                .header("X-Org-Id", OFF_ORG)
                                .with(jwtWithRoles(OFF_ORG, "PRO")))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        get("/api/v1/learning/conversion-score/report")
                                .header("X-Org-Id", ORG)
                                .with(jwtWithRoles(ORG, "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("SHADOW"))
                .andExpect(jsonPath("$.model.state").value("NOT_ENOUGH_DATA"))
                .andExpect(jsonPath("$.model.minSamples").value(4));
    }

    @Test
    void variablesAreDescribedInPlainFrench() {
        assertThat(ConversionScoreService.describe("first_contact_minutes", 4320.0, 30.0, 72))
                .isEqualTo("Aucun contact noté dans les 72 premières heures");
        assertThat(ConversionScoreService.describe("first_contact_minutes", 180.0, 30.0, 72))
                .isEqualTo("Premier contact après 3 h (habituel : 30 min)");
        assertThat(ConversionScoreService.describe("source:WEB", 1.0, 0.0, 72))
                .isEqualTo("Source : WEB");
        assertThat(ConversionScoreService.describe("log_price", Math.log1p(1_450_000), 0.0, 72))
                .isEqualTo("Prix du bien : 1 450 000 MAD");
        assertThat(ConversionScoreService.describe("arrived_off_hours", 1.0, 0.0, 72))
                .isEqualTo("Arrivé le soir, la nuit ou le dimanche");
    }
}
