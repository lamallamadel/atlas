package com.example.backend.llm;

import com.example.backend.util.TenantContext;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

/**
 * Pose le fournisseur de l'agence sur un appel du brain (SF-29, R-MCP-06). Sans sélection, rien :
 * le brain garde ses variables. La clé ne sort que dans cet en-tête interne.
 */
@Component
public class LlmBrainHeaders {

    static final String FAILURE = "X-LLM-Failure";

    private final LlmProviderResolver resolver;
    private final LlmFailureAlerts alerts;

    public LlmBrainHeaders(LlmProviderResolver resolver, LlmFailureAlerts alerts) {
        this.resolver = resolver;
        this.alerts = alerts;
    }

    /** Écoute les réponses du brain : une clé d'agence en échec durable prévient l'administrateur. */
    public void watch(RestTemplate rest) {
        rest.getInterceptors()
                .add(
                        (request, body, execution) -> {
                            ClientHttpResponse response = execution.execute(request, body);
                            String code = response.getHeaders().getFirst(FAILURE);
                            if (code != null) {
                                alerts.report(TenantContext.getOrgId(), code);
                            }
                            return response;
                        });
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
