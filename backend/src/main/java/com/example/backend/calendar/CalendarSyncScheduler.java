package com.example.backend.calendar;

import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.util.TenantContext;
import java.util.EnumSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Synchronise toutes les 10 minutes les agendas reliés qui synchronisent (connectés, incomplets ou
 * en retard) ; le socle saute ceux qui sont en pause après une panne.
 */
@Component
public class CalendarSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(CalendarSyncScheduler.class);

    private final CalendarSyncService service;
    private final IntegrationConnectionRepository connections;

    public CalendarSyncScheduler(
            CalendarSyncService service, IntegrationConnectionRepository connections) {
        this.service = service;
        this.connections = connections;
    }

    @Scheduled(cron = "${atlas.calendar.sync-cron:0 */10 * * * *}")
    public void run() {
        for (IntegrationConnection c :
                connections.findByProductAndStatusIn(
                        IntegrationProduct.CALENDAR,
                        EnumSet.of(
                                ConnectionStatus.CONNECTEE,
                                ConnectionStatus.INCOMPLETE,
                                ConnectionStatus.EN_ERREUR))) {
            try {
                TenantContext.setOrgId(c.getOrgId());
                service.syncById(c.getId());
            } catch (RuntimeException e) {
                log.warn("Agenda {} non synchronisé : {}", c.getId(), e.getMessage());
            } finally {
                TenantContext.clear();
            }
        }
    }
}
