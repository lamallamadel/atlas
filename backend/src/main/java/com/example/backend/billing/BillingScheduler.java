package com.example.backend.billing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Tâche quotidienne : factures de renouvellement par virement et avis d'abonnement. */
@Component
public class BillingScheduler {

    private static final Logger log = LoggerFactory.getLogger(BillingScheduler.class);

    private final SubscriptionService subscriptions;

    public BillingScheduler(SubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
    }

    @Scheduled(cron = "${atlas.billing.cron:0 12 7 * * *}")
    public void run() {
        try {
            int n = subscriptions.dailyRun();
            if (n > 0) {
                log.info("Abonnements : {} facture(s) ou avis émis", n);
            }
        } catch (RuntimeException e) {
            log.warn("Tâche d'abonnement en échec : {}", e.getMessage());
        }
    }
}
