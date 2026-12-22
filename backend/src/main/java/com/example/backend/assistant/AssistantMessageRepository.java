package com.example.backend.assistant;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssistantMessageRepository extends JpaRepository<AssistantMessage, Long> {

    List<AssistantMessage> findByConversationIdOrderByIdAsc(Long conversationId);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query(
            "delete from AssistantMessage m where m.conversationId = :id")
    void deleteByConversation(@org.springframework.data.repository.query.Param("id") Long id);
}
