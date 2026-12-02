package com.example.backend.learning;

import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Évalue les règles de suggestion toutes les 15 minutes, agence par agence. */
@Component
public class NextActionScheduler {

    private static final Logger log = LoggerFactory.getLogger(NextActionScheduler.class);

    private final NextActionService service;
    private final NextActionSignalRepository signals;
    private final EntitlementService features;

    public NextActionScheduler(
            NextActionService service,
            NextActionSignalRepository signals,
            EntitlementService features) {
        this.service = service;
        this.signals = signals;
        this.features = features;
    }

    @Scheduled(cron = "${atlas.learning.next-actions-cron:0 */15 * * * *}")
    public void run() {
        LocalDateTime now = LocalDateTime.now();
        List<String> orgs =
                signals.findOrgsWithOpenDossiers(
                        List.of(DossierStatus.WON, DossierStatus.LOST),
                        now.minusDays(NextActionService.OPEN_WINDOW_DAYS));
        for (String orgId : orgs) {
            try {
                if (!features.isEnabled(orgId, Feature.MODULE_NEXT_ACTIONS)) {
                    continue;
                }
                // Tâche planifiée : pas de filtre Hibernate actif, les requêtes nomment l'agence.
                TenantContext.setOrgId(orgId);
                service.detect(orgId, now);
            } catch (RuntimeException e) {
                log.warn("Suggestions d'action non évaluées pour {} : {}", orgId, e.getMessage());
            } finally {
                TenantContext.clear();
            }
        }
    }
}
