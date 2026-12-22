package com.example.backend.assistant;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssistantWhatsAppEventRepository
        extends JpaRepository<AssistantWhatsAppEvent, Long> {

    boolean existsByProviderMessageId(String providerMessageId);

    Optional<AssistantWhatsAppEvent> findByProviderMessageId(String providerMessageId);

    List<AssistantWhatsAppEvent> findByOrgIdAndUserIdAndKindAndCreatedAtAfterOrderByIdAsc(
            String orgId, String userId, String kind, LocalDateTime after);

    Optional<AssistantWhatsAppEvent>
            findFirstByOrgIdAndUserIdAndKindAndConversationIdNotNullAndCreatedAtAfterOrderByIdDesc(
                    String orgId, String userId, String kind, LocalDateTime after);
}
