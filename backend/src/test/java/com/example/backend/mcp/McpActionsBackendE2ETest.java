package com.example.backend.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.ReminderStrategy;
import com.example.backend.oauthapps.OAuthApp;
import com.example.backend.publicapi.ApiIdempotencyRepository;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.service.AppointmentReminderScheduler;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;

/** SF-29, lot 2 : écrire en interne depuis un assistant (EX-MCP-008, CA-MCP-003). */
@BackendE2ETest
class McpActionsBackendE2ETest extends McpTestSupport {

    private static final String ORG = "ORG-MCP-ACTIONS";
    private static final String AUTHOR = "Nadia Agent via « Claude »";
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private TaskRepository tasks;
    @Autowired private AppointmentRepository appointments;
    @Autowired private ActivityRepository activities;
    @Autowired private OutboundMessageRepository messages;
    @Autowired private ApiIdempotencyRepository repeats;
    @Autowired private AppointmentReminderScheduler reminders;
    @Autowired private AgencyStates states;
    @Autowired private EntityManager entityManager;

    private Jwt agent;

    @BeforeEach
    void connect() {
        OAuthApp app = claude(ORG);
        agent = agent(app);
    }

    private void fresh() {
        entityManager.flush();
        entityManager.clear();
    }

    private Dossier dossier(String assignee) {
        Dossier d =
                data.dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Client Action")
                        .withLeadPhone("+212661000111")
                        .persist();
        d.setAssignedTo(assignee);
        dossiers.save(d);
        fresh();
        return d;
    }

    private JsonNode ok(String tool, String arguments) throws Exception {
        JsonNode r = result(agent, tool, arguments);
        fresh();
        assertThat(r.path("isError").asBoolean()).as(r.toString()).isFalse();
        return r.path("structuredContent");
    }

    private String refused(String tool, String arguments) throws Exception {
        JsonNode r = result(agent, tool, arguments);
        fresh();
        assertThat(r.path("isError").asBoolean()).as(r.toString()).isTrue();
        return r.path("structuredContent").path("erreur").asText();
    }

    private static String at(LocalDateTime t) {
        return t.format(MINUTE);
    }

    private static String appointment(Long dossier, LocalDateTime start) {
        return "{\"dossier_id\":" + dossier + ",\"debut\":\"" + at(start) + "\",\"lieu\":\"Agence\"}";
    }

    private List<TaskEntity> myTasks() {
        return tasks.findAll().stream().filter(t -> ORG.equals(t.getOrgId())).toList();
    }

    @Test
    void noToolSendsMessagesNorChangesStatus() throws Exception {
        assertThat(toolNames(agent))
                .containsExactlyInAnyOrder(
                        "chercher_dossiers",
                        "lire_dossier",
                        "mes_relances",
                        "biens_pour_client",
                        "chercher_biens",
                        "agenda",
                        "creer_tache",
                        "creer_rendez_vous",
                        "ajouter_note",
                        "creer_lead");
        for (JsonNode tool : body(list(agent)).path("result").path("tools")) {
            assertThat(tool.path("annotations").path("readOnlyHint").asBoolean())
                    .as(tool.path("name").asText())
                    .isEqualTo(
                            !tool.path("name").asText().matches("creer_.*|ajouter_note"));
        }
    }

    @Test
    void eachActionWritesWithTheMemberAndAssistantName() throws Exception {
        Dossier d = dossier("membre-1");
        JsonNode task =
                ok(
                        "creer_tache",
                        "{\"titre\":\"Rappeler\",\"echeance\":\"2030-01-05 09:00\",\"dossier_id\":"
                                + d.getId()
                                + "}");
        TaskEntity t = tasks.findById(task.path("id").asLong()).orElseThrow();
        assertThat(t.getAssignedTo()).isEqualTo("membre-1");
        assertThat(t.getCreatedBy()).isEqualTo(AUTHOR);
        assertThat(t.getDueDate()).isEqualTo(LocalDateTime.of(2030, 1, 5, 9, 0));
        assertThat(task.path("lien").asText()).startsWith(addresses.appUrl() + "/pro/dossiers/");

        LocalDateTime start = OpenSlot.in(3, 10);
        JsonNode rdv = ok("creer_rendez_vous", appointment(d.getId(), start));
        AppointmentEntity a = appointments.findById(rdv.path("id").asLong()).orElseThrow();
        assertThat(a.getCreatedBy()).isEqualTo(AUTHOR);
        assertThat(a.getEndTime()).isEqualTo(start.plusHours(1));

        ok("ajouter_note", "{\"dossier_id\":" + d.getId() + ",\"texte\":\"Vu ce matin\"}");
        assertThat(activities.findAll())
                .anySatisfy(
                        n -> {
                            assertThat(n.getContent()).isEqualTo("Vu ce matin");
                            assertThat(n.getCreatedBy()).isEqualTo(AUTHOR);
                        });

        JsonNode lead =
                ok(
                        "creer_lead",
                        "{\"nom\":\"Samir Test\",\"telephone\":\"+212662000222\",\"projet\":\"T3\"}");
        Dossier created = dossiers.findById(lead.path("id").asLong()).orElseThrow();
        assertThat(created.getOrgId()).isEqualTo(ORG);
        assertThat(created.getAssignedTo()).isEqualTo("membre-1");
        assertThat(created.getLeadSource()).isEqualTo("Claude");
        assertThat(created.getNotes()).isEqualTo("T3");
        assertThat(lead.toString()).doesNotContain("662000222");
    }

