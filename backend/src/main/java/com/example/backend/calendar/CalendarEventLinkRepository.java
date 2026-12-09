package com.example.backend.calendar;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CalendarEventLinkRepository extends JpaRepository<CalendarEventLink, Long> {
    List<CalendarEventLink> findByConnectionId(Long connectionId);

    Optional<CalendarEventLink> findByConnectionIdAndAppointmentId(
            Long connectionId, Long appointmentId);

    long countByConnectionId(Long connectionId);
}
