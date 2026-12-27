package com.example.backend.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.owner.PlatformAlertSender;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import com.example.backend.util.DbTime;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Assistant Atlas IA, étape 4 : tâches programmées. Chacun active les siennes ; la page est écrite
 * sans modèle à partir de ses données seulement, envoyée une fois par jour ou par rendez-vous,
 * rangée dans ses conversations, avec notification et e-mail s'il le veut.
 */
@BackendE2ETest
class AssistantSchedulesBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-SCHED-A";
    private static final String B = "ORG-SCHED-B";
    private static final String BASE = "/api/v1/assistant/schedules";
    private static final ZoneId MOROCCO = ZoneId.of("Africa/Casablanca");

    @MockitoBean private PlatformAlertSender mail;
    @Autowired private AssistantSchedules schedules;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager em;

    private Dossier late;
    private Dossier ofOmar;
    private Dossier ofB;

    /** Un lundi prochain, en semaine, à l'heure du Maroc. */
    private LocalDate monday;

    @BeforeEach
    void seed() {
        monday = LocalDate.now(MOROCCO).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        late =
                data.dossierBuilder()
                        .withOrgId(A)
                        .withLeadName("Karim Idrissi")
                        .withStatus(DossierStatus.QUALIFYING)
                        .persist();
        ofOmar =
                data.dossierBuilder()
                        .withOrgId(A)
                        .withLeadName("Client de Omar")
                        .withStatus(DossierStatus.QUALIFYING)
                        .persist();
        ofB =
                data.dossierBuilder()
                        .withOrgId(B)
                        .withLeadName("Client de B")
                        .withStatus(DossierStatus.QUALIFYING)
                        .persist();
        em.flush();
        jdbc.update(
                "UPDATE dossier SET assigned_to = 'nadia' WHERE id IN (?, ?)",
                late.getId(),
                ofB.getId());
        jdbc.update("UPDATE dossier SET assigned_to = 'omar' WHERE id = ?", ofOmar.getId());
        jdbc.update(
                "DELETE FROM activity WHERE dossier_id IN (?, ?, ?)",
                late.getId(),
                ofOmar.getId(),
                ofB.getId());
        // Créés il y a un mois (heure UTC en base, comme Hibernate l'écrit).
        jdbc.update(
                "UPDATE dossier SET created_at = ? WHERE id IN (?, ?, ?)",
                LocalDateTime.now().minusMonths(1),
                late.getId(),
                ofOmar.getId(),
                ofB.getId());
        em.clear();
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String sub, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private void enable(String org, String sub, String kind) throws Exception {
        send(as(put(BASE + "/" + kind), org, sub, "AGENT"), Map.of("enabled", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
        jdbc.update(
                "UPDATE assistant_schedule SET user_email = ? WHERE user_id = ? AND org_id = ?",
                sub + "@agence.test",
                sub,
                org);
        em.flush();
        em.clear();
    }

    private ZonedDateTime at(LocalDate day, int hour, int minute) {
        return day.atTime(LocalTime.of(hour, minute)).atZone(MOROCCO);
    }

    private List<Map<String, Object>> conversationsOf(String org, String user) {
        return jdbc.queryForList(
                "SELECT c.id, c.title, m.content FROM assistant_conversation c JOIN assistant_message m"
                        + " ON m.conversation_id = c.id WHERE c.org_id = ? AND c.user_id = ? ORDER BY c.id",
                org,
                user);
    }

    @Test
    void eachPersonSeesTheirTasks_offUntilTheyTurnThemOn_weekForManagersOnly() throws Exception {
        JsonNode agent =
                objectMapper.readTree(
                        mockMvc.perform(as(get(BASE), A, "nadia", "AGENT"))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        assertThat(agent.findValuesAsText("kind")).containsExactly("BRIEF", "VISITES", "RELANCES");
        assertThat(agent.findValues("enabled")).noneMatch(JsonNode::asBoolean);
        assertThat(agent.get(0).get("when").asText()).isEqualTo("En semaine à 8 h 00");

        mockMvc.perform(as(get(BASE), A, "sara", "MANAGER"))
                .andExpect(jsonPath("$.length()").value(4));
        send(as(put(BASE + "/SEMAINE"), A, "nadia", "AGENT"), Map.of("enabled", true))
                .andExpect(status().isForbidden());
        send(as(put(BASE + "/INVENTEE"), A, "nadia", "AGENT"), Map.of("enabled", true))
                .andExpect(status().isNotFound());

        enable(A, "nadia", "BRIEF");
        mockMvc.perform(as(get(BASE), A, "omar", "AGENT"))
                .andExpect(jsonPath("$[0].enabled").value(false));
    }

    @Test
    void theMorningBriefGoesOutOnceOnWeekdaysWithTheUsersOwnData() throws Exception {
        enable(A, "nadia", "BRIEF");
        LocalDateTime tenLocal =
                at(monday, 10, 0).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        data.appointmentBuilder()
                .withOrgId(A)
                .withDossier(late)
                .withTimeRange(tenLocal, tenLocal.plusHours(1))
                .withLocation("Malabata")
                .withAssignedTo("nadia")
                .persist();
        em.flush();

        assertThat(schedules.runDue(at(monday, 7, 55))).as("avant 8 h").isZero();
        assertThat(schedules.runDue(at(monday, 8, 5))).isEqualTo(1);
        assertThat(schedules.runDue(at(monday, 8, 10))).as("une fois par jour").isZero();
        assertThat(schedules.runDue(at(monday.minusDays(1), 8, 5))).as("dimanche").isZero();

        List<Map<String, Object>> conv = conversationsOf(A, "nadia");
        assertThat(conv).hasSize(1);
        assertThat((String) conv.get(0).get("title")).startsWith("Brief du lundi");
        assertThat((String) conv.get(0).get("content"))
                .contains(
                        "**Rendez-vous aujourd’hui**",
                        String.format("%02dh00", tenLocal.getHour())
                                + " avec [Karim Idrissi](/pro/dossiers/"
                                + late.getId()
                                + "), Malabata")
                .contains("**À relancer**", "Karim Idrissi")
                .doesNotContain("Client de Omar", "Client de B", "+212");
        assertThat(conversationsOf(A, "omar")).isEmpty();

        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM notification WHERE org_id = ? AND recipient = 'nadia' AND action_url LIKE"
                                        + " '/pro/assistant?conversation=%'",
                                Integer.class, A))
                .isOne();
        verify(mail)
                .send(
                        argThat(
                                a ->
                                        "nadia@agence.test".equals(a.email())
                                                && a.subject().startsWith("Atlas IA : Brief")
                                                && !a.text().contains("**")
                                                && a.linkUrl()
                                                        .contains("/pro/assistant?conversation=")));
    }

    @Test
    void noEmailWhenTheyDontWantIt_nothingWhenTheSkillOrModuleIsOff() throws Exception {
        enable(A, "nadia", "BRIEF");
        send(as(put(BASE + "/BRIEF"), A, "nadia", "AGENT"), Map.of("enabled", true, "email", false))
                .andExpect(jsonPath("$.email").value(false));

        send(
                        as(put("/api/v1/assistant/skills/BRIEF_DU_MATIN"), A, "admin", "ADMIN"),
                        Map.of("enabled", false))
                .andExpect(status().isOk());
        assertThat(schedules.runDue(at(monday, 8, 5))).as("compétence coupée").isZero();
        mockMvc.perform(as(get(BASE), A, "nadia", "AGENT"))
                .andExpect(jsonPath("$[0].available").value(false));
        send(as(post(BASE + "/BRIEF/run"), A, "nadia", "AGENT"), Map.of())
                .andExpect(status().isConflict());

        send(
                        as(put("/api/v1/assistant/skills/BRIEF_DU_MATIN"), A, "admin", "ADMIN"),
                        Map.of("enabled", true))
                .andExpect(status().isOk());
        agencies.moduleOff(A, Feature.MODULE_ASSISTANT);
        assertThat(schedules.runDue(at(monday, 8, 5))).as("module coupé").isZero();
        agencies.moduleOn(A, Feature.MODULE_ASSISTANT);

        assertThat(schedules.runDue(at(monday, 8, 5))).isEqualTo(1);
        verify(mail, never()).send(any());
    }

    @Test
    void aVisitIsPreparedAboutAnHourBefore() throws Exception {
        enable(A, "nadia", "VISITES");
        Annonce villa =
                data.annonceBuilder()
                        .withOrgId(A)
                        .withTitle("Villa Achakar")
                        .withCity("Tanger")
                        .persist();
        jdbc.update(
                "UPDATE dossier SET annonce_id = ?, notes = 'Financement accordé.' WHERE id = ?",
                villa.getId(),
                late.getId());
        ZonedDateTime visit = at(monday, 15, 0);
        LocalDateTime local = visit.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        data.appointmentBuilder()
                .withOrgId(A)
                .withDossier(late)
                .withTimeRange(local, local.plusHours(1))
                .withAssignedTo("nadia")
                .persist();
        em.flush();
        em.clear();

        assertThat(schedules.runDue(visit.minusMinutes(30))).as("trop tard pour préparer").isZero();
        assertThat(schedules.runDue(visit.minusMinutes(120))).as("trop tôt").isZero();
        assertThat(schedules.runDue(visit.minusMinutes(60))).isEqualTo(1);
        assertThat(schedules.runDue(visit.minusMinutes(55)))
                .as("une fois par rendez-vous")
                .isZero();

        Map<String, Object> c = conversationsOf(A, "nadia").get(0);
        // Heure de l'application : celle de la machine, comme partout ailleurs.
        assertThat((String) c.get("title"))
                .isEqualTo(
                        "Visite avec Karim Idrissi à " + String.format("%02dh00", local.getHour()));
        assertThat((String) c.get("content"))
                .contains(
                        "[Karim Idrissi](/pro/dossiers/" + late.getId() + ")",
                        "[Villa Achakar](/pro/annonces/" + villa.getId() + "), Tanger",
                        "Financement accordé.");
    }

    @Test
    void followUpsWithNothingLateSendNothing() throws Exception {
        enable(A, "omar", "RELANCES");
        // Dossier d'Omar créé une heure avant l'envoi : rien n'est en retard.
        jdbc.update(
                "UPDATE dossier SET created_at = ? WHERE id = ?",
                DbTime.toDb(
                        at(monday, 17, 0)
                                .withZoneSameInstant(ZoneId.systemDefault())
                                .toLocalDateTime()),
                ofOmar.getId());
        assertThat(schedules.runDue(at(monday, 18, 5))).isZero();
        assertThat(conversationsOf(A, "omar")).isEmpty();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM assistant_schedule_run WHERE org_id = ?",
                                Integer.class,
                                A))
                .as("le jour est noté")
                .isOne();
    }

    @Test
    void runNowGivesThePageToItsAuthorOnly() throws Exception {
        JsonNode r =
                objectMapper.readTree(
                        send(as(post(BASE + "/BRIEF/run"), A, "nadia", "AGENT"), Map.of())
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        long id = r.get("conversationId").asLong();
        mockMvc.perform(as(get("/api/v1/assistant/conversations/" + id), A, "nadia", "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].role").value("ASSISTANT"));
        mockMvc.perform(as(get("/api/v1/assistant/conversations/" + id), A, "omar", "AGENT"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(get("/api/v1/assistant/conversations/" + id), B, "nadia", "AGENT"))
                .andExpect(status().isNotFound());
        verify(mail, never()).send(any());

        send(as(post(BASE + "/VISITES/run"), A, "nadia", "AGENT"), Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").doesNotExist())
                .andExpect(
                        jsonPath("$.message")
                                .value("Aucun rendez-vous dans les 24 prochaines heures."));
    }

    @Test
    void theWeekInFiguresCountsTheAgencyOnly() throws Exception {
        send(as(put(BASE + "/SEMAINE"), A, "sara", "MANAGER"), Map.of("enabled", true))
                .andExpect(status().isOk());
        jdbc.update(
                "UPDATE dossier SET created_at = ? WHERE id IN (?, ?, ?)",
                monday.minusDays(3).atTime(10, 0),
                late.getId(),
                ofOmar.getId(),
                ofB.getId());
        assertThat(schedules.runDue(at(monday, 9, 5))).isEqualTo(1);
        assertThat((String) conversationsOf(A, "sara").get(0).get("content"))
                .contains(
                        "Dossiers reçus : **2** (semaine d’avant : 0)", "[Rapports](/pro/reports)");
    }
}
