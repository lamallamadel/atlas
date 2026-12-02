package com.example.backend.learning;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.owner.PriceReferenceService;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Écart du prix au m² d'une annonce à la médiane des annonces publiées comparables (même ville,
 * même transaction, même type de bien, l'annonce elle-même exclue), à partir de 3 références. Un
 * calculateur par traitement ({@link #session()}) : les prix d'une ville ne sont lus qu'une fois.
 */
@Component
public class PriceGapCalculator {

    static final int MIN_REFERENCES = 3;

    /** Au-delà de cet écart, le bien est « nettement au-dessus du repère ». */
    public static final double WELL_ABOVE = 0.15;

    private final PriceReferenceService priceReference;

    public PriceGapCalculator(PriceReferenceService priceReference) {
        this.priceReference = priceReference;
    }

    public Session session() {
        return new Session();
    }

    public final class Session {
        private final Map<String, List<PriceReferenceService.PricePoint>> cache = new HashMap<>();

        private Session() {}

        /** Écart relatif (0,2 = 20 % au-dessus) ; {@code null} sans repère fiable. */
        public Double gap(Annonce a) {
            if (a == null
                    || a.getPrice() == null
                    || a.getPrice().signum() <= 0
                    || a.getSurface() == null
                    || a.getSurface() <= 0
                    || a.getCity() == null
                    || a.getCity().isBlank()) {
                return null;
            }
            boolean rent = a.getType() != null && a.getType() != AnnonceType.SALE;
            String key = a.getCity().toLowerCase(Locale.ROOT) + "|" + rent;
            List<PriceReferenceService.PricePoint> points =
                    cache.computeIfAbsent(key, k -> priceReference.pricePoints(a.getCity(), rent));
            List<Double> comparable =
                    points.stream()
                            .filter(p -> !a.getId().equals(p.annonceId()))
                            .filter(
                                    p ->
                                            a.getCategory() == null
                                                    || p.category() == null
                                                    || a.getCategory()
                                                            .equalsIgnoreCase(p.category()))
                            .map(PriceReferenceService.PricePoint::perM2)
                            .sorted()
                            .toList();
            if (comparable.size() < MIN_REFERENCES) {
                return null;
            }
            double ref = PriceReferenceService.quantile(comparable, 0.5);
            return ref <= 0 ? null : a.getPrice().doubleValue() / a.getSurface() / ref - 1;
        }
    }
}
