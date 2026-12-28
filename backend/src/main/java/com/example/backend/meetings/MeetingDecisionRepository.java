package com.example.backend.meetings;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeetingDecisionRepository extends JpaRepository<MeetingDecision, Long> {

    List<MeetingDecision> findByMeetingIdOrderById(Long meetingId);
}
