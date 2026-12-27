package com.example.backend.config;

import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.OutboundMessageStatus;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component("whatsapp")
@Profile("!test")
public class WhatsAppHealthIndicator implements HealthIndicator {

    private final WhatsAppProviderConfigRepository providerConfigRepository;
    private final OutboundMessageRepository outboundMessageRepository;

    public WhatsAppHealthIndicator(
            WhatsAppProviderConfigRepository providerConfigRepository,
            OutboundMessageRepository outboundMessageRepository) {
        this.providerConfigRepository = providerConfigRepository;
        this.outboundMessageRepository = outboundMessageRepository;
    }

    /**
     * WhatsApp est facultatif et propre à chaque agence : il renseigne le détail, mais ne déclare
     * jamais le serveur en panne (UNKNOWN laisse l'état général aux autres contrôles).
     */
    @Override
    public Health health() {
        Health.Builder builder = Health.unknown();

        try {
            if (!checkProviderConfig(builder)) {
                return builder.withDetail("message", "No active WhatsApp provider configuration")
                        .build();
            }

            if (!checkRecentSendSuccessRate(builder)) {
                return builder.withDetail(
                                "message", "WhatsApp send success rate is below threshold")
                        .build();
            }

            return builder.up().withDetail("message", "WhatsApp provider is healthy").build();

        } catch (Exception e) {
            return builder.withDetail("message", "Error checking WhatsApp health")
                    .withDetail("error", String.valueOf(e.getMessage()))
                    .build();
        }
    }

    /** Vrai si au moins une agence a une configuration active et complète. */
    private boolean checkProviderConfig(Health.Builder builder) {
        List<WhatsAppProviderConfig> configs = providerConfigRepository.findAll();
        long active = configs.stream().filter(WhatsAppHealthIndicator::isUsable).count();
        builder.withDetail("providerConfigs", configs.size())
                .withDetail("activeProviderConfigs", active);
        return active > 0;
    }

    private static boolean isUsable(WhatsAppProviderConfig config) {
        return config.isEnabled()
                && config.getApiKeyEncrypted() != null
                && !config.getApiKeyEncrypted().isEmpty()
                && config.getPhoneNumberId() != null
                && !config.getPhoneNumberId().isEmpty();
    }

    private boolean checkRecentSendSuccessRate(Health.Builder builder) {
        try {
            LocalDateTime last10Minutes = LocalDateTime.now().minusMinutes(10);

            long totalSent =
                    outboundMessageRepository.countByChannelAndCreatedAtAfter(
                            MessageChannel.WHATSAPP, last10Minutes);

            long successful =
                    outboundMessageRepository.countByChannelAndStatusAndCreatedAtAfter(
                            MessageChannel.WHATSAPP, OutboundMessageStatus.SENT, last10Minutes);

            long delivered =
                    outboundMessageRepository.countByChannelAndStatusAndCreatedAtAfter(
                            MessageChannel.WHATSAPP,
                            OutboundMessageStatus.DELIVERED,
                            last10Minutes);

            long failed =
                    outboundMessageRepository.countByChannelAndStatusAndCreatedAtAfter(
                            MessageChannel.WHATSAPP, OutboundMessageStatus.FAILED, last10Minutes);

            long successfulTotal = successful + delivered;

            double successRate = totalSent > 0 ? (double) successfulTotal / totalSent : 1.0;

            builder.withDetail("last10MinutesTotal", totalSent)
                    .withDetail("last10MinutesSuccessful", successfulTotal)
                    .withDetail("last10MinutesFailed", failed)
                    .withDetail("successRate", String.format("%.2f%%", successRate * 100));

            if (totalSent > 0 && successRate < 0.5) {
                return false;
            }

            return true;

        } catch (Exception e) {
            builder.withDetail("recentSendCheckError", String.valueOf(e.getMessage()));
            return true;
        }
    }
}
