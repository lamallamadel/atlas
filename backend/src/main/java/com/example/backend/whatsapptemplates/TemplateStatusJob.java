package com.example.backend.whatsapptemplates;

import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.repository.WhatsAppTemplateRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Relit chaque heure les modèles en attente, au cas où le webhook de Meta n'est pas arrivé. */
@Component
public class TemplateStatusJob {

    private static final Logger log = LoggerFactory.getLogger(TemplateStatusJob.class);

    private final WhatsAppTemplateRepository templates;
    private final WhatsAppTemplateService service;

    public TemplateStatusJob(
            WhatsAppTemplateRepository templates, WhatsAppTemplateService service) {
        this.templates = templates;
        this.service = service;
    }

    @Scheduled(cron = "${atlas.whatsapp.templates-cron:0 25 * * * *}")
    public void refreshPending() {
        for (String org : templates.orgsWith(TemplateStatus.PENDING)) {
            try {
                service.refresh(org);
            } catch (RuntimeException e) {
                log.warn("Modèles WhatsApp de {} non relus : {}", org, e.getMessage());
            }
        }
    }
}
