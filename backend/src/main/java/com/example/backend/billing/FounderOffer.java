package com.example.backend.billing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Places du prix fondateur (décision du 2026-12-29 : réservé aux {@value Plan#FOUNDER_MAX_AGENCIES}
 * premières agences). Le compteur est une seule ligne ({@code founder_offer}, V265) lue sous verrou
 * : deux agences qui choisissent en même temps la dernière place ne l'ont jamais toutes les deux.
 * Une place prise ne se libère pas : l'agence garde son prix fondateur ({@code
 * agency_subscription.founder_until}).
 */
@Component
public class FounderOffer {

    private static final Logger log = LoggerFactory.getLogger(FounderOffer.class);

    private final JdbcTemplate jdbc;

    public FounderOffer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Places encore libres. */
    @Transactional(readOnly = true)
    public int placesLeft() {
        try {
            Integer granted =
                    jdbc.queryForObject(
                            "SELECT granted FROM founder_offer WHERE id = 1", Integer.class);
            return Math.max(0, Plan.FOUNDER_MAX_AGENCIES - (granted == null ? 0 : granted));
        } catch (EmptyResultDataAccessException e) {
            log.warn("Compteur du prix fondateur absent : offre considérée comme pleine");
            return 0;
        }
    }

    /**
     * Prend une place, dans la transaction du choix d'offre : si le choix échoue, la place est
     * rendue avec lui. Faux quand les places sont toutes prises.
     */
    @Transactional
    public boolean take() {
        Integer granted;
        try {
            granted =
                    jdbc.queryForObject(
                            "SELECT granted FROM founder_offer WHERE id = 1 FOR UPDATE",
                            Integer.class);
        } catch (EmptyResultDataAccessException e) {
            log.warn("Compteur du prix fondateur absent : aucune place donnée");
            return false;
        }
        int taken = granted == null ? 0 : granted;
        if (taken >= Plan.FOUNDER_MAX_AGENCIES) {
            return false;
        }
        jdbc.update("UPDATE founder_offer SET granted = ? WHERE id = 1", taken + 1);
        return true;
    }
}
