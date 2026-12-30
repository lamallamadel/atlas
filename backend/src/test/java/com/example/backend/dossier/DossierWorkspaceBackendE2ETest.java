package com.example.backend.dossier;

import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.service.TeamDirectoryService;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Écran du dossier : ligne des étapes et notes enregistrées. */
@BackendE2ETest
class DossierWorkspaceBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-WORKSPACE";

    @MockitoSpyBean private TeamDirectoryService team;

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder r, String org) {
        return r.header(TENANT_HEADER, org)
                .with(asUser(org, "agent-ws", "AGENT"))
                .contentType(MediaType.APPLICATION_JSON);
    }

    private long dossier(String caseType) throws Exception {
        String body =
                mockMvc.perform(
                                as(post("/api/v1/dossiers"), ORG)
                                        .content(
                                                "{\"leadName\":\"Écran\",\"leadPhone\":\"+212600009911\","
                                                        + "\"caseType\":\""
                                                        + caseType
                                                        + "\"}"))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body).path("id").asLong();
    }

    /** Une étape sautée n'est pas une étape faite. */
    @Test
    void transitionsTellTheStepsTheDossierNeverReached() throws Exception {
        long id = dossier("CRM_LEAD_BUY");
        mockMvc.perform(
                        as(
                                patch("/api/v1/dossiers/" + id + "/status")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"statusCode\":\"CRM_QUALIFIED\"}"),
                                ORG))
                .andExpect(status().isOk());
        mockMvc.perform(as(get("/api/v1/dossiers/" + id + "/transitions"), ORG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].reached").value(true))
                .andExpect(jsonPath("$.steps[1].reached").value(false))
                .andExpect(jsonPath("$.steps[2].reached").value(true));
    }

    @Test
    void transitionsGiveTheStepsOfTheCaseTypeInOrder_withoutTheLostOne() throws Exception {
        mockMvc.perform(
                        as(
                                get("/api/v1/dossiers/" + dossier("CRM_LEAD_BUY") + "/transitions"),
                                ORG))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$.steps[*].statusCode",
                                Matchers.contains(
                                        "CRM_NEW",
                                        "CRM_QUALIFYING",
                                        "CRM_QUALIFIED",
                                        "CRM_VISIT_PLANNED",
                                        "CRM_CLOSED_WON")))
                .andExpect(jsonPath("$.steps[2].label").value("Qualifié"));
    }

    @Test
    void activityShowsTheColleagueName_whenKeycloakDoesNotKnowThem() throws Exception {
        long id = dossier("CRM_LEAD_BUY");
        doReturn(
                        new TeamDirectoryService.Team(
                                List.of(new TeamMemberResponse("agent-ws", "Imane B.", null)),
                                true))
                .when(team)
                .team(ORG);
        mockMvc.perform(
                        as(post("/api/v1/activities"), ORG)
                                .content(
                                        "{\"type\":\"NOTE\",\"content\":\"Rappeler\",\"visibility\":\"INTERNAL\",\"dossierId\":"
                                                + id
                                                + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdByName").value("Imane B."));
        mockMvc.perform(as(get("/api/v1/activities?dossierId=" + id), ORG))
                .andExpect(jsonPath("$.content[0].createdByName").value("Imane B."));
    }

    @Test
    void notesAreKept_clearedWhenBlank_andStayInTheAgency() throws Exception {
        long id = dossier("CRM_LEAD_BUY");
        String url = "/api/v1/dossiers/" + id + "/notes";
        mockMvc.perform(as(patch(url), ORG).content("{\"notes\":\"Préfère un étage élevé.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notes").value("Préfère un étage élevé."));
        mockMvc.perform(as(get("/api/v1/dossiers/" + id), ORG))
                .andExpect(jsonPath("$.notes").value("Préfère un étage élevé."));

        mockMvc.perform(as(patch(url), "ORG-AUTRE").content("{\"notes\":\"x\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(patch(url), ORG).content("{\"notes\":\"" + "a".repeat(10_001) + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(as(patch(url), ORG).content("{\"notes\":\"  \"}"))
                .andExpect(jsonPath("$.notes").isEmpty());
    }
}
