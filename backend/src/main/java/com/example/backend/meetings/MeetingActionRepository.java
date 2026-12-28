package com.example.backend.meetings;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeetingActionRepository extends JpaRepository<MeetingAction, Long> {

    List<MeetingAction> findByMeetingIdOrderById(Long meetingId);
}
