package com.example.backend.assistant;

import com.example.backend.llm.LlmBrainHeaders;
import com.example.backend.util.TenantContext;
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
            String content) {

        static Message user(String text) {
            return new Message("user", text, null, null, null);
        }

        static Message assistant(String text, List<ToolCall> calls) {
            return new Message("assistant", text, calls, null, null);
        }

        static Message tool(String callId, String content) {
            return new Message("tool", null, null, callId, content);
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

    public AssistantBrainClient(BrainProperties properties, LlmBrainHeaders llmHeaders) {
        this.properties = properties;
        this.llmHeaders = llmHeaders;
        JdkClientHttpRequestFactory factory =
                new JdkClientHttpRequestFactory(
                        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(
                Duration.ofSeconds(Math.max(10, properties.getAssistant().getTimeoutSeconds())));
        this.rest = new RestTemplate(factory);
    }

    public Optional<TurnResponse> turn(TurnRequest request) {
        for (int attempt = 1; ; attempt++) {
            try {
                HttpHeaders headers = new HttpHeaders();
                headers.set("X-API-Key", properties.getAssistant().getApiKey());
                headers.setContentType(MediaType.APPLICATION_JSON);
                llmHeaders.apply(headers, TenantContext.getOrgId());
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
                log.warn("Assistant : brain répond {}", e.getStatusCode().value());
                return Optional.empty();
            } catch (RuntimeException e) {
                log.warn("Assistant : réponse du brain illisible ({})", e.getMessage());
                return Optional.empty();
            }
        }
    }
}
