package com.example.backend.assistant;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssistantScheduleRunRepository extends JpaRepository<AssistantScheduleRun, Long> {

    boolean existsByScheduleIdAndRunKey(Long scheduleId, String runKey);

    Optional<AssistantScheduleRun> findFirstByScheduleIdOrderByIdDesc(Long scheduleId);
}
