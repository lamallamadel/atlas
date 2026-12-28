package com.example.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.BrainClientService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.publicapi.ApiEvent;
import com.example.backend.publicapi.ApiEvents;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.util.DbTime;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * SF-27, lot 3 : la file prépare critères et relances, une seule fois, et n'écrit rien sur le
 * dossier. Vraies transactions : l'agence d'essai est effacée après chaque test.
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AgentQueueBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-FILE-IA";
    private static final Map<String, Object> READ =
            Map.of(
                    "criteres",
                    Map.of("cities", List.of("Tanger"), "budget_max", 900000.0),
                    "preuves",
                    Map.of("cities", "à Tanger", "budget_max", "900 000 dh"),
                    "appuis",
                    Map.of(
                            "cities",
                            Map.of("source", "whatsapp", "regles", true, "contredit", false),
                            "budget_max",
                            Map.of("source", "whatsapp", "regles", false, "contredit", false)),
                    "moteur",
                    "regles");

    @MockitoBean private BrainClientService brain;
    @Autowired private AgentWorker worker;
    @Autowired private AgentQueue queue;
    @Autowired private AgencyStates agencies;
    @Autowired private DossierRepository dossiers;
    @Autowired private AnnonceRepository annonces;
    @Autowired private AnnonceDossierMatchRepository matches;
    @Autowired private JdbcTemplate jdbc;
    private Dossier dossier;

    @BeforeEach
    void seed() {
        agencies.active(ORG);
        agencies.aiOn(ORG);
        when(brain.extractCriteria(any())).thenReturn(Optional.of(READ));
        when(brain.generatePitch(any()))
                .thenReturn(Optional.of(Map.of("message", "Bonjour, le bien est libre.")));
        dossier = buyer("Je cherche un appartement à Tanger, 900 000 dh");
    }

    @AfterEach
    void erase() {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) ="
                                + " 'public'",
                        String.class);
        for (int pass = 0; pass < 6; pass++) {
            boolean blocked = false;
            for (String table : tables) {
                try {
                    jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", ORG);
                } catch (DataAccessException stillReferenced) {
                    blocked = true;
                }
            }
            if (!blocked) {
                return;
            }
        }
    }

    private Dossier buyer(String notes) {
        Dossier d = new Dossier();
        d.setOrgId(ORG);
        d.setCaseType("CRM_LEAD_BUY");
        d.setLeadName("Salma File");
        d.setLeadPhone("+212688" + System.nanoTime() % 1_000_000);
        d.setStatus(DossierStatus.QUALIFIED);
        d.setStatusCode("CRM_QUALIFIED");
        d.setNotes(notes);
        return dossiers.save(d);
    }

    private void message() {
        ApiEvents.emit(ORG, ApiEvent.MESSAGE_RECEIVED, Map.of("dossierId", dossier.getId()));
    }

    private static LocalDateTime later() {
        return LocalDateTime.now().plusMinutes(AgentWorker.GROUP_MINUTES + 1);
    }

    private List<String> tasks() {
        return jdbc.queryForList(
                "SELECT status || ':' || COALESCE(reason, '') FROM agent_task WHERE org_id = ?"
                        + " ORDER BY id",
                String.class,
                ORG);
    }

    private int proposals(String status) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_proposal WHERE org_id = ? AND status = ?",
                Integer.class,
                ORG,
                status);
    }

    private String base() {
        return "/api/v1/dossiers/" + dossier.getId() + "/ai-proposals";
    }

    @Test
    void twoCloseMessagesAreReadOnceAndTheAgentDecides() throws Exception {
        message();
        message();
        assertThat(tasks()).containsExactly("PENDING:");
        assertThat(worker.run(LocalDateTime.now())).as("groupés sur 10 minutes").isZero();
        assertThat(worker.run(later())).isEqualTo(1);
        verify(brain, times(1)).extractCriteria(any());
        assertThat(tasks()).containsExactly("DONE:Proposé");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM dossier WHERE id = ? AND search_criteria IS"
                                        + " NULL",
                                Integer.class,
                                dossier.getId()))
                .as("rien d'écrit sur le dossier")
                .isEqualTo(1);

        String body =
                mockMvc.perform(
                                get(base())
                                        .header(TENANT_HEADER, ORG)
                                        .with(asUser(ORG, "nadia", "AGENT")))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.enabled").value(true))
                        .andExpect(jsonPath("$.proposals[0].kind").value("CRITERIA"))
                        .andExpect(jsonPath("$.proposals[0].content.levels.cities").value("VERIFIED"))
                        .andExpect(
                                jsonPath("$.proposals[0].content.levels.budgetMax").value("LIKELY"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        Integer id = com.jayway.jsonpath.JsonPath.read(body, "$.proposals[0].id");
        mockMvc.perform(
                        post(base() + "/" + id + "/dismiss")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "nadia", "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decidedBy").value("nadia"));
        mockMvc.perform(
                        post(base() + "/" + id + "/accept")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "nadia", "AGENT")))
                .andExpect(status().isConflict());

        // Écartée : la même lecture ne revient pas.
        message();
        worker.run(later());
        assertThat(proposals("PROPOSED")).isZero();
    }

    @Test
    void anotherAgencyNeitherSeesNorDecides() throws Exception {
        message();
        worker.run(later());
        Long id =
                jdbc.queryForObject("SELECT id FROM ai_proposal WHERE org_id = ?", Long.class, ORG);
        for (var request :
                List.of(get(base()), post(base() + "/" + id + "/accept"), post(base() + "/" + id + "/dismiss"))) {
            mockMvc.perform(
                            request.header(TENANT_HEADER, "ORG-FILE-AUTRE")
                                    .with(asUser("ORG-FILE-AUTRE", "omar", "ADMIN")))
                    .andExpect(status().isNotFound());
        }
        assertThat(proposals("PROPOSED")).isEqualTo(1);
    }

    @Test
    void twoWorkersNeverTakeTheSameTask() throws Exception {
        queue.add(ORG, dossier.getId(), AgentQueue.Kind.READ_CRITERIA, LocalDateTime.now());
        Long id =
                jdbc.queryForObject("SELECT id FROM agent_task WHERE org_id = ?", Long.class, ORG);
        LocalDateTime now = LocalDateTime.now().plusSeconds(1);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(4)) {
            Callable<AgentQueue.Task> take =
                    () -> {
                        start.await();
                        return queue.lease(id, now);
                    };
            List<Future<AgentQueue.Task>> all =
                    List.of(pool.submit(take), pool.submit(take), pool.submit(take), pool.submit(take));
            start.countDown();
            int taken = 0;
            for (Future<AgentQueue.Task> f : all) {
                taken += f.get() == null ? 0 : 1;
            }
            assertThat(taken).isEqualTo(1);
        }
        assertThat(queue.due(now)).doesNotContain(id);
        assertThat(queue.lease(id, now.plusMinutes(11))).as("bail expiré : repris").isNotNull();
    }

    @Test
    void anOutageIsRetriedThenAbandoned() {
        when(brain.extractCriteria(any())).thenReturn(Optional.empty());
        LocalDateTime now = LocalDateTime.now();
        queue.add(ORG, dossier.getId(), AgentQueue.Kind.READ_CRITERIA, now);
        worker.run(now.plusSeconds(1));
        assertThat(tasks()).containsExactly("PENDING:Service d'IA indisponible");
        assertThat(worker.run(now.plusMinutes(2))).isZero();
        worker.run(now.plusMinutes(6));
        worker.run(now.plusMinutes(40));
        assertThat(tasks()).containsExactly("FAILED:Service d'IA indisponible");
        verify(brain, times(3)).extractCriteria(any());
    }

    @Test
    void theDailyLimitPostponesToTomorrow() {
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < 50; i++) {
            jdbc.update(
                    "INSERT INTO agent_task (org_id, dossier_id, kind, status, due_at, priority,"
                            + " attempts, called_at, created_at, updated_at) VALUES (?, ?,"
                            + " 'READ_CRITERIA', 'DONE', ?, 1, 1, ?, ?, ?)",
                    ORG,
                    dossier.getId(),
                    DbTime.toDb(now),
                    DbTime.toDb(now),
                    DbTime.toDb(now),
                    DbTime.toDb(now));
        }
        queue.add(ORG, dossier.getId(), AgentQueue.Kind.READ_CRITERIA, now);
        worker.run(now.plusSeconds(1));
        verify(brain, never()).extractCriteria(any());
        assertThat(tasks()).last().isEqualTo("PENDING:Plafond du jour atteint");
        worker.run(now.toLocalDate().plusDays(1).atTime(7, 1));
        verify(brain, times(1)).extractCriteria(any());
    }

    @Test
    void nothingLeavesForAnAgencySwitchedOffMeanwhileReadOnlyOrNeverOn() {
        message();
        agencies.ai(ORG, Map.of("generative", false));
        worker.run(later());
        assertThat(tasks()).containsExactly("DONE:IA coupée ou agence fermée");
        message();
        assertThat(tasks()).as("coupée : rien n'entre dans la file").hasSize(1);

        agencies.aiOn(ORG);
        message();
        agencies.readOnly(ORG);
        worker.run(later());
        assertThat(tasks()).last().isEqualTo("DONE:IA coupée ou agence fermée");
        verify(brain, never()).extractCriteria(any());
    }

    @Test
    void aLostDossierDropsItsTasksAndProposals() throws Exception {
        message();
        worker.run(later());
        assertThat(proposals("PROPOSED")).isEqualTo(1);
        message();
        mockMvc.perform(
                        patch("/api/v1/dossiers/" + dossier.getId() + "/status")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "nadia", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"statusCode\":\"CRM_CLOSED_LOST\",\"lossReason\":\"PRICE_TOO_HIGH\"}"))
                .andExpect(status().isOk());
        assertThat(proposals("PROPOSED")).isZero();
        assertThat(tasks()).last().isEqualTo("DONE:Dossier clos");
    }

    @Test
    void aSilentClientGetsADraftAboutThePropertyAlreadySent() {
        Annonce a = new Annonce();
        a.setOrgId(ORG);
        a.setTitle("Appartement File");
        a.setCity("Tanger");
        a.setPrice(new BigDecimal("850000"));
        a.setCurrency("MAD");
        a.setStatus(AnnonceStatus.PUBLISHED);
        a = annonces.save(a);
        AnnonceDossierMatch m = new AnnonceDossierMatch();
        m.setOrgId(ORG);
        m.setAnnonceId(a.getId());
        m.setDossierId(dossier.getId());
        m.setScore(80);
        m.setStatus("NEW");
        m.setPitchedAt(LocalDateTime.now().minusDays(5));
        matches.save(m);
        Object old = DbTime.toDb(LocalDateTime.now().minusDays(5));
        jdbc.update("UPDATE dossier SET created_at = ? WHERE id = ?", old, dossier.getId());
        jdbc.update("UPDATE activity SET created_at = ? WHERE org_id = ?", old, ORG);

        worker.queueSilentClients();
        worker.run(LocalDateTime.now().plusSeconds(1));
        verify(brain, times(1)).generatePitch(any());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT content FROM ai_proposal WHERE org_id = ? AND kind ="
                                        + " 'FOLLOW_UP'",
                                String.class,
                                ORG))
                .contains("le bien est libre");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM outbound_message WHERE org_id = ?",
                                Integer.class,
                                ORG))
                .as("rien n'est envoyé")
                .isZero();

        // Un seul brouillon par silence.
        worker.queueSilentClients();
        assertThat(tasks()).hasSize(1);

        // Annonce retirée : le brouillon n'a plus de sens.
        a = annonces.findById(a.getId()).orElseThrow();
        a.setStatus(AnnonceStatus.ARCHIVED);
        annonces.save(a);
        assertThat(proposals("PROPOSED")).isZero();
    }

    @Test
    void aReadingWithoutAnyCriterionProposesNothing() {
        when(brain.extractCriteria(any()))
                .thenReturn(
                        Optional.of(
                                Map.of("criteres", Map.of(), "preuves", Map.of(), "moteur", "x")));
        message();
        worker.run(later());
        assertThat(proposals("PROPOSED")).isZero();
        assertThat(tasks()).containsExactly("DONE:Rien de nouveau");
    }

    @Test
    void onlyWhatTheDossierDoesNotSayYetIsProposed() {
        assertThat(
                        AgentWorker.onlyNew(
                                Map.of(
                                        "cities",
                                        List.of("Tanger", "Tétouan"),
                                        "budgetMax",
                                        900000.0,
                                        "furnished",
                                        true),
                                Map.of("cities", List.of("Tanger"), "budgetMax", 900000)))
                .isEqualTo(Map.of("cities", List.of("Tétouan"), "furnished", true));
    }
}
