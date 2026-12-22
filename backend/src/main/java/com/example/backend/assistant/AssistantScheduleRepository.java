package com.example.backend.assistant;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AssistantScheduleRepository extends JpaRepository<AssistantSchedule, Long> {

    List<AssistantSchedule> findByUserId(String userId);

    Optional<AssistantSchedule> findByUserIdAndKind(String userId, AssistantScheduleKind kind);

    /** Toutes agences confondues : appelé par la tâche de fond, sans filtre d'agence actif. */
    @Query("SELECT s FROM AssistantSchedule s WHERE s.enabled = true ORDER BY s.orgId, s.id")
    List<AssistantSchedule> findAllEnabled();
}
