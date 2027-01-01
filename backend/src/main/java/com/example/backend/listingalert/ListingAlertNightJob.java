package com.example.backend.listingalert;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.repository.AnnonceRepository;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Contrôle de nuit de la diffusion (SF-33, EX-AGT-101, R-AGT-22). Il passe chez chaque agence qui a
 * une annonce publiée ou une alerte ouverte ; {@link ListingAlertChecker#night} ne fait rien si
 * l'agent « Diffusion des annonces » n'y travaille pas. Il ouvre, met à jour ou clôt des alertes,
 * et ne touche à aucune annonce (EX-AGT-103).
 */
@Component
public class ListingAlertNightJob {

    private static final Logger log = LoggerFactory.getLogger(ListingAlertNightJob.class);

    private final AnnonceRepository annonces;
    private final ListingAlertRepository alerts;
    private final ListingAlertChecker checker;

    public ListingAlertNightJob(
            AnnonceRepository annonces,
            ListingAlertRepository alerts,
            ListingAlertChecker checker) {
        this.annonces = annonces;
        this.alerts = alerts;
        this.checker = checker;
    }

    /** Après la suggestion de prix de 2 heures, qui lit les mêmes annonces. */
    @Scheduled(cron = "${atlas.listing-alerts.night-cron:0 30 3 * * *}")
    public void run() {
        LocalDateTime now = LocalDateTime.now();
        Set<String> orgIds = new LinkedHashSet<>();
        for (Annonce a : annonces.findByStatus(AnnonceStatus.PUBLISHED)) {
            orgIds.add(a.getOrgId());
        }
        orgIds.addAll(alerts.findOrgIdsByStatus(ListingAlertStatus.OPEN));
        for (String orgId : orgIds) {
            if (orgId == null || orgId.isBlank()) {
                continue;
            }
            try {
                checker.night(orgId, now);
            } catch (RuntimeException e) {
                log.warn(
                        "Contrôle de nuit de la diffusion de {} non fait : {}",
                        orgId,
                        e.getMessage());
            }
        }
    }
}
