package com.example.backend.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.AnnonceAnalysisService;
import com.example.backend.brain.BrainClientService;
import com.example.backend.brain.dto.FraudResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceAnalysis;
import com.example.backend.repository.AnnonceRepository;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Analyses lancées à l'enregistrement, avec de vraies validations en base : elles trouvent
 * l'annonce et leur résultat est enregistré.
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ListingAnalysisBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "org-analyse";

    @Autowired private AnnonceRepository annonces;
    @Autowired private AnnonceAnalysisService analyses;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactions;
    @MockitoBean private BrainClientService brain;
    private Long id;

    @AfterEach
    void nettoyer() {
        if (id != null) {
            annonces.deleteById(id);
        }
    }

    private JsonNode call(MockHttpServletRequestBuilder request) throws Exception {
        return objectMapper.readTree(
                mockMvc.perform(
                                request.header(TENANT_HEADER, ORG)
                                        .with(asUser(ORG, "agent-1", "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON))
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    @Test
    void leRisqueDeFraudeEstCalculeApresLEnregistrementEtVisibleSurLaFiche() throws Exception {
        FraudResponse fraud = new FraudResponse();
        fraud.setScoreFraude(60);
        fraud.setStatut("FRAUDULEUX");
        fraud.setAlertes(List.of("Prix au m² très bas"));
        when(brain.analyzeFraud(any())).thenReturn(Optional.of(fraud));

        id =
                call(post("/api/v1/annonces")
                                .content(
                                        "{\"title\":\"Riad à rénover\",\"type\":\"SALE\",\"city\":\"Tanger\",\"price\":300000,\"surface\":180}"))
                        .get("id")
                        .asLong();
        JsonNode sheet = null;
        for (int i = 0; i < 50 && (sheet == null || !sheet.get("toCheck").asBoolean()); i++) {
            Thread.sleep(100);
            sheet = call(get("/api/v1/annonces/" + id));
        }
        assertThat(sheet.get("toCheck").asBoolean()).isTrue();
        assertThat(sheet.get("fraudScore").asInt()).isEqualTo(60);
        assertThat(call(get("/api/v1/annonces?toCheck=true")).get("totalElements").asInt())
                .isEqualTo(1);
    }

    private void annonce() throws Exception {
        id =
                call(post("/api/v1/annonces")
                                .content(
                                        "{\"title\":\"Appartement\",\"type\":\"SALE\",\"city\":\"Tanger\"}"))
                        .get("id")
                        .asLong();
    }

    @Test
    void uneAnalyseNeModifiePasLaFicheDeLAgent() throws Exception {
        annonce();
        String before =
                jdbc.queryForObject(
                        "SELECT CAST(updated_at AS VARCHAR) || updated_by FROM annonce WHERE id = ?",
                        String.class,
                        id);

        analyses.update(id, row -> row.setFraud(60, "FRAUDULEUX", List.of("Prix très bas")));

        assertThat(
                        jdbc.queryForObject(
                                "SELECT CAST(updated_at AS VARCHAR) || updated_by FROM annonce"
                                        + " WHERE id = ?",
                                String.class,
                                id))
                .isEqualTo(before);
        Annonce read = annonces.findById(id).orElseThrow();
        assertThat(read.isToCheck()).isTrue();
        assertThat(read.getFraudAlertes()).containsExactly("Prix très bas");
    }

    @Test
    void deuxAnalysesSimultaneesGardentChacuneLeurResultat() throws Exception {
        annonce();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var runs = new ArrayList<Future<?>>();
            for (Consumer<AnnonceAnalysis> change :
                    List.<Consumer<AnnonceAnalysis>>of(
                            row -> row.setScore(81),
                            row -> row.setDuplicate(999L, 97.0, "DOUBLON_CERTAIN"))) {
                runs.add(
                        pool.submit(
                                () -> {
                                    start.await();
                                    analyses.update(id, change);
                                    return null;
                                }));
            }
            start.countDown();
            for (Future<?> run : runs) {
                run.get(20, TimeUnit.SECONDS);
            }
        }

        Annonce read = annonces.findById(id).orElseThrow();
        assertThat(read.getAiScore()).isEqualTo(81);
        assertThat(read.getDuplicateOfId()).isEqualTo(999L);
        assertThat(read.isToCheck()).isTrue();
    }

    @Test
    void lAgentQuiEnregistreNEffacePasUneAnalyseArriveeEntreTemps() throws Exception {
        annonce();
        try (var pool = Executors.newSingleThreadExecutor()) {
            new TransactionTemplate(transactions)
                    .executeWithoutResult(
                            s -> {
                                Annonce open = annonces.findById(id).orElseThrow();
                                try {
                                    pool.submit(
                                                    () ->
                                                            analyses.update(
                                                                    id,
                                                                    row ->
                                                                            row.setFraud(
                                                                                    60,
                                                                                    "FRAUDULEUX",
                                                                                    List.of())))
                                            .get(20, TimeUnit.SECONDS);
                                } catch (Exception e) {
                                    throw new IllegalStateException(e);
                                }
                                open.setTitle("Appartement rénové");
                                annonces.save(open);
                            });
        }

        Annonce read = annonces.findById(id).orElseThrow();
        assertThat(read.getTitle()).isEqualTo("Appartement rénové");
        assertThat(read.getFraudStatut()).isEqualTo("FRAUDULEUX");
        assertThat(read.isToCheck()).isTrue();
    }
}
