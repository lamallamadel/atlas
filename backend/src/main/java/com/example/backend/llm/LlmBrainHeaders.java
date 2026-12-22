package com.example.backend.llm;

import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/**
 * Pose le fournisseur de l'agence sur un appel du brain (SF-29, R-MCP-06). Sans sélection, rien :
 * le brain garde ses variables. La clé ne sort que dans cet en-tête interne.
 */
@Component
public class LlmBrainHeaders {

    private final LlmProviderResolver resolver;

    public LlmBrainHeaders(LlmProviderResolver resolver) {
        this.resolver = resolver;
    }

    public void apply(HttpHeaders headers, String orgId) {
        Optional<LlmSelection> selection = resolver.resolve(orgId);
        selection.ifPresent(s -> {
            headers.set("X-LLM-Provider", s.provider().name().toLowerCase(Locale.ROOT));
            if (s.model() != null) {
                headers.set("X-LLM-Model", s.model());
            }
            if (s.baseUrl() != null) {
                headers.set("X-LLM-Base-Url", s.baseUrl());
            }
            headers.set("X-LLM-Api-Key", s.apiKey());
        });
    }
}
