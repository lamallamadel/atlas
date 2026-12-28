package com.example.backend.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class LlmProviderServiceTest {

    private static final String ORG = "ORG-A";
    private static final String SECRET = "sk-ant-SECRET-123";

    @Mock LlmProviderConfigRepository repository;
    @Mock LlmProviderCheckClient checkClient;

    private LlmProviderService service() {
        return new LlmProviderService(
                repository, checkClient, org.mockito.Mockito.mock(com.example.backend.ai.AiSettings.class));
    }

    @Test
    void trimsPastedKey() {
        when(repository.findByOrgId(ORG)).thenReturn(Optional.empty());
        when(repository.save(any(LlmProviderConfig.class))).thenAnswer(i -> i.getArgument(0));

        service().save(ORG, "admin", anthropic("  sk-ant-abc \n"));

        ArgumentCaptor<LlmSelection> sent = ArgumentCaptor.forClass(LlmSelection.class);
        verify(checkClient).check(sent.capture());
        assertThat(sent.getValue().apiKey()).isEqualTo("sk-ant-abc");
        ArgumentCaptor<LlmProviderConfig> saved = ArgumentCaptor.forClass(LlmProviderConfig.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getApiKey()).isEqualTo("sk-ant-abc");
        assertThat(saved.getValue().getOrgId()).isEqualTo(ORG);
    }

    @Test
    void refusesInternalAddress() {
        for (String url : new String[] {"http://api.example.com", "https://localhost", "https://10.0.0.5", "https://169.254.169.254"}) {
            assertThatThrownBy(() -> service().save(ORG, "admin", new LlmProviderService.SaveRequest(LlmProvider.OPENAI_COMPATIBLE, "m", url, SECRET, true)))
                    .isInstanceOfSatisfying(
                            ResponseStatusException.class,
                            e -> {
                                assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                                assertThat(e.getReason()).isEqualTo("LLM_BASE_URL_REFUSED");
                            });
        }
        verify(checkClient, never()).check(any());
    }

    /** Adresse connue du brain : celle qu'on enverrait est ignorée. */
    @Test
    void cerebrasNeedsNoAddress() {
        when(repository.findByOrgId(ORG)).thenReturn(Optional.empty());
        when(repository.save(any(LlmProviderConfig.class))).thenAnswer(i -> i.getArgument(0));

        LlmProviderView view =
                service()
                        .save(
                                ORG,
                                "admin",
                                new LlmProviderService.SaveRequest(
                                        LlmProvider.CEREBRAS, "qwen-3.8-27b", "https://autre.example.com", SECRET, true));

        ArgumentCaptor<LlmSelection> sent = ArgumentCaptor.forClass(LlmSelection.class);
        verify(checkClient).check(sent.capture());
        assertThat(sent.getValue().provider()).isEqualTo(LlmProvider.CEREBRAS);
        assertThat(sent.getValue().baseUrl()).isNull();
        assertThat(view.baseUrl()).isNull();
    }

    @Test
    void failedCheckKeepsPreviousConfig() {
        org.mockito.Mockito.doThrow(new LlmProviderRefusal("LLM_MODEL_REFUSED")).when(checkClient).check(any());

        assertThatThrownBy(() -> service().save(ORG, "admin", anthropic(SECRET)))
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        e -> assertThat(e.getReason()).isEqualTo("LLM_MODEL_REFUSED"));
        verify(repository, never()).save(any());
    }

    @Test
    void viewNeverContainsKey() {
        LlmProviderConfig row = new LlmProviderConfig();
        row.setProvider(LlmProvider.ANTHROPIC);
        row.setModel("claude-test");
        row.setApiKey(SECRET);
        row.setVerifiedAt(LocalDateTime.of(2026, 12, 22, 10, 0));
        LlmProviderView view = LlmProviderService.view(row, true);

        assertThat(view.toString()).doesNotContain(SECRET);
        assertThat(java.util.Arrays.stream(LlmProviderView.class.getRecordComponents()).map(c -> c.getName()))
                .doesNotContain("apiKey");
    }

    @Test
    void requiresKeyAndModel() {
        assertThatThrownBy(() -> service().save(ORG, "admin", new LlmProviderService.SaveRequest(LlmProvider.ANTHROPIC, "m", null, "  ", true)))
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        e -> assertThat(e.getReason()).isEqualTo("LLM_KEY_REQUIRED"));
    }

    @Test
    void refusesKeyWithInvisibleOrAccentedCharacter() {
        for (String key : new String[] {"sk-\u200babc", "sk-abc\u00e9", "\u2022\u2022\u2022", "sk-\u0007abc"}) {
            assertThatThrownBy(() -> service().save(ORG, "admin", anthropic(key)))
                    .isInstanceOfSatisfying(
                            ResponseStatusException.class,
                            e -> {
                                assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                                assertThat(e.getReason()).isEqualTo("LLM_KEY_INVALID");
                            });
        }
        verify(checkClient, never()).check(any());
    }

    @Test
    void networkFailureIsAnOutageNotARefusal() {
        assertThat(LlmProviderService.refusalStatus("LLM_UNREACHABLE"))
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(LlmProviderService.refusalStatus("LLM_KEY_REFUSED")).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private static LlmProviderService.SaveRequest anthropic(String key) {
        return new LlmProviderService.SaveRequest(LlmProvider.ANTHROPIC, "claude-test", null, key, true);
    }
}
