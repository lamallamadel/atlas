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
        // Sans agence connue (contexte absent), seul le défaut de la plateforme s'applique.
        Optional<LlmProviderConfig> own =
                orgId == null ? Optional.empty() : repository.findByOrgId(orgId);
        return own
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
