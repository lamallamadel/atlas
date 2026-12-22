package com.example.backend.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.backend.brain.BrainProperties;
import java.time.Duration;
import java.util.Locale;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

/**
 * Appelle {@code POST /api/llm/check} du brain avec la configuration à tester. Une erreur du
 * fournisseur devient {@link LlmProviderRefusal} avec son code ; le brain injoignable devient
 * {@code LLM_UNAVAILABLE}. La clé n'est jamais écrite dans un message.
 */
@Component
public class LlmProviderCheckClient {

    static final String HEADER_API_KEY = "X-API-Key";

    private final BrainProperties properties;
    private final ObjectMapper mapper;
    private final RestTemplate rest;

    public LlmProviderCheckClient(BrainProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.rest = new RestTemplate(factory);
    }

    public void check(LlmSelection selection) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HEADER_API_KEY, properties.getAssistant().getApiKey());
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-LLM-Provider", selection.provider().name().toLowerCase(Locale.ROOT));
        headers.set("X-LLM-Model", selection.model());
        if (selection.baseUrl() != null) {
            headers.set("X-LLM-Base-Url", selection.baseUrl());
        }
        headers.set("X-LLM-Api-Key", selection.apiKey());
        try {
            rest.postForEntity(
                    properties.getAssistant().getBaseUrl() + "/api/llm/check",
                    new HttpEntity<>("{}", headers),
                    String.class);
        } catch (HttpStatusCodeException e) {
            throw new LlmProviderRefusal(codeOf(e.getResponseBodyAsString()));
        } catch (ResourceAccessException e) {
            throw new LlmProviderRefusal("LLM_UNAVAILABLE");
        }
    }

    String codeOf(String body) {
        try {
            JsonNode node = mapper.readTree(body == null ? "" : body);
            String code = node.path("code").asText("");
            return code.isBlank() ? "LLM_UNAVAILABLE" : code;
        } catch (Exception e) {
            return "LLM_UNAVAILABLE";
        }
    }
}
