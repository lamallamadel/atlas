package com.example.backend.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import com.example.backend.assistant.AssistantBrainClient.Attachment;
import com.example.backend.assistant.AssistantBrainClient.Message;
import com.example.backend.assistant.AssistantBrainClient.TurnRequest;
import com.example.backend.assistant.AssistantBrainClient.TurnResponse;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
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

/**
 * Pièces jointes d'Atlas IA (étape 5b) : un PDF ou des photos lus par le modèle pour cette
 * question, puis oubliés ; seuls nom, type et taille restent avec la question.
 */
@BackendE2ETest
class AssistantAttachmentsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-PJ-A";
    private static final String MESSAGES = "/api/v1/assistant/messages";

    @MockitoBean private AssistantBrainClient brain;
    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;

    private final List<TurnRequest> seen = new ArrayList<>();

    @BeforeEach
    void model() {
        agencies.aiOn(A);
        seen.clear();
        when(brain.turn(any()))
                .thenAnswer(
                        inv -> {
                            TurnRequest r = inv.getArgument(0);
                            seen.add(new TurnRequest(List.copyOf(r.messages()), r.tools(), null));
                            return Optional.of(
                                    new TurnResponse("Mandat exclusif de 3 mois.", List.of(), "t"));
                        });
    }

    private static String b64(byte[] b) {
        return Base64.getEncoder().encodeToString(b);
    }

    private static byte[] pdf(int size) {
        byte[] b = new byte[size];
        Arrays.fill(b, (byte) 'x');
        System.arraycopy("%PDF-1.7".getBytes(StandardCharsets.US_ASCII), 0, b, 0, 8);
        return b;
    }

    private static byte[] jpeg(int size) {
        byte[] b = new byte[size];
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        b[2] = (byte) 0xFF;
        return b;
    }

    private static Map<String, Object> file(String name, byte[] content) {
        return Map.of("name", name, "data", b64(content));
    }

    private ResultActions ask(String text, Long conversation, List<Map<String, Object>> files)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("text", text);
        body.put("conversationId", conversation);
        body.put("attachments", files);
        return mockMvc.perform(
                post(MESSAGES)
                        .header(TENANT_HEADER, A)
                        .with(asUser(A, "nadia", "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private int storedMessages() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM assistant_message WHERE org_id = ?", Integer.class, A);
    }

    @Test
    void theModelReadsThePdfAndPhoto_onlyNamesTypesAndSizesAreKept() throws Exception {
        byte[] mandat = pdf(2048);
        String body =
                ask(
                                "Que dit ce mandat ?",
                                null,
                                List.of(
                                        file("C:\\Mes documents\\mandat.pdf", mandat),
                                        file("salon.jpg", jpeg(900))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.question.attachments[0].name").value("mandat.pdf"))
                        .andExpect(jsonPath("$.question.attachments[0].kind").value("PDF"))
                        .andExpect(jsonPath("$.question.attachments[0].size").value(2048))
                        .andExpect(jsonPath("$.question.attachments[1].kind").value("PHOTO"))
                        .andExpect(jsonPath("$.answer.content").value("Mandat exclusif de 3 mois."))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        Message q = seen.get(0).messages().getLast();
        assertThat(q.text()).isEqualTo("Que dit ce mandat ?");
        assertThat(q.attachments())
                .extracting(Attachment::mediaType)
                .containsExactly("application/pdf", "image/jpeg");
        assertThat(q.attachments().get(0).data()).isEqualTo(b64(mandat));

        // Le contenu n'est gardé nulle part.
        String stored =
                String.join(
                        "\n",
                        jdbc.queryForList(
                                "SELECT COALESCE(content,'') || COALESCE(attachments,'') FROM assistant_message WHERE org_id = ?",
                                String.class,
                                A));
        assertThat(stored).contains("mandat.pdf").doesNotContain(b64(mandat).substring(0, 40));

        // La question suivante rappelle les fichiers au modèle, sans leur contenu.
        long id = objectMapper.readTree(body).at("/conversation/id").asLong();
        ask("Et sa durée ?", id, null).andExpect(status().isOk());
        List<Message> second = seen.get(1).messages();
        assertThat(second.get(0).attachments()).isNull();
        assertThat(second.get(0).text())
                .contains("plus disponibles : mandat.pdf, salon.jpg")
                .contains("Que dit ce mandat ?");
        assertThat(second.getLast().attachments()).isNull();

        JsonNode detail =
                objectMapper.readTree(
                        mockMvc.perform(
                                        get("/api/v1/assistant/conversations/" + id)
                                                .header(TENANT_HEADER, A)
                                                .with(asUser(A, "nadia", "AGENT")))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        assertThat(detail.at("/messages/0/attachments/0/name").asText()).isEqualTo("mandat.pdf");
        assertThat(detail.at("/messages/2/attachments").size()).isZero();
    }

    @Test
    void aNineMegabytePdfGoesThrough() throws Exception {
        ask("Résume", null, List.of(file("gros.pdf", pdf(9 * 1024 * 1024))))
                .andExpect(status().isOk());
        assertThat(seen.get(0).messages().getLast().attachments().get(0).data().length())
                .isGreaterThan(12_000_000);
    }

    @Test
    void refusedFilesStopEverything_beforeTheModel() throws Exception {
        byte[] xlsx = {0x50, 0x4B, 0x03, 0x04, 1, 2, 3};
        ask("Lis", null, List.of(file("budget.xlsx", xlsx)))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.detail").value("ATTACHMENT_TYPE"));
        // Un « .pdf » qui n'en est pas un est refusé aussi : le contenu décide.
        ask("Lis", null, List.of(file("faux.pdf", "bonjour".getBytes())))
                .andExpect(status().isUnsupportedMediaType());
        ask(
                        "Lis",
                        null,
                        List.of(
                                file("1.pdf", pdf(10)),
                                file("2.pdf", pdf(10)),
                                file("3.pdf", pdf(10)),
                                file("4.pdf", pdf(10))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("ATTACHMENT_TOO_MANY"));
        ask(
                        "Lis",
                        null,
                        List.of(
                                file("a.pdf", pdf(6 * 1024 * 1024)),
                                file("b.pdf", pdf(5 * 1024 * 1024))))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.detail").value("ATTACHMENT_TOO_LARGE"));
        ask("Lis", null, List.of(file("grande.jpg", jpeg(5 * 1024 * 1024 + 1))))
                .andExpect(status().isPayloadTooLarge());
        ask("Lis", null, List.of(Map.of("name", "x.pdf", "data", "pas du base64 !")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("ATTACHMENT_UNREADABLE"));

        verify(brain, never()).turn(any());
        assertThat(storedMessages()).isZero();
    }

    @Test
    void anEngineThatCannotReadTheFileSaysSo_andNothingIsKept() throws Exception {
        doThrow(new AssistantBrainClient.AttachmentUnsupported()).when(brain).turn(any());
        ask("Lis", null, List.of(file("mandat.pdf", pdf(100))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("ATTACHMENT_UNSUPPORTED"));
        assertThat(storedMessages()).isZero();
    }
}
