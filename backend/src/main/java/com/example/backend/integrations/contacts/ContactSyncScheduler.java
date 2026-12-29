package com.example.backend.integrations.contacts;

import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.util.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Relit les carnets reliés quatre fois par jour (SF-18) : un carnet change peu, et l'avis des
 * nouveaux venus des groupes suivis part au plus une fois par jour.
 */
@Component
public class ContactSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(ContactSyncScheduler.class);

    private final ContactSyncService service;

    public ContactSyncScheduler(ContactSyncService service) {
        this.service = service;
    }

    @Scheduled(cron = "${atlas.contacts.sync-cron:0 20 */6 * * *}")
    public void run() {
        for (IntegrationConnection c : service.live()) {
            try {
                TenantContext.setOrgId(c.getOrgId());
                service.syncById(c.getId());
            } catch (RuntimeException e) {
                log.warn("Contacts {} non synchronisés : {}", c.getId(), e.getMessage());
            } finally {
                TenantContext.clear();
            }
        }
    }
}
