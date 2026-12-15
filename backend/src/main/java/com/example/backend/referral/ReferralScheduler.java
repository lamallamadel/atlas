package com.example.backend.referral;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Tâche quotidienne du parrainage : rattachement, qualification annuelle, abandon. */
@Component
public class ReferralScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReferralScheduler.class);

    private final ReferralAttributionService attributions;

    public ReferralScheduler(ReferralAttributionService attributions) {
        this.attributions = attributions;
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
    }
}
