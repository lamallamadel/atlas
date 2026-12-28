package com.example.backend.assistant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import com.example.backend.assistant.AssistantBrainClient.TurnResponse;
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
    @MockitoBean private AssistantBrainClient brain;

    @BeforeEach
    void aiOn() {
        agencies.aiOn(A);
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
}
