package com.example.backend.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.oauthapps.OAuthApp;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** SF-29, D-MCP-11 : confier un dossier à un membre depuis un assistant. */
@BackendE2ETest
class McpAssignmentBackendE2ETest extends McpTestSupport {

    private static final String ORG = "ORG-MCP-ASSIGN";

    /** Un identifiant Keycloak dont une partie ressemble à un téléphone. */
    private static final String SAMIR = "a1b2c3d4-0612-4345-87ab-a0b1c2d3e4f5";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private ActivityRepository activities;
    @Autowired private OutboundMessageRepository messages;
    @Autowired private AgencyStates states;
    @Autowired private EntityManager entityManager;
    @MockitoSpyBean private TeamDirectoryService team;

    private OAuthApp app;
    private Jwt manager;

    @BeforeEach
    void connect() {
        app = claude(ORG);
        manager = token(app, "chef-1", ALL, "MANAGER").build();
        directory(true);
    }

    private void directory(boolean authoritative) {
        doReturn(
                        new TeamDirectoryService.Team(
                                List.of(
                                        new TeamMemberResponse(
                                                "chef-1", "Nadia Chef", "nadia@a.ma", "MANAGER", true),
                                        new TeamMemberResponse(
                                                SAMIR, "Samir Agent", "samir@a.ma", "AGENT", true)),
                                authoritative))
                .when(team)
                .team(anyString());
    }

    private void fresh() {
        entityManager.flush();
        entityManager.clear();
    }

    private Dossier dossier(String org) {
        Dossier d = data.dossierBuilder().withOrgId(org).withLeadName("Client").persist();
        fresh();
        return d;
    }

    private static String to(Long dossier, String member) {
        return "{\"dossier_id\":" + dossier + ",\"membre_id\":\"" + member + "\"}";
    }

    private JsonNode call(Jwt who, String tool, String arguments, boolean error) throws Exception {
        JsonNode r = result(who, tool, arguments);
        fresh();
        assertThat(r.path("isError").asBoolean()).as(r.toString()).isEqualTo(error);
        return r.path("structuredContent");
    }

    private String assignee(Dossier d) {
        return dossiers.findById(d.getId()).orElseThrow().getAssignedTo();
    }

    @Test
    void theTeamIsListedWithUsableIdsAndNoContactDetails() throws Exception {
        JsonNode found = call(manager, "equipe", "{}", false);

        assertThat(AgencyToolset.masked(SAMIR)).as("cas utile").isNotEqualTo(SAMIR);
        assertThat(found.path("membres")).hasSize(2);
        assertThat(found.path("membres").get(0).path("vous").asBoolean()).isTrue();
        assertThat(found.path("membres").get(1).path("membre_id").asText()).isEqualTo(SAMIR);
        assertThat(found.path("membres").get(1).path("nom").asText()).isEqualTo("Samir Agent");
        assertThat(found.path("membres").get(1).path("role").asText()).isEqualTo("AGENT");
        assertThat(found.path("membres").get(1).path("vous").asBoolean()).isFalse();
        assertThat(found.toString()).doesNotContain("@a.ma");
    }

    @Test
    void managerAndAdminAssign_withHistoryAndNothingSentToTheClient() throws Exception {
        long sent = messages.count();
        for (String role : List.of("MANAGER", "ADMIN")) {
            Dossier d = dossier(ORG);
            Jwt who = token(app, "chef-1", ALL, role).build();
            JsonNode done = call(who, "attribuer_dossier", to(d.getId(), SAMIR), false);

            assertThat(done.path("resultat").asText())
                    .contains("Samir Agent", "client n'a pas été prévenu");
            Dossier after = dossiers.findById(d.getId()).orElseThrow();
            assertThat(after.getAssignedTo()).isEqualTo(SAMIR);
            assertThat(after.getAssignedToName()).isEqualTo("Samir Agent");
            assertThat(activities.findAll())
                    .anySatisfy(
                            a -> {
                                assertThat(a.getDossier().getId()).isEqualTo(d.getId());
                                assertThat(a.getType()).isEqualTo(ActivityType.ASSIGNMENT_CHANGED);
                            });
        }
        assertThat(messages.count()).isEqualTo(sent);
    }

