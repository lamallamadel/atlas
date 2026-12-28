package com.example.backend.assistant;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AssistantActionRepository extends JpaRepository<AssistantAction, Long> {

    List<AssistantAction> findByConversationIdOrderByIdAsc(Long conversationId);

    List<AssistantAction> findByDossierIdAndUserIdOrderByIdDesc(
            Long dossierId, String userId, org.springframework.data.domain.Pageable page);

    Optional<AssistantAction> findByIdAndUserId(Long id, String userId);

    @Modifying(flushAutomatically = true)
    @Query("delete from AssistantAction a where a.conversationId = :conversationId")
    void deleteByConversation(Long conversationId);
}
