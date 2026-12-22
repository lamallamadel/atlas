package com.example.backend.llm;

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
        when(resolver.resolve("ORG-A"))
                .thenReturn(Optional.of(new LlmSelection(LlmProvider.OPENAI, "gpt-x", null, "sk-agency", true)));
        HttpHeaders headers = new HttpHeaders();

        new LlmBrainHeaders(resolver, null).apply(headers, "ORG-A");

        assertThat(headers.getFirst("X-LLM-Provider")).isEqualTo("openai");
        assertThat(headers.getFirst("X-LLM-Model")).isEqualTo("gpt-x");
        assertThat(headers.getFirst("X-LLM-Api-Key")).isEqualTo("sk-agency");
        assertThat(headers.get("X-LLM-Base-Url")).isNull();
    }

    @Test
    void noHeadersWhenNoSelection() {
        when(resolver.resolve(any())).thenReturn(Optional.empty());
        HttpHeaders headers = new HttpHeaders();

        new LlmBrainHeaders(resolver, null).apply(headers, "ORG-A");

        assertThat(headers.toSingleValueMap().keySet().stream().filter(k -> k.startsWith("X-LLM-")).toList()).isEmpty();
    }
}
