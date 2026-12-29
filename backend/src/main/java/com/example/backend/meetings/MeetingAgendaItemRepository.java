package com.example.backend.meetings;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeetingAgendaItemRepository extends JpaRepository<MeetingAgendaItem, Long> {

    List<MeetingAgendaItem> findByMeetingIdOrderByPosition(Long meetingId);

    Optional<MeetingAgendaItem> findByIdAndMeetingId(Long id, Long meetingId);
}
