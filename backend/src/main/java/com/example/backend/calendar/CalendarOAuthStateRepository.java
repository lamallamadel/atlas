package com.example.backend.calendar;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CalendarOAuthStateRepository extends JpaRepository<CalendarOAuthState, Long> {
    Optional<CalendarOAuthState> findByStateHash(String stateHash);
}
