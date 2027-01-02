package com.example.backend.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.agents.AgentKey;
import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.assistant.AssistantBrainClient.TurnResponse;
import com.example.backend.support.AgencyStates;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Plafond de messages du mois : au-delà, 429 sans appeler le modèle et sans rien garder. */
@BackendE2ETest
@TestPropertySource(properties = "atlas.assistant.monthly-messages.trial=2")
class AssistantQuotaBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-QUOTA-A";

    @org.springframework.beans.factory.annotation.Autowired private AgencyStates agencies;

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.backend.agents.AgentsService agents;

    @MockitoBean private AssistantBrainClient brain;

    @BeforeEach
    void aiOn() {
        agencies.aiOn(A);
        agencies.trialPassed(A, "PORTAL");
    }

    @Test
    void theThirdMessageOfTheMonthIsRefusedWhenTheLimitIsTwo() throws Exception {
        org.mockito.Mockito.when(brain.turn(any()))
                .thenReturn(Optional.of(new TurnResponse("Bonjour.", List.of(), "test")));
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(
                            post("/api/v1/assistant/messages")
                                    .header(TENANT_HEADER, A)
                                    .with(asUser(A, "nadia", "AGENT"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            objectMapper.writeValueAsString(
                                                    Map.of("text", "Bonjour"))))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(
                        post("/api/v1/assistant/messages")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "omar", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of("text", "Encore"))))
                .andExpect(status().isTooManyRequests());
        verify(brain, times(2)).turn(any());
        mockMvc.perform(
                        get("/api/v1/assistant/usage")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "nadia", "AGENT")))
                .andExpect(jsonPath("$.used").value(2))
                .andExpect(jsonPath("$.limit").value(2));
    }

    /**
     * SF-33, CA-AGT-005 : quota d'IA du mois atteint, un agent IA allumé avec l'IA passe Allumé
     * sans IA et n'a plus le droit d'appeler un modèle ; il continue de travailler.
     */
    @Test
    void anAgentWithAiGoesOnWithoutAiWhenTheQuotaIsReached() throws Exception {
        org.mockito.Mockito.when(brain.turn(any()))
                .thenReturn(Optional.of(new TurnResponse("Bonjour.", List.of(), "test")));
        mockMvc.perform(
                        put("/api/v1/agents/portal")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "yasmine", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true,\"ai\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ON"));
        assertThat(agents.aiAllowed(A, AgentKey.PORTAL)).isTrue();

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(
                            post("/api/v1/assistant/messages")
                                    .header(TENANT_HEADER, A)
                                    .with(asUser(A, "nadia", "AGENT"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            objectMapper.writeValueAsString(
                                                    Map.of("text", "Bonjour"))))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(
                        get("/api/v1/agents")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "yasmine", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiQuotaReached").value(true))
                .andExpect(jsonPath("$.consumption.aiRequests.used").value(2))
                .andExpect(jsonPath("$.consumption.aiRequests.limit").value(2))
                .andExpect(jsonPath("$.agents[0].state").value("ON_NO_AI"))
                .andExpect(jsonPath("$.agents[0].blockers[0]").value("AI_QUOTA"));
        assertThat(agents.aiAllowed(A, AgentKey.PORTAL)).isFalse();
        assertThat(agents.running(A, AgentKey.PORTAL)).isTrue();
    }
}
