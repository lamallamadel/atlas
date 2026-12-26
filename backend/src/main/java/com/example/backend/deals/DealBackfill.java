package com.example.backend.deals;

import com.example.backend.entity.Dossier;
import com.example.backend.repository.DossierRepository;
import com.example.backend.workflow.DossierStatusCodes;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Dossiers d'avant l'ADR 0015 ou insérés en SQL (démonstration) : reçoivent au démarrage leur lead,
 * leur contact, leur affaire et leurs comptes. Rejouable ; un dossier en échec n'arrête pas les
 * autres et sera repris au démarrage suivant.
 */
@Component
public class DealBackfill {

    private static final Logger log = LoggerFactory.getLogger(DealBackfill.class);

    private final DossierRepository dossiers;
    private final DealConversionService conversion;
    private final TransactionTemplate tx;

    public DealBackfill(
            DossierRepository dossiers,
            DealConversionService conversion,
            PlatformTransactionManager transactionManager) {
        this.dossiers = dossiers;
        this.conversion = conversion;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void run() {
        int done = 0;
        int failed = 0;
        List<Long> ids;
        try {
            ids = dossiers.findIdsWithoutDeal();
        } catch (RuntimeException e) {
            log.warn("Rattrapage des affaires impossible : {}", e.getMessage());
            return;
        }
        for (Long id : ids) {
            try {
                tx.executeWithoutResult(s -> dossiers.findById(id).ifPresent(this::sync));
                done++;
            } catch (RuntimeException e) {
                failed++;
                log.warn("Dossier {} non rattrapé : {}", id, e.getMessage());
            }
        }
        if (!ids.isEmpty()) {
            log.info("Affaires rattrapées : {} dossier(s), {} en échec.", done, failed);
        }
    }

    private void sync(Dossier d) {
        conversion.sync(
                d,
                d.getStatusCode() != null
                        ? d.getStatusCode()
                        : DossierStatusCodes.toCode(d.getStatus()));
    }
}
