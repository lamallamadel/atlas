package com.example.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.llm.LlmBrainHeaders;
import com.example.backend.llm.LlmProvider;
import com.example.backend.llm.LlmProviderConfig;
import com.example.backend.llm.LlmProviderConfigRepository;
import com.example.backend.support.AgencyStates;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** SF-27 A8, A12, A15 : rien ne part sans l'accord de l'administrateur. */
@BackendE2ETest
class AiSettingsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-AI-A";
    private static final String URL = "/api/v1/integrations/llm/agency/settings";

    @Autowired private AgencyStates agencies;
    @Autowired private AiSettings settings;
    @Autowired private LlmBrainHeaders headers;
    @Autowired private LlmProviderConfigRepository providers;

    @BeforeEach
    void agency() {
        agencies.active(A);
    }

    private ResultActions as(MockHttpServletRequestBuilder b, String role) throws Exception {
        return mockMvc.perform(b.header(TENANT_HEADER, A).with(asUser(A, "u-" + role, role)));
    }

    private ResultActions save(String role, Map<String, Object> changes) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("generative", true);
        body.put("region", "STANDARD");
        body.put("files", false);
        body.put("fieldsOff", List.of());
        body.put("acceptAnnex", true);
        body.putAll(changes);
        return as(
                put(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)),
                role);
    }

    private HttpHeaders sent(AiFunction function) {
        HttpHeaders h = new HttpHeaders();
        headers.apply(h, A, function, List.of("notes"));
        return h;
    }

    private void provider(String org, LlmProvider provider) {
        LlmProviderConfig c = new LlmProviderConfig();
        c.setOrgId(org);
        c.setProvider(provider);
        c.setModel("m");
        c.setApiKey("sk-" + org);
        c.setVerifiedAt(LocalDateTime.now());
        providers.saveAndFlush(c);
    }

    @Test
    void offByDefaultEvenWithItsOwnKey() throws Exception {
        provider(A, LlmProvider.ANTHROPIC);
        for (AiFunction f : AiFunction.values()) {
            assertThat(sent(f).toSingleValueMap()).as(f.name()).isEmpty();
        }
        as(get(URL), "MANAGER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generative").value(false))
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.editable").value(false));
    }

    @Test
    void theAdminAcceptsTheAnnexAndSwitchesOn() throws Exception {
        save("ADMIN", Map.of("acceptAnnex", false))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("AI_ANNEX_REQUIRED"));
        assertThat(settings.available(A)).isFalse();

        save("ADMIN", Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.annex.version").value("provisoire-2026-12"))
                .andExpect(jsonPath("$.annex.acceptedBy").value("u-ADMIN"))
                .andExpect(jsonPath("$.annex.acceptedAt").isNotEmpty());
        assertThat(sent(AiFunction.ASSISTANT).getFirst("X-LLM-Allowed")).isEqualTo("1");
        // Les photos ont leur propre permission.
        assertThat(sent(AiFunction.PHOTOS).toSingleValueMap()).isEmpty();

        as(delete(URL), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generative").value(false))
                .andExpect(jsonPath("$.annex.version").value("provisoire-2026-12"));
        assertThat(sent(AiFunction.ASSISTANT).toSingleValueMap()).isEmpty();
        // Déjà acceptée dans cette version : pas à refaire.
        save("ADMIN", Map.of("acceptAnnex", false)).andExpect(status().isOk());
    }

    @Test
    void onlyTheAdminDecides() throws Exception {
        save("MANAGER", Map.of()).andExpect(status().isForbidden());
        save("AGENT", Map.of()).andExpect(status().isForbidden());
        as(delete(URL), "MANAGER").andExpect(status().isForbidden());
        as(get(URL), "AGENT").andExpect(status().isForbidden());
        assertThat(settings.available(A)).isFalse();
    }

    @Test
    void aReadOnlyAgencyCanOnlySwitchOff() throws Exception {
        agencies.aiOn(A);
        agencies.readOnly(A);
        save("ADMIN", Map.of()).andExpect(status().isPaymentRequired());
        as(delete(URL), "ADMIN").andExpect(status().isOk());
        assertThat(settings.available(A)).isFalse();
    }

    @Test
    void europeNeverFallsBackToTheStandardProvider() throws Exception {
        provider(LlmProviderConfig.PLATFORM_ORG, LlmProvider.ANTHROPIC);
        save("ADMIN", Map.of("region", "EUROPE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generative").value(true))
                .andExpect(jsonPath("$.available").value(false));
        for (AiFunction f : AiFunction.values()) {
            assertThat(sent(f).toSingleValueMap()).as(f.name()).isEmpty();
        }

        provider(LlmProviderConfig.PLATFORM_EUROPE, LlmProvider.MISTRAL);
        assertThat(settings.available(A)).isTrue();
        assertThat(sent(AiFunction.ASSISTANT).getFirst("X-LLM-Provider")).isEqualTo("mistral");
        assertThat(sent(AiFunction.ASSISTANT).getFirst("X-LLM-Api-Key")).isEqualTo("sk-PLATFORM-EU");
    }

    @Test
    void theEuropeProviderIsTheAtlasTeamsAndOnlyMistral() throws Exception {
        String url = "/api/v1/admin/llm/platform/europe";
        String body =
                "{\"provider\":\"ANTHROPIC\",\"model\":\"m\",\"apiKey\":\"sk-test\"}";
        mockMvc.perform(
                        put(url)
                                .with(asUser("PLATFORM", "root", "SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        put(url)
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void aCutFieldLeavesEveryAnswerAndAnUnknownKeyNeverGoesOut() {
        Map<String, Object> dossier =
                Map.of(
                        "id", 3,
                        "client", "Karim",
                        "notes", "secret",
                        "projet", Map.of("cities", List.of("Tanger"), "budgetMax", 900000),
                        "cle_nouvelle", "x");
        assertThat(AiFieldFilter.keep(dossier, Set.of()).toString())
                .contains("secret")
                .contains("900000")
                .doesNotContain("cle_nouvelle");
        assertThat(
                        AiFieldFilter.keep(dossier, Set.of(AiField.NOTES, AiField.BUDGET))
                                .toString())
                .doesNotContain("secret")
                .doesNotContain("900000")
                .contains("Tanger");
        assertThat(AiFieldFilter.offers("agenda", Set.of(AiField.APPOINTMENTS))).isFalse();
    }
}
