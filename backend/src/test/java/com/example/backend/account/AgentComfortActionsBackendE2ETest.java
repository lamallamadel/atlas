package com.example.backend.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : outils de l'agent — filtres enregistrés ({@code /api/v1/filter-presets}), notifications
 * ({@code /api/v1/notifications}), fils de commentaires ({@code /api/comments}) et suggestions
 * ({@code /api/v1/smart-suggestions}). Membres de l'agence ; un filtre privé est à son auteur ; pas
 * de module.
 */
@BackendE2ETest
class AgentComfortActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-COMFORT-A";
    private static final String B = "ORG-COMFORT-B";
    private static final String PRESETS = "/api/v1/filter-presets";

    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String sub, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private long id(ResultActions r) throws Exception {
        return objectMapper
                .readTree(r.andReturn().getResponse().getContentAsString())
                .get("id")
                .asLong();
    }

    private void clearSession() {
        entityManager.flush();
        entityManager.clear();
    }

    // --- filtres enregistrés -------------------------------------------------------------

    private static Map<String, Object> preset(String name, boolean shared) {
        return Map.of(
                "name",
                name,
                "filterType",
                "DOSSIER",
                "filterConfig",
                Map.of("status", "NEW"),
                "isShared",
                shared);
    }

    @Test
    void anAgentKeepsItsOwnFiltersColleaguesOnlySeeSharedOnes() throws Exception {
        long mine =
                id(
                        send(as(post(PRESETS), A, "nadia", "AGENT"), preset("Mes nouveaux", false))
                                .andExpect(status().is2xxSuccessful()));
        send(as(put(PRESETS + "/" + mine), A, "nadia", "AGENT"), preset("Nouveaux du jour", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nouveaux du jour"));
        long privateOne =
                id(
                        send(as(post(PRESETS), A, "nadia", "AGENT"), preset("Privé", false))
                                .andExpect(status().is2xxSuccessful()));
        clearSession();

        mockMvc.perform(as(get(PRESETS + "/" + privateOne), A, "karim", "AGENT"))
                .andExpect(status().isNotFound());
        send(as(put(PRESETS + "/" + mine), A, "karim", "AGENT"), preset("Pris", true))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(delete(PRESETS + "/" + mine), A, "karim", "AGENT"))
                .andExpect(status().isForbidden());
        clearSession();
        mockMvc.perform(as(delete(PRESETS + "/" + mine), B, "nadia", "AGENT"))
                .andExpect(status().isNotFound());
        send(
                        as(post(PRESETS), A, "nadia", "AGENT"),
                        Map.of("name", "Sans config", "filterType", "X"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(as(delete(PRESETS + "/" + mine), A, "nadia", "AGENT"))
                .andExpect(status().isNoContent());
        clearSession();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM filter_preset WHERE id = ?",
                                Integer.class,
                                mine))
                .isZero();
    }

    // --- notifications -------------------------------------------------------------------

    @Test
    void inAppNotificationsStayInTheAgencyAndPointInsideTheApp() throws Exception {
        Dossier dossier = data.dossierBuilder().withOrgId(A).withLeadName("Notif").persist();
        Dossier other = data.dossierBuilder().withOrgId(B).withLeadName("Autre").persist();
        clearSession();

        long id =
                id(
                        send(
                                        as(
                                                post("/api/v1/notifications/in-app"),
                                                A,
                                                "nadia",
                                                "AGENT"),
                                        Map.of(
                                                "recipient",
                                                "karim",
                                                "subject",
                                                "Rappel",
                                                "dossierId",
                                                dossier.getId(),
                                                "actionUrl",
                                                "/pro/dossiers/" + dossier.getId()))
                                .andExpect(status().isCreated()));
        mockMvc.perform(as(patch("/api/v1/notifications/" + id + "/read"), A, "karim", "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readAt").exists());
        mockMvc.perform(as(patch("/api/v1/notifications/" + id + "/read"), B, "karim", "AGENT"))
                .andExpect(status().isNotFound());

        send(
                        as(post("/api/v1/notifications/in-app"), A, "nadia", "AGENT"),
                        Map.of(
                                "recipient",
                                "karim",
                                "subject",
                                "Lien",
                                "actionUrl",
                                "https://piege.ma"))
                .andExpect(status().isBadRequest());
        send(
                        as(post("/api/v1/notifications/in-app"), A, "nadia", "AGENT"),
                        Map.of(
                                "recipient",
                                "karim",
                                "subject",
                                "Autre",
                                "dossierId",
                                other.getId()))
                .andExpect(status().isNotFound());
        send(
                        as(post("/api/v1/notifications/in-app"), A, "nadia", "AGENT"),
                        Map.of("recipient", "k"))
                .andExpect(status().isBadRequest());
    }

    // --- commentaires --------------------------------------------------------------------

    @Test
    void aMentionNotifiesInsideTheAgencyAndAThreadCanBeReopened() throws Exception {
        Dossier dossier = data.dossierBuilder().withOrgId(A).withLeadName("Fil").persist();
        long thread =
                id(
                        send(
                                        as(post("/api/comments/threads"), A, "nadia", "AGENT"),
                                        Map.of(
                                                "entityType", "DOSSIER",
                                                "entityId", dossier.getId(),
                                                "initialComment", "@karim tu rappelles ?"))
                                .andExpect(status().isCreated()));
        clearSession();
        assertThat(
                        jdbc.queryForList(
                                "SELECT org_id FROM notification WHERE recipient = 'karim'",
                                String.class))
                .as("la mention arrive dans l'agence, pas dans « default »")
                .containsExactly(A);

        mockMvc.perform(
                        as(
                                post("/api/comments/threads/" + thread + "/resolve"),
                                A,
                                "karim",
                                "AGENT"))
                .andExpect(status().isOk());
        mockMvc.perform(
                        as(
                                post("/api/comments/threads/" + thread + "/unresolve"),
                                A,
                                "nadia",
                                "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolved").value(false));
        clearSession();
        mockMvc.perform(as(post("/api/comments/threads/" + thread + "/unresolve"), B, "x", "ADMIN"))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        post("/api/comments/threads/" + thread + "/unresolve")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "proprio", "OWNER")))
                .andExpect(status().isForbidden());
    }

    // --- suggestions ---------------------------------------------------------------------

    @Test
    void suggestionsRecordUsageAndFeedbackForTheAgency() throws Exception {
        send(
                        as(post("/api/v1/smart-suggestions/track-behavior"), A, "nadia", "AGENT"),
                        Map.of("actionType", "CALL", "contextType", "DOSSIER", "contextId", 1))
                .andExpect(status().isOk());
        send(
                        as(post("/api/v1/smart-suggestions/feedback"), A, "nadia", "AGENT"),
                        Map.of("suggestionType", "FOLLOW_UP", "wasAccepted", true))
                .andExpect(status().isOk());
        clearSession();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT org_id FROM suggestion_feedback WHERE user_id = 'nadia'",
                                String.class))
                .isEqualTo(A);

        send(as(post("/api/v1/smart-suggestions/feedback"), A, "nadia", "AGENT"), Map.of())
                .andExpect(status().isBadRequest());
        send(as(post("/api/v1/smart-suggestions/track-behavior"), A, "nadia", "AGENT"), Map.of())
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        as(
                                post("/api/v1/smart-suggestions/message-templates/999999/use"),
                                A,
                                "nadia",
                                "AGENT"))
                .andExpect(status().isNotFound());
    }

    @Test
    void anotherAgencysTemplateIsNeitherUsedNorPrefilled() throws Exception {
        jdbc.update(
                "INSERT INTO message_template (org_id, name, category, channel, subject, content,"
                        + " is_active, usage_count, created_at, updated_at) VALUES (?, 'Privé A',"
                        + " 'FOLLOW_UP', 'EMAIL', 'Sujet', 'Bonjour {{leadName}}', true, 0,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                A);
        long template =
                jdbc.queryForObject(
                        "SELECT id FROM message_template WHERE org_id = ?", Long.class, A);
        Dossier dossierB = data.dossierBuilder().withOrgId(B).withLeadName("B").persist();
        clearSession();

        mockMvc.perform(
                        as(
                                post(
                                        "/api/v1/smart-suggestions/message-templates/"
                                                + template
                                                + "/use"),
                                B,
                                "x",
                                "AGENT"))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        as(
                                get("/api/v1/smart-suggestions/message-templates/"
                                                + template
                                                + "/prefill")
                                        .param("dossierId", dossierB.getId().toString()),
                                B,
                                "x",
                                "AGENT"))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        as(
                                post(
                                        "/api/v1/smart-suggestions/message-templates/"
                                                + template
                                                + "/use"),
                                A,
                                "nadia",
                                "AGENT"))
                .andExpect(status().isOk());
        clearSession();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT usage_count FROM message_template WHERE id = ?",
                                Integer.class,
                                template))
                .isEqualTo(1);
    }

    @Test
    void aReadOnlyAgencySavesNoFilter() throws Exception {
        agencies.readOnly(A);
        send(as(post(PRESETS), A, "nadia", "AGENT"), preset("Lecture", false))
                .andExpect(status().isPaymentRequired());
    }

    /** Une notification est personnelle, sauf celle adressée à toute l'agence. */
    @Test
    void anInAppNotificationIsSeenAndReadByItsRecipientOnly() throws Exception {
        long id = notify("karim");
        long shared = notify("equipe");

        for (String role : new String[] {"AGENT", "MANAGER", "ADMIN"}) {
            mockMvc.perform(as(get("/api/v1/notifications"), A, "nadia", role))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(shared));
            mockMvc.perform(as(get("/api/v1/notifications/unread-count"), A, "nadia", role))
                    .andExpect(jsonPath("$").value(1));
            mockMvc.perform(as(get("/api/v1/notifications/" + id), A, "nadia", role))
                    .andExpect(status().isNotFound());
            mockMvc.perform(as(patch("/api/v1/notifications/" + id + "/read"), A, "nadia", role))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(as(get("/api/v1/notifications/" + id), A, "karim", "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readAt").doesNotExist());
        mockMvc.perform(as(get("/api/v1/notifications/unread-count"), A, "karim", "AGENT"))
                .andExpect(jsonPath("$").value(2));
    }

    private long notify(String recipient) throws Exception {
        return id(
                send(
                                as(post("/api/v1/notifications/in-app"), A, "nadia", "AGENT"),
                                Map.of("recipient", recipient, "subject", "Pour " + recipient))
                        .andExpect(status().isCreated()));
    }
}