    /** L'état voulu compte, pas l'appel : revenir au premier choix doit agir. */
    @Test
    void assigningBackWithinTwoMinutesTakesEffect() throws Exception {
        Dossier d = dossier(ORG);
        call(manager, "attribuer_dossier", to(d.getId(), SAMIR), false);
        call(manager, "attribuer_dossier", to(d.getId(), "chef-1"), false);
        call(manager, "attribuer_dossier", to(d.getId(), SAMIR), false);
        assertThat(assignee(d)).isEqualTo(SAMIR);
        call(manager, "attribuer_dossier", to(d.getId(), SAMIR), false);
        assertThat(activities.findAll())
                .filteredOn(a -> a.getType() == ActivityType.ASSIGNMENT_CHANGED)
                .hasSize(3);
    }

    @Test
    void anAgentNeitherSeesNorRunsTheseTools() throws Exception {
        Dossier d = dossier(ORG);
        assertThat(toolNames(agent(app))).doesNotContain("equipe", "attribuer_dossier");
        for (String tool : List.of("equipe", "attribuer_dossier")) {
            assertThat(body(callTool(agent(app), tool, to(d.getId(), SAMIR))).path("error").toString())
                    .contains("non permis");
        }
        fresh();
        assertThat(assignee(d)).isNull();
    }

    @Test
    void theMemberMustGrantTheNewAccess() throws Exception {
        Dossier d = dossier(ORG);
        Jwt old =
                token(app, "chef-1", ALL.replace(" dossiers.assign", ""), "MANAGER").build();
        assertThat(toolNames(old)).doesNotContain("equipe", "attribuer_dossier");
        callTool(old, "attribuer_dossier", to(d.getId(), SAMIR))
                .andExpect(status().isForbidden())
                .andExpect(
                        header().string(
                                "WWW-Authenticate",
                                Matchers.containsString("scope=\"dossiers.assign\"")));
        fresh();
        assertThat(assignee(d)).isNull();
    }

    @Test
    void anUnknownMemberIsRefused_evenWhenTheDirectoryIsDown() throws Exception {
        Dossier d = dossier(ORG);
        for (boolean authoritative : List.of(true, false)) {
            directory(authoritative);
            assertThat(
                            call(manager, "attribuer_dossier", to(d.getId(), "inconnu"), true)
                                    .path("erreur")
                                    .asText())
                    .contains("equipe");
        }
        call(manager, "attribuer_dossier", "{\"dossier_id\":" + d.getId() + "}", true);
        assertThat(assignee(d)).isNull();
    }

    @Test
    void anotherAgencysDossierIsNotFound() throws Exception {
        Dossier theirs = dossier("ORG-MCP-ASSIGN-B");
        assertThat(
                        call(manager, "attribuer_dossier", to(theirs.getId(), SAMIR), true)
                                .path("erreur")
                                .asText())
                .contains("hors de vos");
    }

    @Test
    void aReadOnlyAgencyListsItsTeamButAssignsNothing() throws Exception {
        Dossier d = dossier(ORG);
        states.readOnly(ORG);
        fresh();
        call(manager, "equipe", "{}", false);
        assertThat(
                        call(manager, "attribuer_dossier", to(d.getId(), SAMIR), true)
                                .path("erreur")
                                .asText())
                .contains("SUBSCRIPTION_READ_ONLY");
        assertThat(assignee(d)).isNull();
    }

    /** Le comptable n'ouvre aucun dossier : personne ne peut lui en confier un. */
    @Test
    void aDossierIsNeverGivenToTheAccountant() throws Exception {
        doReturn(
                        new TeamDirectoryService.Team(
                                List.of(
                                        new TeamMemberResponse(
                                                "compta", "Comptable", "c@a.ma", "ACCOUNTANT", true)),
                                true))
                .when(team)
                .team(anyString());
        Dossier d = dossier(ORG);
        for (String[] call :
                new String[][] {
                    {"/api/v1/dossiers/" + d.getId() + "/assign", "{\"userId\":\"compta\"}"},
                    {
                        "/api/v1/dossiers/bulk-reassign",
                        "{\"ids\":[" + d.getId() + "],\"userId\":\"compta\"}"
                    }
                }) {
            mockMvc.perform(
                            org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                    .post(call[0])
                                    .header("X-Org-Id", ORG)
                                    .with(asUser(ORG, "chef-1", "MANAGER"))
                                    .contentType("application/json")
                                    .content(call[1]))
                    .andExpect(
                            org.springframework.test.web.servlet.result.MockMvcResultMatchers
                                    .status()
                                    .isBadRequest());
        }
        fresh();
        assertThat(dossiers.findById(d.getId()).orElseThrow().getAssignedTo()).isNull();
    }
}
