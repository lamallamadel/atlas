package com.example.backend.meetings;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeetingActionRepository extends JpaRepository<MeetingAction, Long> {

    List<MeetingAction> findByMeetingIdOrderById(Long meetingId);

    Optional<MeetingAction> findByIdAndMeetingId(Long id, Long meetingId);

    long countByMeetingId(Long meetingId);

    List<MeetingAction> findByMeetingIdAndSentAtIsNullOrderById(Long meetingId);
}
