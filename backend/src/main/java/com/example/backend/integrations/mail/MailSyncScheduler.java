package com.example.backend.integrations.mail;

import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.mandate.OrgScope;
import com.example.backend.util.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Relève des boîtes reliées toutes les 5 minutes au plus (EX-MEL-002) ; la lecture initiale des 90
 * jours avance de quelques centaines d'e-mails à chaque relève.
 */
@Component
public class MailSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(MailSyncScheduler.class);

    private final MailSyncService service;
    private final OrgScope orgScope;

    public MailSyncScheduler(MailSyncService service, OrgScope orgScope) {
        this.service = service;
        this.orgScope = orgScope;
    }

    @Scheduled(cron = "${atlas.mail.sync-cron:0 */5 * * * *}")
    public void run() {
        for (IntegrationConnection c : service.live()) {
            try {
                TenantContext.setOrgId(c.getOrgId());
                orgScope.run(c.getOrgId(), () -> service.syncById(c.getId()));
            } catch (RuntimeException e) {
                log.warn("Boîte {} non lue : {}", c.getId(), e.getMessage());
            } finally {
                TenantContext.clear();
            }
        }
    }
}
