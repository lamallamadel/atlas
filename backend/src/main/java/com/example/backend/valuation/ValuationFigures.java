package com.example.backend.valuation;

import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chiffres de la carte « Estimation du bien » de l'écran Agents IA (SF-33 § 6), sur 7 jours
 * glissants : estimations demandées, et parmi elles celles qui n'ont pas donné de chiffre faute de
 * trois annonces comparables.
 */
@Service
public class ValuationFigures {

    public static final int FIGURE_DAYS = 7;

    public record Week(long valuations, long withoutFigure) {}

    private final ValuationRepository valuations;

    public ValuationFigures(ValuationRepository valuations) {
        this.valuations = valuations;
    }

    @Transactional(readOnly = true)
    public Week week(String orgId) {
        LocalDateTime since = LocalDateTime.now().minusDays(FIGURE_DAYS);
        return new Week(
                valuations.countByOrgIdAndCreatedAtGreaterThanEqual(orgId, since),
                valuations.countByOrgIdAndMedianIsNullAndCreatedAtGreaterThanEqual(orgId, since));
    }
}
