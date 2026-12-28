package com.example.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.BrainClientService;
import com.example.backend.brain.BrainProperties;
import com.example.backend.llm.LlmBrainHeaders;
import com.example.backend.support.AgencyStates;
import com.example.backend.util.TenantContext;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

/** SF-27 A6 : chaque appel à un modèle est compté, sans son contenu. */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AiCallLogBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-AI-LOG";

    @Autowired private AgencyStates agencies;
    @Autowired private LlmBrainHeaders headers;
    @Autowired private JdbcTemplate jdbc;
    private HttpServer brain;

    @BeforeEach
    void start() throws Exception {
        agencies.aiOn(A);
        brain = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        brain.createContext(
                "/",
                ex -> {
                    ex.getRequestBody().readAllBytes();
                    if (ex.getRequestHeaders().containsKey("X-LLM-Allowed")) {
                        ex.getResponseHeaders()
                                .add(
                                        "X-LLM-Usage",
                                        "{\"provider\":\"anthropic\",\"model\":\"m\",\"in\":120,"
                                                + "\"out\":30,\"ms\":900,\"calls\":1,\"ok\":true}");
                    }
                    byte[] out = "{}".getBytes(StandardCharsets.UTF_8);
                    ex.getResponseHeaders().add("Content-Type", "application/json");
                    ex.sendResponseHeaders(200, out.length);
                    ex.getResponseBody().write(out);
                    ex.close();
                });
        brain.start();
        TenantContext.setOrgId(A);
    }

    @AfterEach
    void clean() {
        brain.stop(0);
        TenantContext.clear();
        jdbc.update("DELETE FROM ai_call_log WHERE org_id = ?", A);
        jdbc.update("DELETE FROM organization_settings WHERE org_id = ?", A);
    }

    private void readCriteria() {
        BrainProperties p = new BrainProperties();
        p.getMatch().setBaseUrl("http://localhost:" + brain.getAddress().getPort());
        p.getMatch().setApiKey("k");
        new BrainClientService(new RestTemplate(), p, headers)
                .extractCriteria(
                        Map.of(
                                "textes",
                                List.of(Map.of("source", "notes", "texte", "texte confidentiel"))));
    }

    @Test
    void aCallIsCountedWithItsFieldsButNotItsContent() throws Exception {
        readCriteria();
        Map<String, Object> row =
                jdbc.queryForMap("SELECT * FROM ai_call_log WHERE org_id = ?", A);
        assertThat(row.toString())
                .contains("CRITERIA")
                .contains("anthropic")
                .contains("notes")
                .doesNotContain("confidentiel");

        mockMvc.perform(
                        get("/api/v1/admin/ai/usage")
                                .header(TENANT_HEADER, "PLATFORM")
                                .with(asUser("PLATFORM", "root", "SUPER_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.orgId=='" + A + "')].tokensIn").value(120))
                .andExpect(jsonPath("$[?(@.orgId=='" + A + "')].calls").value(1));
        mockMvc.perform(
                        get("/api/v1/admin/ai/usage")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void anAgencyWithoutAiMakesNoCall() {
        agencies.ai(A, Map.of("generative", false));
        readCriteria();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM ai_call_log WHERE org_id = ?",
                                Integer.class,
                                A))
                .isZero();
    }
}
