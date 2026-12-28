package com.example.backend.referral;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tâche quotidienne du parrainage : rattachement, qualification annuelle, abandon, puis reprise des
 * récompenses d'une agence filleule impayée (EX-PAR-012).
 */
@Component
public class ReferralScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReferralScheduler.class);

    private final ReferralAttributionService attributions;
    private final ReferralAdminService admin;

    public ReferralScheduler(ReferralAttributionService attributions, ReferralAdminService admin) {
        this.attributions = attributions;
        this.admin = admin;
    }

    @Scheduled(cron = "${atlas.referral.cron:0 30 3 * * *}")
    public void run() {
        try {
            int changed = attributions.dailyRun();
            if (changed > 0) {
                log.info("Parrainage : {} attribution(s) mise(s) à jour", changed);
            }
        } catch (RuntimeException e) {
            log.warn("Tâche du parrainage en échec : {}", e.getMessage());
        }
        try {
            int reclaimed = admin.reclaimUnpaid();
            if (reclaimed > 0) {
                log.info("Parrainage : {} attribution(s) annulée(s) pour impayé", reclaimed);
            }
        } catch (RuntimeException e) {
            log.warn("Reprise des parrainages impayés en échec : {}", e.getMessage());
        }
    }
}
