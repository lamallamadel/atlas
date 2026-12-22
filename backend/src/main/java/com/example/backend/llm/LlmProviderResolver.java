package com.example.backend.llm;

import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Fournisseur d'une agence : sa ligne, sinon la ligne plateforme, sinon rien (le brain garde alors
 * les variables du serveur). Ne lit jamais une autre agence.
 */
@Service
public class LlmProviderResolver {

    private final LlmProviderConfigRepository repository;

    public LlmProviderResolver(LlmProviderConfigRepository repository) {
        this.repository = repository;
    }

    public Optional<LlmSelection> resolve(String orgId) {
        return repository
                .findByOrgId(orgId)
                .map(c -> selection(c, true))
                .or(
                        () ->
                                repository
                                        .findByOrgId(LlmProviderConfig.PLATFORM_ORG)
                                        .map(c -> selection(c, false)));
    }

    static LlmSelection selection(LlmProviderConfig c, boolean ownedByAgency) {
        return new LlmSelection(
                c.getProvider(), c.getModel(), c.getBaseUrl(), c.getApiKey(), ownedByAgency);
    }
}
