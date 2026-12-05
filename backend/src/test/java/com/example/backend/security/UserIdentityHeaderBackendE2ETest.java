package com.example.backend.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * L'identité vient du jeton, jamais de l'en-tête {@code X-User-Id} (lot T2) : commentaires,
 * approbations de documents et signature électronique le lisaient comme identité, ce qui permettait
 * d'agir au nom d'un autre membre (approuver à la place de l'approbateur désigné).
 */
@BackendE2ETest
class UserIdentityHeaderBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "IDENT-A";

    @Autowired private BackendE2ETestDataBuilder data;

    @Test
    void aForgedUserHeaderIsReplacedByTheSignedInUser() throws Exception {
        Dossier d = data.dossierBuilder().withOrgId(ORG).withLeadName("Identité").persist();
        String thread =
                mockMvc.perform(
                                post("/api/comments/threads")
                                        .header("X-Org-Id", ORG)
                                        .header("X-User-Id", "directeur-usurpe")
                                        .with(asUser(ORG, "agent-reel", "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"entityType\":\"DOSSIER\",\"entityId\":"
                                                        + d.getId()
                                                        + ",\"title\":\"Pièces\",\"initialComment\":\"Manque le RIB\"}"))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long threadId = objectMapper.readTree(thread).get("id").asLong();

        mockMvc.perform(
                        post("/api/comments/threads/" + threadId + "/resolve")
                                .header("X-Org-Id", ORG)
                                .header("X-User-Id", "directeur-usurpe")
                                .with(asUser(ORG, "agent-reel", "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolvedBy").value("agent-reel"));
    }
}
