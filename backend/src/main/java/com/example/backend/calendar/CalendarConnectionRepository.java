package com.example.backend.calendar;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CalendarConnectionRepository extends JpaRepository<CalendarConnection, Long> {
    Optional<CalendarConnection> findByOrgIdAndUserId(String orgId, String userId);

    List<CalendarConnection> findByStatus(String status);
}
