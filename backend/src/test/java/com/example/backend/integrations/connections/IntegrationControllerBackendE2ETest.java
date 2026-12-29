package com.example.backend.integrations.connections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.support.AgencyStates;
import com.example.backend.support.FakeIntegrationConnector;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Routes du socle des intégrations (SF-15 § 8), avec les droits réels et un éditeur factice. */
@BackendE2ETest
class IntegrationControllerBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-001";
    private static final String BASE = "/api/v1/integrations";
    private static final String ADMIN_BASE = "/api/v1/admin/integrations";
    private static final String APP = "/notes/notion";
    private static final String SETTING = BASE + "/settings/notes/notion";
    private static final Pattern STATE = Pattern.compile("state=([^&]+)");

    @Autowired private FakeIntegrationConnector editor;
    @Autowired private IntegrationConnectionRepository connections;
    @Autowired private AgencyStates agencyStates;
    @Autowired private ObjectMapper json;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        editor.reset();
    }

    @AfterEach
    void tearDown() {
        // L'état des modules est en cache : le retour arrière ne le remet pas.
        agencyStates.moduleOn(ORG, Feature.ADDON_INTEGRATIONS);
    }

    private ResultActions as(MockHttpServletRequestBuilder b, String sub, String role)
            throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, ORG)
                        .with(asUser(ORG, sub, role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private ResultActions platform(MockHttpServletRequestBuilder b) throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, "DEMO-PLATFORM")
                        .with(asUser("DEMO-PLATFORM", "super-1", "SUPER_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    /** Le membre relie Notion par les routes ; renvoie l'id de la connexion. */
    private Long link(String sub, String code) throws Exception {
        jakarta.servlet.http.Cookie browser =
                as(post(BASE + APP + "/connect"), sub, "AGENT")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getCookie(OAuthBrowserCookie.NAME);
        assertThat(browser).isNotNull();
        String body =
                as(post(BASE + APP + "/connect"), sub, "AGENT")
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        Matcher m = STATE.matcher(json.readTree(body).get("authorizationUrl").asText());
        assertThat(m.find()).isTrue();
        // Sans le cookie de son propre départ, le retour ne relie rien.
        mockMvc.perform(
                        get(IntegrationConnectionService.CALLBACK_PATH)
                                .param("code", code)
                                .param("state", m.group(1))
                                .cookie(browser))
                .andExpect(
                        header().string(
                                        "Location",
                                        org.hamcrest.Matchers.containsString(
                                                "connexion=autre-navigateur")));
        MockHttpServletResponse started =
                as(post(BASE + APP + "/connect"), sub, "AGENT").andReturn().getResponse();
        m =
                STATE.matcher(
                        json.readTree(started.getContentAsString())
                                .get("authorizationUrl")
                                .asText());
        assertThat(m.find()).isTrue();
        mockMvc.perform(
                        get(IntegrationConnectionService.CALLBACK_PATH)
                                .param("code", code)
                                .param("state", m.group(1))
                                .cookie(started.getCookie(OAuthBrowserCookie.NAME)))
                .andExpect(status().isFound())
                .andExpect(
                        header().string(
                                        "Location",
                                        org.hamcrest.Matchers.endsWith(
                                                "/pro/parametres/integrations?connexion=ok"
                                                        + "&app=notes-notion")));
        return connections.findByOrgIdAndUserIdOrderByIdAsc(ORG, sub).get(0).getId();
    }

    @Test
    void theCatalogShowsTheMembersConnectionWithoutAnyToken_CA_INT_003() throws Exception {
        link("agent-1", "code-1");

        String body =
                as(get(BASE + "/catalog"), "agent-1", "AGENT")
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[0].product").value("NOTES"))
                        .andExpect(jsonPath("$[0].label").value("Notion"))
                        .andExpect(jsonPath("$[0].usable").value(true))
                        .andExpect(jsonPath("$[0].connection.status").value("CONNECTEE"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body).doesNotContain("acces-code-1").doesNotContain("renouvellement");

        // Un autre membre ne voit pas cette connexion dans son catalogue (CA-INT-011).
        as(get(BASE + "/catalog"), "agent-2", "AGENT")
                .andExpect(jsonPath("$[0].connection").doesNotExist());
    }

    @Test
    void connectingAForbiddenAppAnswers403_CA_INT_008() throws Exception {
        as(put(SETTING).content("{\"allowed\":false}"), "admin-1", "ADMIN")
                .andExpect(status().isOk());

        as(post(BASE + APP + "/connect"), "agent-1", "AGENT").andExpect(status().isForbidden());
        // L'application interdite disparaît du catalogue des membres.
        as(get(BASE + "/catalog"), "agent-1", "AGENT").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void anUnknownAppOrADisabledAddonIsRefused() throws Exception {
        as(post(BASE + "/inconnu/notion/connect"), "agent-1", "AGENT")
                .andExpect(status().isBadRequest());

        agencyStates.moduleOff(ORG, Feature.ADDON_INTEGRATIONS);
        as(get(BASE + "/catalog"), "agent-1", "AGENT")
                .andExpect(status().isForbidden())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.containsString("FEATURE_DISABLED")));
    }

    @Test
    void aMemberDisconnectsTheirOwnConnectionOnly() throws Exception {
        Long id = link("agent-1", "code-1");

        as(delete(BASE + "/connections/" + id), "agent-2", "AGENT")
                .andExpect(status().isNotFound());
        as(delete(BASE + "/connections/" + id).param("purge", "true"), "agent-1", "AGENT")
                .andExpect(status().isNoContent());

        IntegrationConnection c = connections.findById(id).orElseThrow();
        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.DECONNECTEE);
        assertThat(c.hasTokens()).isFalse();
    }

    @Test
    void theOwnerAsksForASyncOnlyOnAnActiveConnection() throws Exception {
        Long id = link("agent-1", "code-1");

        as(post(BASE + "/connections/" + id + "/sync"), "agent-1", "AGENT")
                .andExpect(status().isAccepted());
        as(post(BASE + "/connections/" + id + "/sync"), "agent-2", "AGENT")
                .andExpect(status().isNotFound());

        as(delete(BASE + "/connections/" + id), "agent-1", "AGENT");
        as(post(BASE + "/connections/" + id + "/sync"), "agent-1", "AGENT")
                .andExpect(status().isConflict());
    }

    @Test
    void managersSeeMembersStatesWithoutAccounts_CA_INT_009() throws Exception {
        link("agent-1", "code-1");

        String body =
                as(get(BASE + "/members"), "manager-1", "MANAGER")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode members = json.readTree(body).get("members");
        JsonNode agent = null;
        for (JsonNode m : members) {
            if ("agent-1".equals(m.get("userId").asText())) {
                agent = m;
            }
        }
        assertThat(agent).isNotNull();
        assertThat(agent.get("connections").get(0).get("status").asText()).isEqualTo("CONNECTEE");
        assertThat(body).doesNotContain("compte@exemple.ma").doesNotContain("acces-code-1");

        as(get(BASE + "/members"), "agent-2", "AGENT").andExpect(status().isForbidden());
        as(get(BASE + "/settings"), "manager-1", "MANAGER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].allowed").value(true))
                .andExpect(jsonPath("$[0].activeConnections").value(1));
    }

    @Test
    void forbiddingAnAppInUseAsksForConfirmationThenClosesIt() throws Exception {
        Long id = link("agent-1", "code-1");

        as(put(SETTING).content("{\"allowed\":false}"), "manager-1", "MANAGER")
                .andExpect(status().isForbidden());
        as(put(SETTING).content("{\"allowed\":false}"), "admin-1", "ADMIN")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"))
                .andExpect(jsonPath("$.affected").value(1));
        assertThat(connections.findById(id).orElseThrow().hasTokens()).isTrue();

        as(put(SETTING).content("{\"allowed\":false,\"confirm\":true}"), "admin-1", "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closed").value(1));
        assertThat(connections.findById(id).orElseThrow().hasTokens()).isFalse();

        as(put(SETTING).content("{\"allowed\":true}"), "admin-1", "ADMIN")
                .andExpect(status().isOk());
        as(post(BASE + APP + "/connect"), "agent-1", "AGENT").andExpect(status().isOk());
    }

    @Test
    void atlasSuspendsAnAppEverywhereThenGivesBackTheStates() throws Exception {
        Long id = link("agent-1", "code-1");

        as(put(ADMIN_BASE + APP + "/suspended").content("{\"suspended\":true}"), "admin-1", "ADMIN")
                .andExpect(status().isForbidden());
        platform(put(ADMIN_BASE + APP + "/suspended").content("{\"suspended\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connections").value(1));
        assertThat(connections.findById(id).orElseThrow().getStatus())
                .isEqualTo(ConnectionStatus.SUSPENDUE);
        as(post(BASE + APP + "/connect"), "agent-2", "AGENT").andExpect(status().isConflict());
        platform(get(ADMIN_BASE))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$[?(@.product == 'NOTES')].suspended")
                                .value(org.hamcrest.Matchers.contains(true)));

        platform(put(ADMIN_BASE + APP + "/suspended").content("{\"suspended\":false}"))
                .andExpect(status().isOk());
        assertThat(connections.findById(id).orElseThrow().getStatus())
                .isEqualTo(ConnectionStatus.CONNECTEE);
    }

    @Test
    void atlasReservesAnAppToTesters() throws Exception {
        platform(put(ADMIN_BASE + APP + "/early-access").content("{\"earlyAccess\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.earlyAccess").value(true));
        as(post(BASE + APP + "/connect"), "agent-1", "AGENT").andExpect(status().isForbidden());

        String body =
                platform(
                                post(ADMIN_BASE + APP + "/testers")
                                        .content("{\"email\":\"Testeur@Agence.ma\"}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.email").value("testeur@agence.ma"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        platform(post(ADMIN_BASE + APP + "/testers").content("{\"email\":\"testeur@agence.ma\"}"))
                .andExpect(status().isConflict());
        platform(post(ADMIN_BASE + APP + "/testers").content("{\"email\":\"pas-une-adresse\"}"))
                .andExpect(status().isBadRequest());
        platform(get(ADMIN_BASE + APP + "/testers"))
                .andExpect(jsonPath("$[0].email").value("testeur@agence.ma"));

        long testerId = json.readTree(body).get("id").asLong();
        platform(delete(ADMIN_BASE + APP + "/testers/" + testerId))
                .andExpect(status().isNoContent());
        platform(get(ADMIN_BASE + APP + "/testers")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void theTesterLimitCountsEveryApplicationOfTheEditor_R_INT_10() throws Exception {
        // 99 testeurs de Google Agenda et un de Gmail : même client OAuth Google, 100 adresses.
        for (int i = 0; i < 99; i++) {
            jdbc.update(
                    "INSERT INTO integration_tester (provider, product, email, created_at)"
                            + " VALUES ('GOOGLE', 'CALENDAR', ?, CURRENT_TIMESTAMP)",
                    "testeur-" + i + "@agence.ma");
        }
        jdbc.update(
                "INSERT INTO integration_tester (provider, product, email, created_at)"
                        + " VALUES ('GOOGLE', 'MAIL', 'gmail@agence.ma', CURRENT_TIMESTAMP)");

        platform(
                        post(ADMIN_BASE + "/calendar/google/testers")
                                .content("{\"email\":\"nouveau@agence.ma\"}"))
                .andExpect(status().isConflict())
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                                .string(org.hamcrest.Matchers.containsString("TESTER_LIMIT")));
        // Déjà compté pour Gmail : l'inscrire aussi à l'agenda ne dépasse rien.
        platform(
                        post(ADMIN_BASE + "/calendar/google/testers")
                                .content("{\"email\":\"gmail@agence.ma\"}"))
                .andExpect(status().isCreated());
        platform(get(ADMIN_BASE))
                .andExpect(
                        jsonPath(
                                        "$[?(@.product == 'CALENDAR' && @.provider == 'GOOGLE')]"
                                                + ".providerTesters")
                                .value(org.hamcrest.Matchers.contains(100)));
    }

    @Test
    void atlasReadsTheTechnicalJournalWithoutTokens_EX_INT_014() throws Exception {
        link("agent-1", "code-1");
        platform(put(ADMIN_BASE + APP + "/suspended").content("{\"suspended\":true}"))
                .andExpect(status().isOk());

        String body =
                platform(get(ADMIN_BASE + "/events?product=notes&provider=notion&orgId=" + ORG))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.content[0].type").value("SUSPENDED"))
                        .andExpect(jsonPath("$.content[1].type").value("CONNECTED"))
                        .andExpect(jsonPath("$.content[1].userId").value("agent-1"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body)
                .doesNotContain("acces-code-1", "renouvellement-code-1", "compte@exemple.ma");

        as(get(ADMIN_BASE + "/events"), "admin-1", "ADMIN").andExpect(status().isForbidden());
        platform(get(ADMIN_BASE + "/events?provider=inconnu")).andExpect(status().isBadRequest());
        platform(put(ADMIN_BASE + APP + "/suspended").content("{\"suspended\":false}"))
                .andExpect(status().isOk());
    }
}
