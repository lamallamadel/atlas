package com.example.backend.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Lot T4 : tâches ({@code /api/v1/tasks}) et activités du dossier ({@code /api/v1/activities}). */
@BackendE2ETest
class TaskAndActivityActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-TACHE-A";
    private static final String B = "ORG-TACHE-B";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private TaskRepository tasks;
    @Autowired private ActivityRepository activities;
    @Autowired private AgencyStates agencyStates;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    private ResultActions call(
            MockHttpServletRequestBuilder b, String org, String sub, String role, Object body)
            throws Exception {
        b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
        if (body != null) {
            b.contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(b);
    }

    private Long id(ResultActions r) throws Exception {
        return objectMapper
                .readTree(r.andReturn().getResponse().getContentAsString())
                .get("id")
                .asLong();
    }

    private Dossier dossier(String org) {
        Dossier d =
                testDataBuilder.dossierBuilder().withOrgId(org).withLeadName("Client").persist();
        entityManager.flush();
        return d;
    }

    @Test
    void task_onTheAgencysDossier_completedOnce_deletedByTheAdmin() throws Exception {
        Dossier mine = dossier(A);
        Dossier theirs = dossier(B);
        entityManager.clear();
        Map<String, Object> task =
                Map.of(
                        "dossierId",
                        mine.getId(),
                        "title",
                        "Relancer le client",
                        "priority",
                        "HIGH");

        // Dossier d'une autre agence : refusé (avant : tâche rattachée à leur dossier).
        call(
                        post("/api/v1/tasks"),
                        A,
                        "agent-a",
                        "AGENT",
                        Map.of(
                                "dossierId",
                                theirs.getId(),
                                "title",
                                "Espionner",
                                "priority",
                                "LOW"))
                .andExpect(status().isNotFound());
        call(
                        post("/api/v1/tasks"),
                        A,
                        "agent-a",
                        "AGENT",
                        Map.of("dossierId", mine.getId(), "priority", "LOW"))
                .andExpect(status().isBadRequest());
        agencyStates.readOnly(A);
        call(post("/api/v1/tasks"), A, "agent-a", "AGENT", task)
                .andExpect(status().isPaymentRequired());
        agencyStates.active(A);

        Long id =
                id(
                        call(post("/api/v1/tasks"), A, "agent-a", "AGENT", task)
                                .andExpect(status().isCreated()));
        String url = "/api/v1/tasks/" + id;

        call(put(url), B, "agent-b", "AGENT", Map.of("title", "Piraté"))
                .andExpect(status().isNotFound());
        call(
                        put(url),
                        A,
                        "agent-a",
                        "AGENT",
                        Map.of("title", "Relancer le client lundi", "priority", "HIGH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Relancer le client lundi"));

        call(post(url + "/complete"), B, "agent-b", "AGENT", Map.of())
                .andExpect(status().isNotFound());
        call(post(url + "/complete"), A, "agent-a", "AGENT", Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        // Rejouée : déjà terminée, refusée proprement (avant : 500).
        call(post(url + "/complete"), A, "agent-a", "AGENT", Map.of())
                .andExpect(status().isConflict());

        call(delete(url), A, "agent-a", "AGENT", null).andExpect(status().isForbidden());
        call(delete(url), B, "admin-b", "ADMIN", null).andExpect(status().isNotFound());
        call(delete(url), A, "admin-a", "ADMIN", null).andExpect(status().isNoContent());
        assertThat(tasks.findById(id)).isEmpty();
    }

    @Test
    void task_reopened_fromTheTaskList_backToDo_withoutCompletionDate() throws Exception {
        // Bug d'écran : « décocher » une tâche faite appelait une route inexistante (404).
        Dossier mine = dossier(A);
        entityManager.clear();
        Long id =
                id(
                        call(
                                        post("/api/v1/tasks"),
                                        A,
                                        "agent-a",
                                        "AGENT",
                                        Map.of(
                                                "dossierId",
                                                mine.getId(),
                                                "title",
                                                "Envoyer le plan",
                                                "priority",
                                                "MEDIUM"))
                                .andExpect(status().isCreated()));
        String url = "/api/v1/tasks/" + id;

        // Pas encore faite : rien à rouvrir.
        call(post(url + "/reopen"), A, "agent-a", "AGENT", null).andExpect(status().isConflict());
        call(post(url + "/complete"), A, "agent-a", "AGENT", Map.of()).andExpect(status().isOk());

        call(post(url + "/reopen"), B, "agent-b", "AGENT", null).andExpect(status().isNotFound());
        agencyStates.readOnly(A);
        call(post(url + "/reopen"), A, "agent-a", "AGENT", null)
                .andExpect(status().isPaymentRequired());
        agencyStates.active(A);
        // Pas de module dédié aux tâches (core).

        call(post(url + "/reopen"), A, "agent-a", "AGENT", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.completedAt").doesNotExist());
        entityManager.flush();
        entityManager.clear();
        assertThat(tasks.findById(id).orElseThrow().getCompletedAt()).isNull();
        // Rejouée : déjà rouverte.
        call(post(url + "/reopen"), A, "agent-a", "AGENT", null).andExpect(status().isConflict());
        // Elle peut être terminée de nouveau.
        call(post(url + "/complete"), A, "agent-a", "AGENT", Map.of()).andExpect(status().isOk());
    }

    @Test
    void activity_editedOrRemovedByItsAuthorOrAManager_notByAColleague() throws Exception {
        Dossier mine = dossier(A);
        entityManager.clear();
        Map<String, Object> note =
                Map.of(
                        "type",
                        "NOTE",
                        "content",
                        "Client hésite sur le prix",
                        "dossierId",
                        mine.getId(),
                        "visibility",
                        "INTERNAL");

        call(post("/api/v1/activities"), B, "agent-b", "AGENT", note)
                .andExpect(status().isNotFound());
        call(
                        post("/api/v1/activities"),
                        A,
                        "agent-a",
                        "AGENT",
                        Map.of("type", "NOTE", "dossierId", mine.getId()))
                .andExpect(status().isBadRequest());
        Long id =
                id(
                        call(post("/api/v1/activities"), A, "agent-a", "AGENT", note)
                                .andExpect(status().isCreated()));
        String url = "/api/v1/activities/" + id;
        Map<String, Object> edit = Map.of("content", "Réécrit par un collègue");

        // Un collègue ne réécrit ni ne supprime la note d'un autre (avant : il pouvait).
        call(put(url), A, "agent-2", "AGENT", edit).andExpect(status().isForbidden());
        call(delete(url), A, "agent-2", "AGENT", null).andExpect(status().isForbidden());
        call(put(url), B, "agent-b", "AGENT", edit).andExpect(status().isNotFound());
        assertThat(activities.findById(id).orElseThrow().getContent())
                .isEqualTo("Client hésite sur le prix");

        call(put(url), A, "agent-a", "AGENT", Map.of("content", "Client hésite sur le prix (−5 %)"))
                .andExpect(status().isOk());
        call(put(url), A, "manager-a", "MANAGER", Map.of("content", "Corrigé par le manager"))
                .andExpect(status().isOk());
        call(delete(url), A, "agent-a", "AGENT", null).andExpect(status().isNoContent());
        assertThat(activities.findById(id)).isEmpty();
    }

    @Test
    void task_dueDateAndMember_areChanged_thenCleared() throws Exception {
        Dossier mine = dossier(A);
        entityManager.clear();
        Long id =
                id(
                        call(
                                        post("/api/v1/tasks"),
                                        A,
                                        "agent-a",
                                        "AGENT",
                                        Map.of(
                                                "dossierId",
                                                mine.getId(),
                                                "title",
                                                "Rappeler",
                                                "priority",
                                                "MEDIUM",
                                                "assignedTo",
                                                "agent-a",
                                                "dueDate",
                                                "2027-01-04T09:00:00"))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.dueDate").value("2027-01-04T09:00:00")));
        String url = "/api/v1/tasks/" + id;

        // Une valeur absente ne change rien.
        call(put(url), A, "agent-a", "AGENT", Map.of("title", "Rappeler lundi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueDate").value("2027-01-04T09:00:00"))
                .andExpect(jsonPath("$.assignedTo").value("agent-a"));
        call(put(url), A, "agent-a", "AGENT", Map.of("clearDueDate", true, "assignedTo", ""))
                .andExpect(status().isOk());
        entityManager.flush();
        entityManager.clear();
        assertThat(tasks.findById(id).orElseThrow().getDueDate()).isNull();
        assertThat(tasks.findById(id).orElseThrow().getAssignedTo()).isNull();
    }
}
