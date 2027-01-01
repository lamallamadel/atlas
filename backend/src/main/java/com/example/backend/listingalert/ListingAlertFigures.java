package com.example.backend.listingalert;

import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chiffres de la carte « Diffusion des annonces » de l'écran Agents IA (SF-33 § 6), sur 7 jours
 * glissants : annonces contrôlées au moins une fois, alertes ouvertes sur la période, alertes
 * closes parce que leur cause a disparu. Une alerte ignorée n'est pas une alerte corrigée.
 */
@Service
public class ListingAlertFigures {

    public static final int FIGURE_DAYS = 7;

    public record Week(long checked, long opened, long fixed) {}

    private final ListingAlertRepository alerts;
    private final ListingCheckRepository checks;

    public ListingAlertFigures(ListingAlertRepository alerts, ListingCheckRepository checks) {
        this.alerts = alerts;
        this.checks = checks;
    }

    @Transactional(readOnly = true)
    public Week week(String orgId) {
        LocalDateTime since = LocalDateTime.now().minusDays(FIGURE_DAYS);
        return new Week(
                checks.countByOrgIdAndCheckedAtGreaterThanEqual(orgId, since),
                alerts.countByOrgIdAndDetectedAtGreaterThanEqual(orgId, since),
                alerts.countByOrgIdAndStatusAndClosedAtGreaterThanEqual(
                        orgId, ListingAlertStatus.FIXED, since));
    }

    /** Alertes ouvertes aujourd'hui : ce qu'il reste à traiter. */
    @Transactional(readOnly = true)
    public long open(String orgId) {
        return alerts.countByOrgIdAndStatus(orgId, ListingAlertStatus.OPEN);
    }
}
