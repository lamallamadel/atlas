package com.example.backend.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MLPrediction;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MLPredictionRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Données d'apprentissage : issue des dossiers clos, variables figées à l'horizon, rattrapage, mise
 * à jour des prédictions et indicateur de qualité.
 */
@BackendE2ETest
class DossierOutcomeBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-LEARN";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private DossierOutcomeService service;
    @Autowired private DossierOutcomeRepository outcomes;
    @Autowired private LearningDataService quality;
    @Autowired private DossierRepository dossiers;
    @Autowired private MLPredictionRepository predictions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    @BeforeEach
    void tenant() {
        TenantContext.setOrgId(ORG);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private Dossier dossier(DossierStatus status, Long annonceId) {
        return testDataBuilder
                .dossierBuilder()
                .withOrgId(ORG)
                .withAnnonceId(annonceId)
                .withLeadName("Lead apprentissage")
                .withSource(DossierSource.WEB)
                .withStatus(status)
                .persist();
    }

    private void message(Dossier d, MessageDirection direction, LocalDateTime at) {
        testDataBuilder
                .messageBuilder()
                .withOrgId(ORG)
                .withDossier(d)
                .withDirection(direction)
                .withTimestamp(at)
                .persist();
    }

    /** Recule la date d'arrivée du dossier (colonne non modifiable par JPA). */
    private Dossier arrivedAt(Dossier d, LocalDateTime createdAt) {
        jdbc.update("UPDATE dossier SET created_at = ? WHERE id = ?", createdAt, d.getId());
        entityManager.flush();
        entityManager.clear();
        return dossiers.findById(d.getId()).orElseThrow();
    }

    @Test
    void record_freezesFeaturesAtTheHorizon_andUpdatesThePrediction() {
        Annonce annonce =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle("Appartement Malabata")
                        .withType(AnnonceType.SALE)
                        .withPrice(new BigDecimal("1200000"))
                        .withPhotos()
                        .persist();
        Dossier d = dossier(DossierStatus.WON, annonce.getId());
        d.setWonReason("PRICE_AGREED");
        d = dossiers.save(d);
        LocalDateTime created = d.getCreatedAt();
        message(d, MessageDirection.INBOUND, created.plusMinutes(5));
        message(d, MessageDirection.OUTBOUND, created.plusMinutes(30));
        // Après l'horizon de 72 h : ne doit pas compter.
        message(d, MessageDirection.INBOUND, created.plusHours(80));
        testDataBuilder.appointmentBuilder().withOrgId(ORG).withDossier(d).persist();

        MLPrediction p = new MLPrediction();
        p.setOrgId(ORG);
        p.setDossierId(d.getId());
        p.setModelVersion("test");
        p.setPrediction(0);
        p.setPredictedAt(LocalDateTime.now());
        predictions.save(p);

        DossierOutcomeEntity o = service.record(d, created.plusDays(12));

        assertThat(o.getOutcome()).isEqualTo("WON");
        assertThat(o.getReasonCode()).isEqualTo("PRICE_AGREED");
        assertThat(o.getDaysToClose()).isEqualTo(12);
        assertThat(o.isLearnable()).isTrue();
        assertThat(o.getFeatureVersion()).isEqualTo("v2-h72");
        Map<String, Double> f = o.getFeatures();
        assertThat(f)
                .containsEntry("contacted_in_window", 1.0)
                .containsEntry("first_contact_minutes", 30.0)
                .containsEntry("inbound_messages", 1.0)
                .containsEntry("outbound_messages", 1.0)
                .containsEntry("appointments", 1.0)
                .containsEntry("has_property", 1.0)
                .containsEntry("source:WEB", 1.0)
                .containsKey("log_price");
        assertThat(f.get("photo_count")).isPositive();
        assertThat(f).doesNotContainKey("market_activity_score");

        MLPrediction updated =
                predictions.findTopByDossierIdOrderByPredictedAtDesc(d.getId()).orElseThrow();
        assertThat(updated.getActualOutcome()).isEqualTo(1);
        assertThat(updated.getOutcomeRecordedAt()).isNotNull();

        // Une seule ligne par dossier : un nouvel enregistrement la réécrit.
        service.record(d, created.plusDays(13));
        assertThat(
                        outcomes.findAll().stream()
                                .filter(x -> x.getDossierId().equals(o.getDossierId())))
                .hasSize(1);
    }

    @Test
    void record_withoutContact_capsTheResponseDelayAtTheHorizon() {
        Dossier d = dossier(DossierStatus.LOST, null);
        DossierOutcomeEntity o = service.record(d, d.getCreatedAt().plusDays(5));
        assertThat(o.getOutcome()).isEqualTo("LOST");
        assertThat(o.getReasonCode()).isNull();
        assertThat(o.getFeatures())
                .containsEntry("contacted_in_window", 0.0)
                .containsEntry("first_contact_minutes", 72.0 * 60)
                .containsEntry("has_property", 0.0);
    }

    @Test
    void closedBeforeTheHorizon_isCountedButNotLearnable() {
        Dossier d = dossier(DossierStatus.LOST, null);
        DossierOutcomeEntity o = service.record(d, d.getCreatedAt().plusHours(3));
        assertThat(o.isLearnable()).isFalse();
        assertThat(o.getFeatures()).isEmpty();
        assertThat(quality.trainingSet()).noneMatch(s -> s.features().isEmpty());
    }

    @Test
    void reconcile_backfillsClosedDossiers_andDropsReopenedOnes() {
        Dossier lost = dossier(DossierStatus.LOST, null);
        lost.setLossReason("PRICE_TOO_HIGH");
        dossiers.save(lost);
        Dossier won =
                arrivedAt(dossier(DossierStatus.WON, null), LocalDateTime.now().minusDays(20));
        Dossier open = dossier(DossierStatus.QUALIFIED, null);

        DossierOutcomeService.ReconcileResult r = service.reconcile(5);

        assertThat(r.recorded()).isGreaterThanOrEqualTo(2);
        assertThat(outcomes.findByDossierId(lost.getId()))
                .hasValueSatisfying(
                        o -> {
                            assertThat(o.getOutcome()).isEqualTo("LOST");
                            assertThat(o.getReasonCode()).isEqualTo("PRICE_TOO_HIGH");
                            assertThat(o.isLearnable()).isFalse();
                        });
        // Clos sans historique : la date de mise à jour fait foi, bien après l'horizon.
        assertThat(outcomes.findByDossierId(won.getId()))
                .hasValueSatisfying(o -> assertThat(o.isLearnable()).isTrue());
        assertThat(outcomes.findByDossierId(open.getId())).isEmpty();
        assertThat(quality.trainingSet())
                .anyMatch(s -> s.label() == 1 && s.features().containsKey("source:WEB"));

        // Le dossier gagné est rouvert : son issue disparaît au rattrapage suivant.
        Dossier reopened = dossiers.findById(won.getId()).orElseThrow();
        reopened.setStatus(DossierStatus.QUALIFIED);
        dossiers.saveAndFlush(reopened);
        assertThat(service.reconcile(5).removed()).isGreaterThanOrEqualTo(1);
        assertThat(outcomes.findByDossierId(won.getId())).isEmpty();
        // Rien de nouveau à rattraper.
        assertThat(service.reconcile(5).recorded()).isZero();
    }

    @Test
    void dataQuality_forTheAgency_countsReasonsAndSamples() throws Exception {
        Dossier withReason = dossier(DossierStatus.LOST, null);
        withReason.setLossReason("NO_FINANCING");
        dossiers.save(withReason);
        dossier(DossierStatus.WON, null);
        dossier(DossierStatus.NEW, null);
        service.reconcile(5);

        mockMvc.perform(
                        get("/api/v1/learning/data-quality")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtWithRoles(ORG, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closed").value(2))
                .andExpect(jsonPath("$.won").value(1))
                .andExpect(jsonPath("$.lost").value(1))
                .andExpect(jsonPath("$.withReason").value(1))
                .andExpect(jsonPath("$.reasonCoverage").value(0.5))
                .andExpect(jsonPath("$.recorded").value(2))
                .andExpect(jsonPath("$.closedBeforeHorizon").value(2))
                .andExpect(jsonPath("$.readyToTrain").value(false))
                .andExpect(jsonPath("$.featureVersion").value("v2-h72"));

        mockMvc.perform(
                        get("/api/v1/learning/data-quality")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtWithRoles(ORG, "PRO")))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        post("/api/v1/admin/learning/reconcile")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtWithRoles(ORG, "ADMIN")))
                .andExpect(status().isForbidden());
    }
}
