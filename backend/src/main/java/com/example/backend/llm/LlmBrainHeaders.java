package com.example.backend.llm;

import com.example.backend.ai.AiCallLog;
import com.example.backend.ai.AiFunction;
import com.example.backend.ai.AiSettings;
import com.example.backend.util.TenantContext;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

/**
 * Permet un appel à un modèle et pose le fournisseur de l'agence (SF-27, A8 ; SF-29, R-MCP-06).
 * Agence sans IA allumée, ou région sans fournisseur : aucun en-tête, et le brain n'appelle alors
 * aucun modèle. La clé ne sort que dans cet en-tête interne.
 */
@Component
public class LlmBrainHeaders {

    static final String FAILURE = "X-LLM-Failure";
    static final String USAGE = "X-LLM-Usage";
    static final String ALLOWED = "X-LLM-Allowed";
    static final String FUNCTION = "X-LLM-Function";
    static final String FIELDS = "X-LLM-Fields";
    static final String TIER = "X-LLM-Tier";

    private final LlmProviderResolver resolver;
    private final LlmFailureAlerts alerts;
    private final AiSettings settings;
    private final AiCallLog calls;

    /** Null dans les tests qui ne regardent que le fournisseur : IA rapide, photos permises. */
    private final AiTier tiers;

    public LlmBrainHeaders(
            LlmProviderResolver resolver,
            LlmFailureAlerts alerts,
            AiSettings settings,
            AiCallLog calls) {
        this(resolver, alerts, settings, calls, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public LlmBrainHeaders(
            LlmProviderResolver resolver,
            LlmFailureAlerts alerts,
            AiSettings settings,
            AiCallLog calls,
            AiTier tiers) {
        this.resolver = resolver;
        this.alerts = alerts;
        this.settings = settings;
        this.calls = calls;
        this.tiers = tiers;
    }

    /**
     * Écoute les réponses du brain : une clé d'agence en échec durable prévient l'administrateur,
     * et chaque appel à un modèle est journalisé.
     */
    public void watch(RestTemplate rest) {
        rest.getInterceptors()
                .add(
                        (request, body, execution) -> {
                            ClientHttpResponse response = execution.execute(request, body);
                            String org = TenantContext.getOrgId();
                            String usage = response.getHeaders().getFirst(USAGE);
                            if (usage != null) {
                                calls.record(
                                        org,
                                        request.getHeaders().getFirst(FUNCTION),
                                        request.getHeaders().getFirst(FIELDS),
                                        request.getHeaders().getFirst(TIER),
                                        usage);
                            }
                            String code = response.getHeaders().getFirst(FAILURE);
                            if (code != null) {
                                alerts.report(org, code);
                            }
                            return response;
                        });
    }

    /**
     * @param fields nom des champs envoyés, pour le journal ; jamais leur contenu
     * @return faux si aucun modèle ne sera appelé
     */
    public boolean apply(
            HttpHeaders headers, String orgId, AiFunction function, List<String> fields) {
        AiSettings.State state = settings.of(orgId);
        if (!state.generative() || (function == AiFunction.PHOTOS && !state.files())) {
            return false;
        }
        // Lecture des photos : à partir du niveau Agence (grille du 2026-12-29).
        if (function == AiFunction.PHOTOS && tiers != null && !tiers.readsFiles(orgId)) {
            return false;
        }
        Optional<LlmSelection> selection = resolver.resolve(orgId, state.region());
        if (selection.isEmpty() && state.region() == AiSettings.Region.EUROPE) {
            return false;
        }
        headers.set(ALLOWED, "1");
        headers.set(FUNCTION, function.name());
        if (!fields.isEmpty()) {
            headers.set(FIELDS, String.join(",", fields));
        }
        // Niveau d'intelligence : seulement sur les moteurs d'Atlas, jamais sur la clé de l'agence.
        if (tiers != null && selection.map(s -> !s.ownedByAgency()).orElse(true)) {
            headers.set(TIER, tiers.levelFor(orgId, function).name());
        }
        selection.ifPresent(
                s -> {
                    headers.set("X-LLM-Provider", s.provider().name().toLowerCase(Locale.ROOT));
                    if (s.model() != null) {
                        headers.set("X-LLM-Model", s.model());
                    }
                    if (s.baseUrl() != null) {
                        headers.set("X-LLM-Base-Url", s.baseUrl());
                    }
                    headers.set("X-LLM-Api-Key", s.apiKey());
                });
        return true;
    }
}
