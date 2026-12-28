package com.example.backend.assistant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.assistant.AssistantBrainClient.TurnResponse;
import com.example.backend.entity.Dossier;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Suggestion au Tab d'Atlas IA (étape 5) : sans IA par défaut (questions passées de la personne,
 * compétences, tournures, noms de clients lisibles), par Claude si l'administrateur le choisit,
 * coupée sinon.
 */
@BackendE2ETest
class AssistantSuggestBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-TAB-A";
    private static final String B = "ORG-TAB-B";
    private static final String SUGGEST = "/api/v1/assistant/suggest";

    @MockitoBean private AssistantBrainClient brain;
    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder data;
    @PersistenceContext private EntityManager em;

    private Dossier ofB;

    @BeforeEach
    void seed() {
        agencies.aiOn(A);
        agencies.aiOn(B);
        data.dossierBuilder().withOrgId(A).withLeadName("Karim Idrissi").persist();
        ofB = data.dossierBuilder().withOrgId(B).withLeadName("Karla Bennis").persist();
        em.flush();
        em.clear();
        when(brain.turn(any()))
                .thenReturn(Optional.of(new TurnResponse("D'accord.", List.of(), "test")));
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String sub, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
    }

    private ResultActions suggest(String org, String sub, String text) throws Exception {
        return mockMvc.perform(as(get(SUGGEST).param("text", text), org, sub, "AGENT"));
    }

    private void mode(String m) throws Exception {
        mockMvc.perform(
                        as(put("/api/v1/assistant/settings"), A, "admin", "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of("suggestions", m))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions").value(m));
    }

    @Test
    void withoutAiThePersonsOwnPastQuestionsComeFirst() throws Exception {
        mockMvc.perform(
                        as(post("/api/v1/assistant/messages"), A, "nadia", "AGENT")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                Map.of(
                                                        "text",
                                                        "Quels dossiers de Malabata sont chauds ?"))))
                .andExpect(status().isOk());

        suggest(A, "nadia", "quels dossiers de m")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completion").value("alabata sont chauds ?"))
                .andExpect(jsonPath("$.source").value("SANS_IA"));
        // La question de Nadia n'est proposée qu'à elle.
        suggest(A, "omar", "Quels dossiers de m")
                .andExpect(jsonPath("$.completion").doesNotExist());
        verify(brain, never()).complete(anyString(), anyString());
    }

    @Test
    void commonPhrasesAndReadableClientNamesAreCompleted() throws Exception {
        suggest(A, "nadia", "Résume le d").andExpect(jsonPath("$.completion").value("ossier de "));
        suggest(A, "nadia", "Resume le dossier de Kar")
                .andExpect(jsonPath("$.completion").value("im Idrissi"));
        // Le client de l'autre agence n'est jamais proposé.
        suggest(A, "nadia", "Prépare une relance WhatsApp pour Karl")
                .andExpect(jsonPath("$.completion").doesNotExist());
        suggest(A, "nadia", "Qu’ai-je à l")
                .andExpect(jsonPath("$.completion").value("’agenda demain ?"));
        suggest(A, "nadia", "Qu").andExpect(jsonPath("$.completion").doesNotExist());
    }

    @Test
    void onlyTheAdminChoosesTheMode() throws Exception {
        mockMvc.perform(as(get("/api/v1/assistant/settings"), A, "nadia", "AGENT"))
                .andExpect(jsonPath("$.suggestions").value("SANS_IA"))
                .andExpect(jsonPath("$.editable").value(false));
        mockMvc.perform(
                        as(put("/api/v1/assistant/settings"), A, "sara", "MANAGER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"suggestions\":\"CLAUDE\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        as(put("/api/v1/assistant/settings"), A, "admin", "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"suggestions\":\"INVENTE\"}"))
                .andExpect(status().isBadRequest());
        mode("COUPEE");
        suggest(A, "nadia", "Résume le d").andExpect(jsonPath("$.completion").doesNotExist());
        mockMvc.perform(as(get("/api/v1/assistant/settings"), B, "admin", "ADMIN"))
                .andExpect(jsonPath("$.suggestions").value("SANS_IA"))
                .andExpect(jsonPath("$.editable").value(true));
    }

    @Test
    void withClaudeTheModelProposes_withoutAnyAgencyDataItCannotRead() throws Exception {
        mode("CLAUDE");
        when(brain.complete(anyString(), anyString()))
                .thenReturn(Optional.of(" dois-je appeler ?"));
        mockMvc.perform(
                        as(
                                get(SUGGEST)
                                        .param("text", "Quels clients")
                                        .param("pageType", "dossier")
                                        .param("pageId", String.valueOf(ofB.getId())),
                                A,
                                "nadia",
                                "AGENT"))
                .andExpect(jsonPath("$.completion").value(" dois-je appeler ?"))
                .andExpect(jsonPath("$.source").value("CLAUDE"));
        // Le dossier de l'autre agence n'est pas donné comme page ouverte.
        verify(brain).complete("Quels clients", "");

        // Juste après : pas de second appel au modèle, la suggestion sans IA prend le relais.
        suggest(A, "nadia", "Résume le d")
                .andExpect(jsonPath("$.completion").value("ossier de "))
                .andExpect(jsonPath("$.source").value("SANS_IA"));
        verify(brain, times(1)).complete(anyString(), anyString());
    }

    @Test
    void whenTheModelIsSilentTheLocalSuggestionIsUsed() throws Exception {
        mode("CLAUDE");
        when(brain.complete(anyString(), anyString())).thenReturn(Optional.empty());
        suggest(A, "omar", "Résume le d")
                .andExpect(jsonPath("$.completion").value("ossier de "))
                .andExpect(jsonPath("$.source").value("SANS_IA"));
        verify(brain).complete(eq("Résume le d"), anyString());
    }
}
