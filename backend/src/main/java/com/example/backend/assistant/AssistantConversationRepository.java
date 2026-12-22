package com.example.backend.assistant;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AssistantConversationRepository
        extends JpaRepository<AssistantConversation, Long> {

    Optional<AssistantConversation> findByIdAndUserId(Long id, String userId);

    /**
     * Conversations de l'utilisateur, la plus récente d'abord ; {@code q} cherche dans le titre et
     * les messages.
     */
    @Query(
            "select c from AssistantConversation c where c.userId = :userId and (:q is null"
                    + " or lower(c.title) like :q or exists (select 1 from AssistantMessage m"
                    + " where m.conversationId = c.id and lower(m.content) like :q))"
                    + " order by c.updatedAt desc, c.id desc")
    List<AssistantConversation> findForUser(
            @Param("userId") String userId, @Param("q") String q, Pageable pageable);
}
