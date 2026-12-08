package com.example.backend.platform;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Lot T4 : résolution de conflit d'édition diffusée aux écrans ouverts d'un dossier. */
@BackendE2ETest
class CollaborationAccessBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-COLLAB-A";
    private static final String B = "ORG-COLLAB-B";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private jakarta.persistence.EntityManager entityManager;
    @MockitoBean private SimpMessagingTemplate messaging;

    @Test
    void onlyTheAgencyResolves_andTheAuthorIsTheSignedInUser() throws Exception {
        Dossier d = testDataBuilder.dossierBuilder().withOrgId(A).withLeadName("Lead").persist();
        entityManager.flush();
        entityManager.clear();
        String url = "/api/collaboration/dossier/" + d.getId() + "/conflict/resolve";
        String body =
                objectMapper.writeValueAsString(
                        Map.of(
                                "fieldName",
                                "leadPhone",
                                "resolvedValue",
                                "+212600000000",
                                "resolvedBy",
                                "Le directeur"));

        mockMvc.perform(
                        post(url)
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "agent-b", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        get("/api/collaboration/dossier/" + d.getId() + "/viewers")
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "agent-b", "AGENT")))
                .andExpect(status().isNotFound());
        verify(messaging, never()).convertAndSend(anyString(), any(Object.class));

        mockMvc.perform(
                        post(url)
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-a", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isOk());
        verify(messaging)
                .convertAndSend(
                        eq("/topic/dossier/" + d.getId() + "/conflict"),
                        argThat((Object o) -> "agent-a".equals(((Map<?, ?>) o).get("resolvedBy"))));
    }
}
