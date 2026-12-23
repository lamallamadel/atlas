package com.example.backend.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.backend.assistant.AssistantSettings;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.util.TenantContext;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** SF-29 EX-IAF-002 : une agence avec sa propre clé n'a pas le plafond mensuel d'Atlas. */
class AssistantQuotaOwnKeyTest {

    @AfterEach
    void clearTenant() {
        TenantContext.setOrgId(null);
    }

    @Test
    void customerKeyLiftsMonthlyCap() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        LlmProviderResolver resolver = mock(LlmProviderResolver.class);
        when(resolver.resolve("ORG-A"))
                .thenReturn(Optional.of(new LlmSelection(LlmProvider.ANTHROPIC, "m", null, "sk", true)));
        AssistantSettings settings =
                new AssistantSettings(
                        mock(OrganizationSettingsRepository.class),
                        mock(AgencySubscriptionRepository.class),
                        jdbc,
                        mock(Environment.class),
                        mock(TransactionTemplate.class),
                        resolver);
        TenantContext.setOrgId("ORG-A");

        assertThatCode(settings::requireQuota).doesNotThrowAnyException();
        verifyNoInteractions(jdbc);
        assertThat(settings.usage().limit()).isNull();
    }
}
