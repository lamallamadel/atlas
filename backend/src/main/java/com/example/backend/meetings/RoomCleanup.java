package com.example.backend.meetings;

import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Ferme une salle ou en fait sortir quelqu'un, une fois la décision enregistrée. Une panne de visio
 * n'annule rien : {@link MeetingRoomService#sweep} ferme ensuite les salles restées ouvertes. Fait
 * en arrière-plan, dans l'ordre : personne n'attend le serveur de visio pour enregistrer.
 */
@Component
class RoomCleanup {

    private static final Logger log = LoggerFactory.getLogger(RoomCleanup.class);

    private final VideoGateway video;
    private final ExecutorService queue =
            new ThreadPoolExecutor(
                    1,
                    1,
                    0,
                    TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(500),
                    Thread.ofPlatform().daemon().name("visio-menage").factory());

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
                            queue.execute(() -> run(meeting, work));
                        } catch (RejectedExecutionException e) {
                            log.warn("Salle de la réunion {} : trop d'attente", meeting);
                        }
                    }
                });
    }

    private static void run(Long meeting, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            log.warn("Salle de la réunion {} : {}", meeting, e.getMessage());
        }
    }

    @PreDestroy
    void stop() {
        queue.shutdown();
    }
}
