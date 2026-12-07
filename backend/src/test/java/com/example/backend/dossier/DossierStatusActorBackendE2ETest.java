package com.example.backend.dossier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.DossierStatusHistory;
import com.example.backend.repository.DossierStatusHistoryRepository;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * Trouvé par le parcours Playwright 1 (lot T3) : l'historique des statuts ne disait pas qui avait
 * changé le statut, et l'auteur venait du corps de la requête (le client pouvait l'inventer).
 */
@BackendE2ETest
class DossierStatusActorBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-STATUS-ACTOR";

    @Autowired private DossierStatusHistoryRepository history;

    @Test
    void historyRecordsTheSignedInUser_notTheOneInTheBody() throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/v1/dossiers")
                                        .header(TENANT_HEADER, ORG)
                                        .with(asUser(ORG, "agent-real", "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"leadName\":\"Auteur\",\"leadPhone\":\"+212600009901\","
                                                        + "\"caseType\":\"CRM_LEAD_BUY\"}"))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(body).path("id").asLong();

        mockMvc.perform(
                        patch("/api/v1/dossiers/" + id + "/status")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "agent-real", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"statusCode\":\"CRM_QUALIFYING\",\"userId\":\"someone-else\"}"))
                .andExpect(status().isOk());

        List<DossierStatusHistory> rows =
                history.findAll().stream()
                        .filter(h -> h.getDossierId() != null && h.getDossierId().longValue() == id)
                        .sorted(Comparator.comparing(DossierStatusHistory::getId))
                        .toList();
        assertThat(rows)
                .extracting(DossierStatusHistory::getUserId)
                .containsExactly("agent-real", "agent-real");
    }
}
