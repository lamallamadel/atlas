package com.example.backend.llm;

import com.example.backend.ai.AiFunction;
import com.example.backend.ai.AiSettings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;

@ExtendWith(MockitoExtension.class)
class LlmBrainHeadersTest {

    @Mock LlmProviderResolver resolver;

    @Test
    void headersSentWhenAgencyHasProvider() {
        when(resolver.resolve(any(), any()))
                .thenReturn(Optional.of(new LlmSelection(LlmProvider.OPENAI, "gpt-x", null, "sk-agency", true)));
        HttpHeaders headers = new HttpHeaders();

        headers(resolver).apply(headers, "ORG-A", AiFunction.ASSISTANT, java.util.List.of());

        assertThat(headers.getFirst("X-LLM-Provider")).isEqualTo("openai");
        assertThat(headers.getFirst("X-LLM-Model")).isEqualTo("gpt-x");
        assertThat(headers.getFirst("X-LLM-Api-Key")).isEqualTo("sk-agency");
        assertThat(headers.get("X-LLM-Base-Url")).isNull();
    }

    @Test
    void noHeadersWhenNoSelection() {
        when(resolver.resolve(any(), any())).thenReturn(Optional.empty());
        HttpHeaders headers = new HttpHeaders();

        headers(resolver).apply(headers, "ORG-A", AiFunction.ASSISTANT, java.util.List.of());

        assertThat(headers.getFirst("X-LLM-Allowed")).isEqualTo("1");
        assertThat(headers.getFirst("X-LLM-Provider")).isNull();
    }

    private static LlmBrainHeaders headers(LlmProviderResolver resolver) {
        AiSettings settings = org.mockito.Mockito.mock(AiSettings.class);
        when(settings.of("ORG-A"))
                .thenReturn(
                        new AiSettings.State(
                                true, AiSettings.Region.STANDARD, false, java.util.Set.of(), null));
        return new LlmBrainHeaders(resolver, null, settings, null);
    }
}
