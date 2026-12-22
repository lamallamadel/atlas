package com.example.backend.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LlmProviderResolverTest {

    private static final String ORG = "ORG-A";

    @Mock LlmProviderConfigRepository repository;

    @Test
    void resolverPrefersAgencyThenPlatformThenEmpty() {
        LlmProviderConfig agency = row(LlmProvider.OPENAI, "sk-agency");
        LlmProviderConfig platform = row(LlmProvider.ANTHROPIC, "sk-platform");
        LlmProviderResolver resolver = new LlmProviderResolver(repository);

        when(repository.findByOrgId(ORG)).thenReturn(Optional.of(agency));
        when(repository.findByOrgId(LlmProviderConfig.PLATFORM_ORG)).thenReturn(Optional.of(platform));
        assertThat(resolver.resolve(ORG)).hasValueSatisfying(s -> {
            assertThat(s.provider()).isEqualTo(LlmProvider.OPENAI);
            assertThat(s.ownedByAgency()).isTrue();
        });

        when(repository.findByOrgId(ORG)).thenReturn(Optional.empty());
        assertThat(resolver.resolve(ORG)).hasValueSatisfying(s -> {
            assertThat(s.provider()).isEqualTo(LlmProvider.ANTHROPIC);
            assertThat(s.ownedByAgency()).isFalse();
        });

        when(repository.findByOrgId(LlmProviderConfig.PLATFORM_ORG)).thenReturn(Optional.empty());
        assertThat(resolver.resolve(ORG)).isEmpty();
    }

    /**
     * Une clé d'agence en échec ne doit pas faire basculer la sélection sur la ligne plateforme :
     * le résolveur renvoie toujours celle de l'agence (EX-IAF-004).
     */
    @Test
    void agencyKeyFailureNeverFallsBack() {
        when(repository.findByOrgId(ORG)).thenReturn(Optional.of(row(LlmProvider.OPENAI, "sk-bad")));
        assertThat(new LlmProviderResolver(repository).resolve(ORG))
                .hasValueSatisfying(s -> {
                    assertThat(s.ownedByAgency()).isTrue();
                    assertThat(s.apiKey()).isEqualTo("sk-bad");
                });
        verify(repository, never()).findByOrgId(LlmProviderConfig.PLATFORM_ORG);
    }

    private static LlmProviderConfig row(LlmProvider provider, String key) {
        LlmProviderConfig c = new LlmProviderConfig();
        c.setProvider(provider);
        c.setModel("m");
        c.setApiKey(key);
        return c;
    }
}
