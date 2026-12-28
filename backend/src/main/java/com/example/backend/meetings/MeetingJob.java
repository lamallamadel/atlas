package com.example.backend.meetings;

import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.platform.SuspendedOrganizations;
import java.time.LocalDateTime;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Chaque minute : rappelle les réunions qui vont commencer, clôt celles où personne n'est venu. */
@Component
class MeetingJob {

    private static final Logger log = LoggerFactory.getLogger(MeetingJob.class);

    private final MeetingRepository meetings;
    private final MeetingService service;
    private final MeetingRoomService rooms;
    private final EntitlementService features;
    private final SuspendedOrganizations suspended;

    MeetingJob(
            MeetingRepository meetings,
            MeetingService service,
            MeetingRoomService rooms,
            EntitlementService features,
            SuspendedOrganizations suspended) {
        this.meetings = meetings;
        this.service = service;
        this.rooms = rooms;
        this.features = features;
        this.suspended = suspended;
    }

    @Scheduled(cron = "${atlas.meetings.cron:0 * * * * *}")
    void run() {
        tick(LocalDateTime.now());
    }

    /** Toutes les 5 minutes : rattrape les messages perdus du serveur de visio. */
    @Scheduled(cron = "${atlas.meetings.video-cron:30 */5 * * * *}")
    void sweepRooms() {
        rooms.sweep(LocalDateTime.now());
    }

    void tick(LocalDateTime now) {
        Set<String> closed = null;
        for (Meeting m : meetings.due(now, now.plusMinutes(MeetingRules.OPENS_MINUTES_BEFORE))) {
            try {
                if (!m.getEndTime().isAfter(now)) {
                    service.endUnattended(m.getId(), m.getOrgId(), now);
                    continue;
                }
                closed = closed == null ? suspended.orgIds() : closed;
                if (!closed.contains(m.getOrgId())
                        && features.isEnabled(m.getOrgId(), Feature.MODULE_MEETING)) {
                    service.remind(m.getId(), m.getOrgId(), now);
                }
            } catch (RuntimeException e) {
                log.warn("Réunion {} non traitée : {}", m.getId(), e.getMessage());
            }
        }
    }
}