    @Test
    void sameCallWithinTwoMinutesWritesOnce() throws Exception {
        String call = "{\"titre\":\"Une seule fois\"}";
        JsonNode first = ok("creer_tache", call);
        assertThat(ok("creer_tache", call)).isEqualTo(first);
        assertThat(myTasks()).hasSize(1);
        ok("creer_tache", "{\"titre\":\"Une autre\"}");
        assertThat(myTasks()).hasSize(2);

        // Passé le délai, la même demande est une nouvelle demande.
        entityManager
                .createQuery(
                        "update ApiIdempotency i set i.expiresAt = :past where i.orgId = :org")
                .setParameter("past", LocalDateTime.now().minusSeconds(1))
                .setParameter("org", ORG)
                .executeUpdate();
        fresh();
        ok("creer_tache", call);
        assertThat(myTasks()).hasSize(3);
    }

    /** CA-MCP-003, sous la forme de D-MCP-10. */
    @Test
    void readOnlyAgencyReadsButDoesNotWrite() throws Exception {
        states.readOnly(ORG);
        fresh();
        ok("chercher_dossiers", "{}");
        assertThat(refused("creer_tache", "{\"titre\":\"Non\"}"))
                .contains("SUBSCRIPTION_READ_ONLY", "Abonnement");
        assertThat(myTasks()).isEmpty();
        states.active(ORG);
        fresh();
        ok("creer_tache", "{\"titre\":\"Oui\"}");
    }

    @Test
    void otherAgentsDossierIsNotFoundForARestrictedAgent() throws Exception {
        Dossier his = dossier("membre-2");
        mockMvc.perform(
                        put("/api/v1/team/settings")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "chef", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"restrictAgentsToOwnDossiers\":true}"))
                .andExpect(status().isOk());
        fresh();
        String id = "\"dossier_id\":" + his.getId();
        assertThat(refused("ajouter_note", "{" + id + ",\"texte\":\"x\"}")).contains("hors de vos");
        assertThat(refused("creer_tache", "{" + id + ",\"titre\":\"x\"}")).contains("hors de vos");
        assertThat(
                        refused(
                                "creer_rendez_vous",
                                appointment(his.getId(), LocalDateTime.now().plusDays(2))))
                .contains("hors de vos");
        assertThat(myTasks()).isEmpty();
    }

    @Test
    void anotherAgencysDossierIsNotFound() throws Exception {
        Dossier theirs =
                data.dossierBuilder().withOrgId("ORG-MCP-ACTIONS-B").withLeadName("B").persist();
        fresh();
        String id = "{\"dossier_id\":" + theirs.getId();
        assertThat(refused("ajouter_note", id + ",\"texte\":\"x\"}")).contains("hors de vos");
        assertThat(refused("creer_tache", id + ",\"titre\":\"x\"}")).contains("hors de vos");
    }

    /** Ni à la création, ni au passage du planificateur de rappels. */
    @Test
    void creatingAnAppointmentSendsNothingToTheClient() throws Exception {
        Dossier d = dossier("membre-1");
        long before = messages.count();
        List<LocalDateTime> soon =
                List.of(LocalDateTime.now().plusHours(24), LocalDateTime.now().plusHours(4));
        for (int i = 0; i < soon.size(); i++) {
            JsonNode rdv =
                    ok("creer_rendez_vous", appointment(d.getId(), OpenSlot.in(i + 1, 10)));
            AppointmentEntity a = appointments.findById(rdv.path("id").asLong()).orElseThrow();
            assertThat(a.getReminderSent()).isTrue();
            assertThat(a.getReminderStrategy()).isEqualTo(ReminderStrategy.MINIMAL);
            // À l'heure des rappels, quel que soit le jour où passe le test.
            a.setStartTime(soon.get(i).plusMinutes(3));
            a.setEndTime(soon.get(i).plusMinutes(63));
            appointments.saveAndFlush(a);
        }
        ok("creer_lead", "{\"nom\":\"Sans accusé\",\"telephone\":\"+212662000333\"}");
        reminders.processUpcomingAppointments();
        fresh();
        assertThat(messages.count()).isEqualTo(before);
    }

    @Test
    void anUnusableRequestSaysWhy() throws Exception {
        Dossier d = dossier("membre-1");
        assertThat(refused("creer_tache", "{}")).contains("titre");
        assertThat(refused("creer_tache", "{\"titre\":\"" + "x".repeat(501) + "\"}"))
                .contains("500");
        assertThat(refused("creer_tache", "{\"titre\":\"x\",\"echeance\":\"demain\"}"))
                .contains("AAAA-MM-JJ");
        assertThat(
                        refused(
                                "creer_rendez_vous",
                                appointment(d.getId(), LocalDateTime.now().minusDays(1))))
                .contains("déjà passé");
        assertThat(refused("ajouter_note", "{\"dossier_id\":\"abc\",\"texte\":\"x\"}"))
                .contains("identifiant");
        assertThat(refused("creer_lead", "{\"nom\":\"Sans contact\"}")).contains("téléphone");
        // Un refus ne garde rien : la demande corrigée ou renvoyée est traitée.
        assertThat(repeats.findAll()).noneMatch(r -> ORG.equals(r.getOrgId()) && r.getResponseBody() != null);
    }
}
