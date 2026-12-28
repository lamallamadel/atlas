package com.example.backend.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import com.example.backend.assistant.AssistantBrainClient;
import com.example.backend.brain.BrainClientService;
import com.example.backend.brain.BrainProperties;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.util.TenantContext;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

/** SF-29 EX-IAF-004 : clé d'agence en échec, pas de repli, administrateurs prévenus une fois. */
@BackendE2ETest
@Import(LlmFailureAlertBackendE2ETest.Alerts.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LlmFailureAlertBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-LLM-ALERT-A";
    private static final String B = "ORG-LLM-ALERT-B";

    static class Alerts {
        final List<AgencyAlert> seen = new CopyOnWriteArrayList<>();

        @EventListener
        void on(AgencyAlert alert) {
            seen.add(alert);
        }
    }

    @Autowired private AgencyStates agencies;
    @Autowired private Alerts alerts;
    @Autowired private LlmProviderConfigRepository repository;
    @Autowired private LlmBrainHeaders headers;

    private HttpServer brain;
    private final Map<String, String> keyByPath = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile String failure = "LLM_KEY_REFUSED";

    @BeforeEach
    void start() throws Exception {
        agencies.aiOn(A);
        agencies.aiOn(B);
        alerts.seen.clear();
        brain = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        brain.createContext(
                "/",
                ex -> {
                    ex.getRequestBody().readAllBytes();
                    String key = ex.getRequestHeaders().getFirst("X-LLM-Api-Key");
                    keyByPath.put(ex.getRequestURI().getPath(), key == null ? "" : key);
                    ex.getResponseHeaders().add("X-LLM-Failure", failure);
                    ex.sendResponseHeaders(503, -1);
                    ex.close();
                });
        brain.start();
        LlmProviderConfig row = new LlmProviderConfig();
        row.setOrgId(A);
        row.setProvider(LlmProvider.ANTHROPIC);
        row.setModel("m");
        row.setApiKey("sk-agence");
        row.setVerifiedAt(LocalDateTime.now());
        repository.save(row);
    }

    @AfterEach
    void stop() {
        brain.stop(0);
        repository.findByOrgId(A).ifPresent(repository::delete);
        TenantContext.clear();
    }

    private BrainProperties properties() {
        String url = "http://localhost:" + brain.getAddress().getPort();
        BrainProperties p = new BrainProperties();
        for (var c :
                List.of(p.getAssistant(), p.getMatch(), p.getFraud(), p.getClauses())) {
            c.setBaseUrl(url);
            c.setApiKey("k");
        }
        return p;
    }

    private void ask(String org) {
        TenantContext.setOrgId(org);
        assertThat(
                        new AssistantBrainClient(properties(), headers)
                                .turn(
                                        new AssistantBrainClient.TurnRequest(
                                                List.of(), List.of(), null)))
                .isEmpty();
    }

    @Test
    void adminsAreToldOnceADayAndAgainAfterANewKey() {
        ask(A);
        ask(A);
        assertThat(alerts.seen).hasSize(1);
        AgencyAlert alert = alerts.seen.get(0);
        assertThat(alert.agencyOrgIds()).containsExactly(A);
        assertThat(alert.roles()).containsExactly("ADMIN");
        assertThat(alert.path()).isEqualTo("/pro/parametres/mcp?onglet=fournisseur");
        assertThat(alert.message()).contains("refuse la clé").doesNotContain("sk-agence");
        assertThat(keyByPath.get("/api/assistant/turn")).isEqualTo("sk-agence");

        LlmProviderConfig row = repository.findByOrgId(A).orElseThrow();
        row.setAlertedAt(null);
        repository.save(row);
        ask(A);
        assertThat(alerts.seen).hasSize(2);
    }

    @Test
    void anAgencyOnTheAtlasDefaultIsNotBlamed() {
        ask(B);
        assertThat(alerts.seen).isEmpty();
    }

    @Test
    void theKeyOnlyTravelsToLlmRoutes() {
        TenantContext.setOrgId(A);
        BrainClientService client =
                new BrainClientService(new RestTemplate(), properties(), headers);
        client.analyzeFraud(null);
        client.matchBuyers(Map.of("x", "y"));
        client.generatePitch(Map.of("x", "y"));
        client.extractCriteria(Map.of("x", "y"));
        client.clauseDraftingAvailable();
        assertThat(keyByPath)
                .containsEntry("/api/fraud/analyser", "")
                .containsEntry("/api/match/acheteurs", "")
                .containsEntry("/api/match/proposition", "sk-agence")
                .containsEntry("/api/match/extraire-criteres", "sk-agence")
                .containsEntry("/api/document/capabilities", "sk-agence");
    }
}
