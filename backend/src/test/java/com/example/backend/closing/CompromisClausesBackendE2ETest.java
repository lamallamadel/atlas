package com.example.backend.closing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.BrainProperties;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Conditions particulières du compromis : l'agent écrit les points convenus, le LLM du brain les
 * met en forme, Atlas signale tout nombre qui n'était pas dans les points, l'agent valide, et le
 * projet de compromis les reprend.
 */
@BackendE2ETest
class CompromisClausesBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-CLAUSES";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private DossierRepository dossiers;
    @Autowired private CompromisClauseRepository clauses;
    @Autowired private BrainProperties brain;
    @Autowired private com.example.backend.support.AgencyStates agencyStates;

    private HttpServer fake;
    private String savedUrl;
    private final List<String> received = new ArrayList<>();
    private volatile String reply;
    private volatile int replyStatus;
    private volatile boolean llm;

    @BeforeEach
    void fakeBrain() throws Exception {
        fake = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        fake.createContext(
                "/api/document/capabilities", ex -> respond(ex, 200, "{\"clauses\":" + llm + "}"));
        fake.createContext(
                "/api/document/draft-clauses",
                ex -> {
                    received.add(
                            ex.getRequestHeaders().getFirst("X-API-Key")
                                    + " "
                                    + new String(
                                            ex.getRequestBody().readAllBytes(),
                                            StandardCharsets.UTF_8));
                    respond(ex, replyStatus, reply);
                });
        fake.start();
        savedUrl = brain.getClauses().getBaseUrl();
        brain.getClauses().setBaseUrl("http://localhost:" + fake.getAddress().getPort());
        llm = true;
        replyStatus = 200;
    }

    private static void respond(com.sun.net.httpserver.HttpExchange ex, int code, String body)
            throws java.io.IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(code, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    @AfterEach
    void stop() {
        brain.getClauses().setBaseUrl(savedUrl);
        fake.stop(0);
        TenantContext.clear();
    }

    private <T extends MockHttpServletRequestBuilder> T as(T builder, String org, String... roles) {
        builder.header(TENANT_HEADER, org);
        builder.with(jwtWithRoles(org, roles));
        return builder;
    }

    private Dossier dossier() {
        TenantContext.setOrgId(ORG);
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Karim Benjelloun")
                        .withCaseType("CRM_LEAD_BUY")
                        .withStatus(DossierStatus.APPOINTMENT)
                        .persist();
        TenantContext.clear();
        return d;
    }

    @Test
    void suggestions_areDraftedByTheBrain_andNumbersNotInThePointsAreFlagged() throws Exception {
        Dossier d = dossier();
        String base = "/api/v1/dossiers/" + d.getId() + "/closing/clauses";
        reply =
                "{\"engine\":\"openai\",\"clauses\":["
                        + "\"Le vendeur laisse la cuisine équipée, comprise dans le prix.\","
                        + "\"L'acquéreur verse 200 000 dirhams avant le 15 janvier 2027.\","
                        + "\"Le vendeur libère les lieux dans un délai de 3 mois.\"]}";

        mockMvc.perform(as(get(base), ORG, "PRO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiAvailable").value(true))
                .andExpect(jsonPath("$.clauses.length()").value(0));

        String body =
                mockMvc.perform(
                                as(post(base + "/suggestions"), ORG, "PRO")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"points\":\"- cuisine équipée laissée\\n"
                                                        + "- avance de 200000 DH\\n"
                                                        + "- départ du vendeur sous 2 mois\"}"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        JsonNode s = objectMapper.readTree(body).get("suggestions");
        assertThat(s).hasSize(3);
        assertThat(s.get(0).get("unsupportedNumbers")).isEmpty();
        // « 200 000 » figure dans les points (écrit 200000) ; « 15 », « 2027 » non.
        assertThat(s.get(1).get("unsupportedNumbers").toString())
                .contains("15")
                .contains("2027")
                .doesNotContain("200");
        // Le modèle a écrit 3 mois quand l'agent a dit 2 : signalé.
        assertThat(s.get(2).get("unsupportedNumbers").toString()).contains("3");
        assertThat(received).hasSize(1);
        assertThat(received.get(0))
                .startsWith(brain.getClauses().getApiKey() + " ")
                .contains("cuisine équipée laissée");
        // Une proposition n'écrit rien.
        assertThat(clauses.findAll()).isEmpty();
    }

    @Test
    void validatedClauses_areStored_andTheDraftShowsThem() throws Exception {
        Dossier d = dossier();
        String base = "/api/v1/dossiers/" + d.getId() + "/closing";
        String json =
                "{\"clauses\":[{\"text\":\"Le vendeur laisse la cuisine équipée.\",\"aiDrafted\":true},"
                        + "{\"text\":\"Le vendeur libère les lieux au plus tard le [à préciser].\","
                        + "\"aiDrafted\":true}]}";
        mockMvc.perform(
                        as(put(base + "/clauses"), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clauses.length()").value(2))
                .andExpect(
                        jsonPath("$.clauses[1].text")
                                .value(
                                        "Le vendeur libère les lieux au plus tard le [à compléter]."));

        String draft =
                mockMvc.perform(as(get(base + "/draft"), ORG, "PRO"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        JsonNode sections = objectMapper.readTree(draft).get("sections");
        JsonNode special = null;
        for (JsonNode n : sections) {
            if ("Conditions particulières".equals(n.get("heading").asText())) {
                special = n;
            }
        }
        assertThat(special).isNotNull();
        assertThat(special.toString()).contains("cuisine équipée");
        assertThat(objectMapper.readTree(draft).get("missing").toString())
                .contains("Précisions des conditions particulières");

        // Remplacer la liste : l'ancienne disparaît, l'ordre suit l'envoi.
        mockMvc.perform(
                        as(put(base + "/clauses"), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"clauses\":[{\"text\":\"Clause écrite à la main.\"}]}"))
                .andExpect(status().isOk());
        mockMvc.perform(as(get(base + "/clauses"), ORG, "PRO"))
                .andExpect(jsonPath("$.clauses.length()").value(1))
                .andExpect(jsonPath("$.clauses[0].aiDrafted").value(false));
    }

    @Test
    void withoutAnLlm_orWhenTheBrainFails_nothingIsInvented() throws Exception {
        Dossier d = dossier();
        String base = "/api/v1/dossiers/" + d.getId() + "/closing/clauses";
        String points = "{\"points\":\"cuisine laissée\"}";

        llm = false;
        mockMvc.perform(as(get(base), ORG, "PRO"))
                .andExpect(jsonPath("$.aiAvailable").value(false));
        replyStatus = 503;
        reply = "{\"detail\":\"LLM_UNAVAILABLE\"}";
        mockMvc.perform(
                        as(post(base + "/suggestions"), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(points))
                .andExpect(status().isServiceUnavailable())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.startsWith("AI_UNAVAILABLE")));

        // Brain éteint : la page reste utilisable, l'IA n'est pas proposée.
        fake.stop(0);
        mockMvc.perform(as(get(base), ORG, "PRO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiAvailable").value(false));
        mockMvc.perform(
                        as(post(base + "/suggestions"), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(points))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void rights_validation_readOnly_andModule() throws Exception {
        Dossier d = dossier();
        String base = "/api/v1/dossiers/" + d.getId() + "/closing/clauses";
        String ok = "{\"clauses\":[{\"text\":\"Clause.\"}]}";
        reply = "{\"engine\":\"ollama\",\"clauses\":[\"Clause.\"]}";

        // Points vides, clause vide ou trop longue, trop de clauses : 400, rien d'écrit.
        mockMvc.perform(
                        as(post(base + "/suggestions"), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"points\":\"  \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        as(put(base), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"clauses\":[{\"text\":\" \"}]}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        as(put(base), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"clauses\":[{\"text\":\"" + "x".repeat(1501) + "\"}]}"))
                .andExpect(status().isBadRequest());
        StringBuilder many = new StringBuilder("{\"clauses\":[");
        for (int i = 0; i < 21; i++) {
            many.append(i == 0 ? "" : ",").append("{\"text\":\"c").append(i).append("\"}");
        }
        mockMvc.perform(
                        as(put(base), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(many.append("]}").toString()))
                .andExpect(status().isBadRequest());
        assertThat(received).isEmpty();

        // Autre agence : 404 ; propriétaire particulier : 403.
        mockMvc.perform(
                        as(put(base), "ORG-CLAUSES-OTHER", "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ok))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        as(post(base + "/suggestions"), "ORG-CLAUSES-OTHER", "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"points\":\"x\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        as(put(base), ORG, "OWNER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ok))
                .andExpect(status().isForbidden());
        assertThat(received).isEmpty();

        agencyStates.readOnly(ORG);
        mockMvc.perform(
                        as(put(base), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ok))
                .andExpect(status().isPaymentRequired());
        agencyStates.active(ORG);
        agencyStates.moduleOff(ORG, Feature.MODULE_CLOSING);
        mockMvc.perform(
                        as(put(base), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ok))
                .andExpect(status().isForbidden());
        agencyStates.moduleOn(ORG, Feature.MODULE_CLOSING);
        assertThat(clauses.findAll()).isEmpty();
        // Restriction « mes dossiers » : la table porte le filtre (vérifié par DossierScopeGuard).
        assertThat(dossiers.findById(d.getId())).isPresent();
    }
}
