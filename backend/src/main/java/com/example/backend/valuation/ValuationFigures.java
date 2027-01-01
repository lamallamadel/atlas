package com.example.backend.valuation;

import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chiffres de la carte « Estimation du bien » de l'écran Agents IA (SF-33 § 6), sur 7 jours
 * glissants : estimations demandées, celles qui n'ont pas donné de chiffre faute de trois annonces
 * comparables, et avis de valeur produits en PDF.
 */
@Service
public class ValuationFigures {

    public static final int FIGURE_DAYS = 7;

    public record Week(long valuations, long withoutFigure, long pdfs) {}

    private final ValuationRepository valuations;
    private final ValuationPdfRepository pdfs;

    public ValuationFigures(ValuationRepository valuations, ValuationPdfRepository pdfs) {
        this.valuations = valuations;
        this.pdfs = pdfs;
    }

    @Transactional(readOnly = true)
    public Week week(String orgId) {
        LocalDateTime since = LocalDateTime.now().minusDays(FIGURE_DAYS);
        return new Week(
                valuations.countByOrgIdAndCreatedAtGreaterThanEqual(orgId, since),
                valuations.countByOrgIdAndMedianIsNullAndCreatedAtGreaterThanEqual(orgId, since),
                pdfs.countByOrgIdAndCreatedAtGreaterThanEqual(orgId, since));
    }
}
