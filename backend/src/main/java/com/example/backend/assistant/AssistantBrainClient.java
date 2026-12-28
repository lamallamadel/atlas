package com.example.backend.assistant;

import com.example.backend.llm.LlmBrainHeaders;
import com.example.backend.util.TenantContext;
import com.example.backend.ai.AiFunction;
import com.example.backend.brain.BrainProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

/**
 * Un tour du modèle de l'assistant ({@code POST /api/assistant/turn} du brain). Vide : pas de
 * modèle réglé, brain injoignable ou réponse inutilisable. Une connexion coupée est réessayée une
 * fois (le brain peut avoir fermé une connexion gardée ouverte).
 */
@Component
public class AssistantBrainClient {

    private static final Logger log = LoggerFactory.getLogger(AssistantBrainClient.class);

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Message(
            String role,
            String text,
            @JsonProperty("tool_calls") List<ToolCall> toolCalls,
            @JsonProperty("tool_call_id") String toolCallId,
            String content,
            List<Attachment> attachments) {

        static Message user(String text) {
            return new Message("user", text, null, null, null, null);
        }

        static Message user(String text, List<Attachment> attachments) {
            return new Message(
                    "user",
                    text,
                    null,
                    null,
                    null,
                    attachments == null || attachments.isEmpty() ? null : attachments);
        }

        static Message assistant(String text, List<ToolCall> calls) {
            return new Message("assistant", text, calls, null, null, null);
        }

        static Message tool(String callId, String content) {
            return new Message("tool", null, null, callId, content, null);
        }
    }

    /** Pièce jointe lue par le modèle pour cette question ; {@code data} en base64. */
    public record Attachment(
            String name, @JsonProperty("media_type") String mediaType, String data) {}

    /** Le moteur réglé ne lit pas ces pièces jointes (PDF sans Claude, moteur de développement). */
    public static class AttachmentUnsupported extends RuntimeException {
        AttachmentUnsupported() {
            super("ATTACHMENT_UNSUPPORTED");
        }
    }

    public record ToolCall(String id, String name, Map<String, Object> input) {}

    public record Tool(
            String name,
            String description,
            @JsonProperty("input_schema") Map<String, Object> inputSchema) {}

    public record TurnRequest(List<Message> messages, List<Tool> tools, String context) {}

    public record TurnResponse(
            String text, @JsonProperty("tool_calls") List<ToolCall> toolCalls, String engine) {}

    private final BrainProperties properties;
    private final RestTemplate rest;
    private final LlmBrainHeaders llmHeaders;

    /** Suggestion au Tab : réponse en moins de 3 s, sinon on s'en passe. */
    private final RestTemplate quick;

    public AssistantBrainClient(BrainProperties properties, LlmBrainHeaders llmHeaders) {
        this.properties = properties;
        this.llmHeaders = llmHeaders;
        JdkClientHttpRequestFactory factory =
                new JdkClientHttpRequestFactory(
                        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(
                Duration.ofSeconds(Math.max(10, properties.getAssistant().getTimeoutSeconds())));
        this.rest = new RestTemplate(factory);
        llmHeaders.watch(this.rest);
        JdkClientHttpRequestFactory fast =
                new JdkClientHttpRequestFactory(
                        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        fast.setReadTimeout(Duration.ofSeconds(3));
        this.quick = new RestTemplate(fast);
        llmHeaders.watch(this.quick);
    }

    public record CompleteRequest(String text, String context) {}

    public record CompleteResponse(String completion, String engine) {}

    /** Suite proposée par le modèle pour la question tapée ; vide si le modèle ne répond pas. */
    public Optional<String> complete(String text, String context) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("X-API-Key", properties.getAssistant().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            if (!llmHeaders.apply(
                    headers, TenantContext.getOrgId(), AiFunction.SUGGESTION, List.of("question"))) {
                return Optional.empty();
            }
            CompleteResponse r =
                    quick.postForObject(
                            properties.getAssistant().getBaseUrl() + "/api/assistant/complete",
                            new HttpEntity<>(new CompleteRequest(text, context), headers),
                            CompleteResponse.class);
            return Optional.ofNullable(r).map(CompleteResponse::completion);
        } catch (RuntimeException e) {
            log.debug("Assistant : pas de suggestion du modèle ({})", e.getMessage());
            return Optional.empty();
        }
    }

    /** Ce qui part au modèle, par nom : question, outils lus, pièces jointes. */
    static List<String> sent(TurnRequest request) {
        java.util.Set<String> names = new java.util.LinkedHashSet<>(List.of("question"));
        for (Message m : request.messages()) {
            if (m.toolCalls() != null) {
                m.toolCalls().forEach(c -> names.add(c.name().replaceAll("[^a-z_]", "")));
            }
            if (m.attachments() != null) {
                names.add("pieces_jointes");
            }
        }
        return List.copyOf(names);
    }

    public Optional<TurnResponse> turn(TurnRequest request) {
        for (int attempt = 1; ; attempt++) {
            try {
                HttpHeaders headers = new HttpHeaders();
                headers.set("X-API-Key", properties.getAssistant().getApiKey());
                headers.setContentType(MediaType.APPLICATION_JSON);
                llmHeaders.apply(
                        headers, TenantContext.getOrgId(), AiFunction.ASSISTANT, sent(request));
                TurnResponse r =
                        rest.postForObject(
                                properties.getAssistant().getBaseUrl() + "/api/assistant/turn",
                                new HttpEntity<>(request, headers),
                                TurnResponse.class);
                return Optional.ofNullable(r);
            } catch (ResourceAccessException e) {
                // Une coupure se réessaie ; un délai dépassé non (le modèle a déjà pris une
                // minute).
                if (attempt >= 2 || e.getCause() instanceof java.net.http.HttpTimeoutException) {
                    log.warn("Assistant : brain injoignable ({})", e.getMessage());
                    return Optional.empty();
                }
            } catch (HttpStatusCodeException e) {
                if (e.getStatusCode().value() == 422
                        && e.getResponseBodyAsString().contains("ATTACHMENT_UNSUPPORTED")) {
                    throw new AttachmentUnsupported();
                }
                log.warn("Assistant : brain répond {}", e.getStatusCode().value());
                return Optional.empty();
            } catch (RuntimeException e) {
                log.warn("Assistant : réponse du brain illisible ({})", e.getMessage());
                return Optional.empty();
            }
        }
    }
}
