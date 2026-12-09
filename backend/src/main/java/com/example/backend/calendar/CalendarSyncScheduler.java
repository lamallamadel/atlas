package com.example.backend.calendar;

import com.example.backend.util.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Synchronise les agendas connectés toutes les 10 minutes (chaque agence nommée). */
@Component
public class CalendarSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(CalendarSyncScheduler.class);

    private final CalendarSyncService service;
    private final CalendarConnectionRepository connections;

    public CalendarSyncScheduler(
            CalendarSyncService service, CalendarConnectionRepository connections) {
        this.service = service;
        this.connections = connections;
    }

    @Scheduled(cron = "${atlas.calendar.sync-cron:0 */10 * * * *}")
    public void run() {
        for (CalendarConnection c : connections.findByStatus(CalendarSyncService.CONNECTED)) {
            try {
                TenantContext.setOrgId(c.getOrgId());
                service.syncQuietly(c);
            } catch (RuntimeException e) {
                log.warn("Agenda {} non synchronisé : {}", c.getId(), e.getMessage());
            } finally {
                TenantContext.clear();
            }
        }
    }
}
