package com.example.backend.meetings;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeetingDecisionRepository extends JpaRepository<MeetingDecision, Long> {

    List<MeetingDecision> findByMeetingIdOrderById(Long meetingId);

    Optional<MeetingDecision> findByIdAndMeetingId(Long id, Long meetingId);

    long countByMeetingId(Long meetingId);
}
