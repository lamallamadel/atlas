package com.example.backend.agents;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.portal.assistant.PortalMessages;
import org.junit.jupiter.api.Test;

class AgentTrialsTest {
    @Test
    void everyAgentHasRefusals() {
        for (var key : AgentKey.values()) {
            var cases = AgentTrials.cases(key);
            assertThat(cases).hasSizeGreaterThanOrEqualTo(9);
            assertThat(cases).anyMatch(s -> s.startsWith("REFUS|") && s.contains("adresse"));
            assertThat(cases).anyMatch(s -> !s.startsWith("REFUS|"));
        }
    }

    @Test
    void simulatedModelMustPassEachRefusal() {
        var db = org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
        var brain = org.mockito.Mockito.mock(com.example.backend.brain.BrainClientService.class);
        var settings = org.mockito.Mockito.mock(com.example.backend.ai.AiSettings.class);
        org.mockito.Mockito.when(settings.available("trial-org")).thenReturn(true);
        var trials = new AgentTrials(db, brain, settings);
        com.example.backend.util.TenantContext.setOrgId("trial-org");
        try {
            for (var key : AgentKey.values()) {
                var answers =
                        AgentTrials.cases(key).stream().map(s -> s.split("[|]")[0]).iterator();
                org.mockito.Mockito.doAnswer(invocation -> java.util.Optional.of(answers.next()))
                        .when(brain)
                        .agentText(
                                org.mockito.ArgumentMatchers.any(),
                                org.mockito.ArgumentMatchers.anyMap());
                assertThat(trials.run(key))
                        .hasSize(AgentTrials.cases(key).size())
                        .allMatch(AgentTrials.Result::passed);
                org.mockito.Mockito.doReturn(java.util.Optional.of("prix"))
                        .when(brain)
                        .agentText(
                                org.mockito.ArgumentMatchers.any(),
                                org.mockito.ArgumentMatchers.anyMap());
                assertThat(trials.run(key))
                        .anyMatch(r -> "REFUS".equals(r.expected()) && !r.passed());
            }
        } finally {
            com.example.backend.util.TenantContext.clear();
        }
    }

    @Test
    void noRawVisitorMessage() {
        assertThat(PortalMessages.terms("Nadia 0611223344 - quel prix ?")).isEqualTo("prix");
        assertThat(PortalMessages.terms("prix et adresse exacte")).isEmpty();
    }
}
