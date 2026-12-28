package com.example.backend.meetings;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Ferme une salle ou en fait sortir quelqu'un, une fois la décision enregistrée. Une panne de visio
 * n'annule rien : {@link MeetingRoomService#sweep} ferme ensuite les salles restées ouvertes.
 */
@Component
class RoomCleanup {

    private static final Logger log = LoggerFactory.getLogger(RoomCleanup.class);

    private final VideoGateway video;

    RoomCleanup(VideoGateway video) {
        this.video = video;
    }

    void close(Meeting m) {
        String room = m.getRoomKey();
        afterCommit(m.getId(), () -> video.deleteRoom(room));
    }

    void remove(Meeting m, List<MeetingParticipant> gone) {
        String room = m.getRoomKey();
        for (MeetingParticipant p : gone) {
            Long id = p.getId();
            afterCommit(m.getId(), () -> video.removeParticipant(room, id));
        }
    }

    private void afterCommit(Long meeting, Runnable work) {
        if (!video.ready()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            work.run();
                        } catch (VideoUnavailableException e) {
                            log.warn("Salle de la réunion {} : {}", meeting, e.getMessage());
                        }
                    }
                });
    }
}
