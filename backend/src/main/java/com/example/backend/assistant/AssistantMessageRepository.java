package com.example.backend.assistant;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssistantMessageRepository extends JpaRepository<AssistantMessage, Long> {

    List<AssistantMessage> findByConversationIdOrderByIdAsc(Long conversationId);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query(
            "delete from AssistantMessage m where m.conversationId = :id")
    void deleteByConversation(@org.springframework.data.repository.query.Param("id") Long id);

    /** Dernières questions de l'utilisateur, pour la suggestion au Tab sans IA. */
    @org.springframework.data.jpa.repository.Query(
            "SELECT m.content FROM AssistantMessage m, AssistantConversation c WHERE"
                    + " m.conversationId = c.id AND c.userId = :userId AND m.role = 'USER'"
                    + " ORDER BY m.id DESC")
    java.util.List<String> recentQuestions(
            @org.springframework.data.repository.query.Param("userId") String userId,
            org.springframework.data.domain.Pageable page);
}
