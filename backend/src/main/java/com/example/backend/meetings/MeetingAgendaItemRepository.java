package com.example.backend.meetings;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeetingAgendaItemRepository extends JpaRepository<MeetingAgendaItem, Long> {

    List<MeetingAgendaItem> findByMeetingIdOrderByPosition(Long meetingId);
}
