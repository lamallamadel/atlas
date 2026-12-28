package com.example.backend.llm;

import com.example.backend.ai.AiSettings;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Fournisseur d'une agence : sa ligne, sinon la ligne d'Atlas pour la région choisie. Sans ligne :
 * région standard, le brain garde les variables du serveur ; région Europe, aucun modèle. Ne lit
 * jamais une autre agence.
 */
@Service
public class LlmProviderResolver {

    private final LlmProviderConfigRepository repository;
    private final AiSettings settings;

    public LlmProviderResolver(LlmProviderConfigRepository repository, AiSettings settings) {
        this.repository = repository;
        this.settings = settings;
    }

    public Optional<LlmSelection> resolve(String orgId) {
        return resolve(orgId, settings.of(orgId).region());
    }

    public Optional<LlmSelection> resolve(String orgId, AiSettings.Region region) {
        // Sans agence connue (contexte absent), seul le défaut de la plateforme s'applique.
        Optional<LlmProviderConfig> own =
                orgId == null ? Optional.empty() : repository.findByOrgId(orgId);
        return own.map(c -> selection(c, true))
                .or(
                        () ->
                                repository
                                        .findByOrgId(LlmProviderConfig.platformOf(region))
                                        .map(c -> selection(c, false)));
    }

    static LlmSelection selection(LlmProviderConfig c, boolean ownedByAgency) {
        return new LlmSelection(
                c.getProvider(), c.getModel(), c.getBaseUrl(), c.getApiKey(), ownedByAgency);
    }
}
