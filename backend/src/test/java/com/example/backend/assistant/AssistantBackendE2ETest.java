package com.example.backend.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.assistant.AssistantBrainClient.Message;
import com.example.backend.assistant.AssistantBrainClient.Tool;
import com.example.backend.assistant.AssistantBrainClient.ToolCall;
import com.example.backend.assistant.AssistantBrainClient.TurnRequest;
import com.example.backend.assistant.AssistantBrainClient.TurnResponse;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Dossier;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Assistant Atlas IA, étape 1 : le serveur tient la boucle avec le modèle (ici simulé), exécute les
 * outils avec les droits de l'utilisateur et ne garde que les échanges aboutis.
 */
@BackendE2ETest
class AssistantBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-ASSIST-A";
    private static final String B = "ORG-ASSIST-B";
    private static final String MESSAGES = "/api/v1/assistant/messages";
    private static final String CONVERSATIONS = "/api/v1/assistant/conversations";

    @MockitoBean private AssistantBrainClient brain;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager em;

    /** Requêtes reçues par le modèle simulé, avec une copie de la conversation à ce moment. */
    private final List<TurnRequest> seen = new ArrayList<>();

    private Dossier alamiOfA;
    private Dossier secretOfB;

    @BeforeEach
    void seed() {
        agencies.aiOn(A);
        agencies.aiOn(B);
        alamiOfA = data.dossierBuilder().withOrgId(A).withLeadName("Ahmed Alami").persist();
        secretOfB = data.dossierBuilder().withOrgId(B).withLeadName("Client secret de B").persist();
        em.flush();
        em.clear();
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String sub, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    /** Le modèle demande les outils donnés, puis répond {@code answer}. */
    private void model(String answer, ToolCall... calls) {
        List<TurnResponse> script = new ArrayList<>();
        if (calls.length > 0) {
            script.add(new TurnResponse(null, List.of(calls), "test"));
        }
        script.add(new TurnResponse(answer, List.of(), "test"));
        org.mockito.Mockito.doAnswer(
                        inv -> {
                            TurnRequest r = inv.getArgument(0);
                            seen.add(
                                    new TurnRequest(
                                            List.copyOf(r.messages()), r.tools(), r.context()));
                            return Optional.of(script.remove(0));
                        })
                .when(brain)
                .turn(any());
    }

    private static ToolCall call(String name, Map<String, Object> input) {
        return new ToolCall("c-" + name, name, input);
    }

    private String toolResult(int turn) {
        List<Message> msgs = seen.get(turn).messages();
        return msgs.get(msgs.size() - 1).content();
    }

    private int stored(String org) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM assistant_message WHERE org_id = ?", Integer.class, org);
    }

    @Test
    void theModelReadsTheAgencyDossiersThroughTheServerAndTheExchangeIsKept() throws Exception {
        model(
                "Ahmed Alami attend une relance : [Ahmed Alami](/pro/dossiers/1).",
                call("chercher_dossiers", Map.of()));

        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "Qui relancer ?"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation.title").value("Qui relancer ?"))
                .andExpect(jsonPath("$.question.role").value("USER"))
                .andExpect(jsonPath("$.answer.role").value("ASSISTANT"))
                .andExpect(
                        jsonPath("$.answer.content")
                                .value(org.hamcrest.Matchers.startsWith("Ahmed Alami attend")))
                .andExpect(jsonPath("$.answer.consulted[0]").value("vos dossiers"));

        // Le nom reste chez Atlas (SF-27, A7) : le modèle lit un repère.
        assertThat(toolResult(1))
                .contains("[client 1]")
                .doesNotContain("Alami")
                .doesNotContain("Client secret de B");
        assertThat(seen.get(0).context()).contains("heure du Maroc").contains("agent");
        assertThat(seen.get(1).messages())
                .extracting(Message::role)
                .containsExactly("user", "assistant", "tool");
        assertThat(stored(A)).isEqualTo(2);
    }

    @Test
    void aDossierOfAnotherAgencyIsUnknownToTheTool() throws Exception {
        model(
                "Je ne trouve pas ce dossier.",
                call("lire_dossier", Map.of("id", secretOfB.getId())));
        send(
                        as(post(MESSAGES), A, "nadia", "AGENT"),
                        Map.of("text", "Lis le dossier " + secretOfB.getId()))
                .andExpect(status().isOk());
        assertThat(toolResult(1)).contains("erreur").doesNotContain("secret");

        seen.clear();
        model("Voici le dossier.", call("lire_dossier", Map.of("id", alamiOfA.getId())));
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "Lis le dossier d'Ahmed"))
                .andExpect(status().isOk());
        assertThat(toolResult(1))
                .contains("[client 1]")
                .doesNotContain("Alami")
                .contains("/pro/dossiers/" + alamiOfA.getId());
    }

    @Test
    void agencyFiguresAreOfferedToManagersOnly() throws Exception {
        model("Bonjour.");
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "Bonjour"))
                .andExpect(status().isOk());
        send(as(post(MESSAGES), A, "karim", "MANAGER"), Map.of("text", "Bonjour")).andReturn();
        assertThat(seen.get(0).tools()).extracting(Tool::name).doesNotContain("chiffres_agence");
    }

    @Test
    void managerGetsTheFiguresTool() throws Exception {
        model("Bonjour.");
        send(as(post(MESSAGES), A, "karim", "MANAGER"), Map.of("text", "Bonjour"))
                .andExpect(status().isOk());
        assertThat(seen.get(0).tools()).extracting(Tool::name).contains("chiffres_agence");
    }

    @Test
    void anAgentAskingForTheFiguresToolAnywayGetsAnError() throws Exception {
        model(
                "Je ne peux pas.",
                call("chiffres_agence", Map.of("du", "2026-12-01", "au", "2026-12-22")));
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "Chiffres ?"))
                .andExpect(status().isOk());
        assertThat(toolResult(1)).contains("Outil non disponible");
    }

    @Test
    void withoutTheModelNothingIsKeptAndTheScreenIsTold() throws Exception {
        when(brain.turn(any())).thenReturn(Optional.empty());
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "Qui relancer ?"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("ASSISTANT_UNAVAILABLE"));
        assertThat(stored(A)).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM assistant_conversation WHERE org_id = ?",
                                Integer.class,
                                A))
                .isZero();
    }

    @Test
    void aModelThatNeverAnswersStopsAfterSixTurns() throws Exception {
        when(brain.turn(any()))
                .thenReturn(
                        Optional.of(
                                new TurnResponse(
                                        null,
                                        List.of(call("chercher_dossiers", Map.of())),
                                        "test")));
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "Boucle"))
                .andExpect(status().isServiceUnavailable());
        verify(brain, org.mockito.Mockito.times(AssistantService.MAX_TURNS)).turn(any());
    }

    @Test
    void conversationsBelongToTheirAuthorOnly() throws Exception {
        model("Réponse 1.");
        long id =
                objectMapper
                        .readTree(
                                send(
                                                as(post(MESSAGES), A, "nadia", "AGENT"),
                                                Map.of("text", "Première question"))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .at("/conversation/id")
                        .asLong();

        seen.clear();
        model("Réponse 2.");
        send(
                        as(post(MESSAGES), A, "nadia", "AGENT"),
                        Map.of("conversationId", id, "text", "Et ensuite ?"))
                .andExpect(jsonPath("$.conversation.id").value(id));
        assertThat(seen.get(0).messages())
                .extracting(Message::text)
                .containsExactly("Première question", "Réponse 1.", "Et ensuite ?");

        mockMvc.perform(as(get(CONVERSATIONS + "/" + id), A, "nadia", "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(4));
        mockMvc.perform(as(get(CONVERSATIONS).param("q", "ensuite"), A, "nadia", "AGENT"))
                .andExpect(jsonPath("$[0].id").value(id));
        mockMvc.perform(as(get(CONVERSATIONS).param("q", "introuvable"), A, "nadia", "AGENT"))
                .andExpect(jsonPath("$.length()").value(0));

        // Un collègue de la même agence, ou l'autre agence : rien.
        mockMvc.perform(as(get(CONVERSATIONS + "/" + id), A, "karim", "MANAGER"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(get(CONVERSATIONS), A, "karim", "MANAGER"))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(as(get(CONVERSATIONS + "/" + id), B, "nadia", "AGENT"))
                .andExpect(status().isNotFound());
        send(
                        as(post(MESSAGES), A, "karim", "MANAGER"),
                        Map.of("conversationId", id, "text", "Je lis ?"))
                .andExpect(status().isNotFound());

        send(
                        as(patch(CONVERSATIONS + "/" + id), A, "nadia", "AGENT"),
                        Map.of("title", "Relances de décembre"))
                .andExpect(jsonPath("$.title").value("Relances de décembre"));
        send(as(patch(CONVERSATIONS + "/" + id), A, "karim", "MANAGER"), Map.of("title", "x"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(delete(CONVERSATIONS + "/" + id), A, "karim", "MANAGER"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(delete(CONVERSATIONS + "/" + id), A, "nadia", "AGENT"))
                .andExpect(status().isNoContent());
        assertThat(stored(A)).isZero();
    }

    @Test
    void theOpenPageIsGivenOnlyWhenTheUserCanReadIt() throws Exception {
        model("Bien.");
        send(
                        as(post(MESSAGES), A, "nadia", "AGENT"),
                        Map.of(
                                "text",
                                "Résume",
                                "page",
                                Map.of("type", "dossier", "id", alamiOfA.getId())))
                .andExpect(status().isOk());
        send(
                        as(post(MESSAGES), A, "nadia", "AGENT"),
                        Map.of(
                                "text",
                                "Résume",
                                "page",
                                Map.of("type", "dossier", "id", secretOfB.getId())))
                .andReturn();
        assertThat(seen.get(0).context()).contains("[client 1]").doesNotContain("Alami");
    }

    @Test
    void foreignPageIsIgnored() throws Exception {
        model("Bien.");
        send(
                        as(post(MESSAGES), A, "nadia", "AGENT"),
                        Map.of(
                                "text",
                                "Résume",
                                "page",
                                Map.of("type", "dossier", "id", secretOfB.getId())))
                .andExpect(status().isOk());
        assertThat(seen.get(0).context()).doesNotContain("secret").doesNotContain("Page ouverte");
    }

    @Test
    void inputIsChecked() throws Exception {
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", ""))
                .andExpect(status().isBadRequest());
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "x".repeat(4001)))
                .andExpect(status().isBadRequest());
        send(
                        as(post(MESSAGES), A, "nadia", "AGENT"),
                        Map.of("text", "x", "page", Map.of("type", "facture", "id", 1)))
                .andExpect(status().isBadRequest());
        verify(brain, never()).turn(any());
    }

    @Test
    void ownersAndDisabledModuleAreRefused_readOnlyAgencyKeepsIt() throws Exception {
        send(as(post(MESSAGES), A, "proprio", "OWNER"), Map.of("text", "Bonjour"))
                .andExpect(status().isForbidden());

        agencies.moduleOff(A, Feature.MODULE_ASSISTANT);
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "Bonjour"))
                .andExpect(status().isForbidden());
        agencies.moduleOn(A, Feature.MODULE_ASSISTANT);

        agencies.readOnly(A);
        model("Bonjour.");
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "Bonjour"))
                .andExpect(status().isOk());
        int embed =
                send(
                                as(post("/api/v1/analytics/metabase/embed"), A, "nadia", "AGENT"),
                                Map.of("dashboardId", "3"))
                        .andReturn()
                        .getResponse()
                        .getStatus();
        assertThat(embed)
                .as("lecture d'un tableau : pas bloquée par l'abonnement")
                .isNotEqualTo(402);
    }

    /** SF-27 A7 : question, historique, outil, carte et réponse, avec deux clients homonymes. */
    @Test
    void namesNeverReachTheModelAndComeBackInTheAnswer() throws Exception {
        Dossier karim =
                data.dossierBuilder().withOrgId(A).withLeadName("Karim Tazi").persist();
        data.dossierBuilder().withOrgId(A).withLeadName("Karim Bennis").persist();
        em.flush();
        em.clear();
        List<TurnResponse> script =
                new ArrayList<>(
                        List.of(
                                new TurnResponse(
                                        null,
                                        List.of(
                                                call(
                                                        "chercher_dossiers",
                                                        Map.of("texte", "[client 1]"))),
                                        "test"),
                                new TurnResponse(
                                        null,
                                        List.of(
                                                call(
                                                        "proposer_tache",
                                                        Map.of(
                                                                "titre",
                                                                "Rappeler [client 1]",
                                                                "dossier_id",
                                                                karim.getId()))),
                                        "test"),
                                new TurnResponse(
                                        "La carte pour [client 1](/pro/dossiers/"
                                                + karim.getId()
                                                + ") attend.",
                                        List.of(),
                                        "test")));
        org.mockito.Mockito.doAnswer(
                        inv -> {
                            TurnRequest r = inv.getArgument(0);
                            seen.add(
                                    new TurnRequest(
                                            List.copyOf(r.messages()), r.tools(), r.context()));
                            // Deux Karim : le modèle recopie le repère reçu dans la question.
                            String asked = seen.get(0).messages().getLast().text();
                            String token = asked.substring(asked.indexOf('['), asked.indexOf(']') + 1);
                            String next =
                                    objectMapper
                                            .writeValueAsString(script.remove(0))
                                            .replace("[client 1]", token);
                            return Optional.of(objectMapper.readValue(next, TurnResponse.class));
                        })
                .when(brain)
                .turn(any());

        send(
                        as(post(MESSAGES), A, "nadia", "ADMIN"),
                        Map.of("text", "Rappelle karim tazi au 06 12 34 56 78"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.question.content")
                                .value("Rappelle karim tazi au 06 12 34 56 78"))
                .andExpect(
                        jsonPath("$.answer.content")
                                .value(
                                        "La carte pour [Karim Tazi](/pro/dossiers/"
                                                + karim.getId()
                                                + ") attend."))
                .andExpect(jsonPath("$.answer.actions[0].text").value("Rappeler Karim Tazi"));

        String sent = objectMapper.writeValueAsString(seen);
        assertThat(sent)
                .doesNotContainIgnoringCase("tazi")
                .doesNotContainIgnoringCase("karim")
                .doesNotContain("06 12 34");
    }

    /** SF-27 A8 et A12 : coupée par défaut, et un champ coupé n'est lu par aucun outil. */
    @Test
    void anAgencyWithoutAiIsRefusedAndACutFieldIsNotRead() throws Exception {
        agencies.ai(A, Map.of("generative", false));
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "Bonjour"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("AI_DISABLED"));
        verify(brain, never()).turn(any());

        agencies.ai(A, Map.of("fieldsOff", List.of("STATUS", "APPOINTMENTS")));
        model("Voici.", call("lire_dossier", Map.of("id", alamiOfA.getId())));
        send(as(post(MESSAGES), A, "nadia", "AGENT"), Map.of("text", "Lis le dossier"))
                .andExpect(status().isOk());
        assertThat(toolResult(1))
                .contains("[client 1]")
                .doesNotContain("statut")
                .doesNotContain("rendez_vous");
        assertThat(seen.get(0).tools()).extracting(Tool::name).doesNotContain("agenda");
    }
}
