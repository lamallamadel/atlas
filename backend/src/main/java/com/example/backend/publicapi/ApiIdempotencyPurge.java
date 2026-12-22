package com.example.backend.publicapi;

import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Efface les réponses d'idempotence de plus de 24 heures (SF-20, EX-API-008). */
@Component
public class ApiIdempotencyPurge {

    private static final Logger log = LoggerFactory.getLogger(ApiIdempotencyPurge.class);

    private final ApiIdempotencyRepository idempotency;

    public ApiIdempotencyPurge(ApiIdempotencyRepository idempotency) {
        this.idempotency = idempotency;
    }

    @Scheduled(cron = "0 17 * * * *")
    @Transactional
    public int purge() {
        int removed = idempotency.deleteExpired(LocalDateTime.now());
        if (removed > 0) {
            log.info("Idempotence de l'API publique : {} réponses expirées effacées", removed);
        }
        return removed;
    }
}
