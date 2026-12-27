package com.example.backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;

/** WhatsApp n'est jamais une panne du serveur : seul DOWN ferait répondre 503 au contrôle. */
class WhatsAppHealthIndicatorTest {

    private final WhatsAppProviderConfigRepository configs =
            mock(WhatsAppProviderConfigRepository.class);
    private final OutboundMessageRepository messages = mock(OutboundMessageRepository.class);
    private final WhatsAppHealthIndicator indicator =
            new WhatsAppHealthIndicator(configs, messages);

    @Test
    void withoutConfiguration_isUnknown() {
        when(configs.findAll()).thenReturn(List.of());
        assertThat(indicator.health().getStatus()).isEqualTo(Status.UNKNOWN);
    }

    @Test
    void oneActiveAgency_isUp_evenWhenAnotherIsSwitchedOff() {
        WhatsAppProviderConfig off = config();
        off.setEnabled(false);
        when(configs.findAll()).thenReturn(List.of(off, config()));
        assertThat(indicator.health().getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void failedSends_orAnUnreadableTable_areNotAServerFailure() {
        when(configs.findAll()).thenReturn(List.of(config()));
        when(messages.countByChannelAndCreatedAtAfter(eq(MessageChannel.WHATSAPP), any()))
                .thenReturn(10L);
        assertThat(indicator.health().getStatus()).isEqualTo(Status.UNKNOWN);

        when(configs.findAll()).thenThrow(new IllegalStateException());
        assertThat(indicator.health().getStatus()).isEqualTo(Status.UNKNOWN);
    }

    private static WhatsAppProviderConfig config() {
        WhatsAppProviderConfig c = new WhatsAppProviderConfig();
        c.setEnabled(true);
        c.setApiKeyEncrypted("jeton");
        c.setPhoneNumberId("1000");
        return c;
    }
}
