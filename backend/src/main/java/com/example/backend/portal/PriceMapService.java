package com.example.backend.portal;

import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.mandate.OrgScope;
import com.example.backend.owner.PriceReferenceService;
import com.example.backend.owner.PriceReferenceService.PricePoint;
import com.example.backend.repository.AnnonceRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Carte des prix du portail : prix affichés au m², ville par ville et quartier par quartier, à la
 * vente et à la location. Mêmes règles que le repère de prix du propriétaire (annonces publiées,
 * une par bien, quartier de la fiche du bien sinon l'adresse), et un quartier n'est affiché qu'à
 * partir de {@value #MIN_SAMPLE} annonces. Toujours des prix affichés, jamais des prix vendus.
 */
@Service
public class PriceMapService {

    static final int MIN_SAMPLE = 3;

    private final PriceReferenceService prices;
    private final AnnonceRepository annonces;
    private final OrgScope orgScope;

    public PriceMapService(
            PriceReferenceService prices, AnnonceRepository annonces, OrgScope orgScope) {
        this.prices = prices;
        this.annonces = annonces;
        this.orgScope = orgScope;
    }

    /** Médiane et quartiles du prix au m² (MAD), sur {@code sample} annonces. */
    public record Stats(String area, double median, double q1, double q3, int sample) {}

    /** {@code city} : nulle sans assez d'annonces ; quartiers du plus cher au moins cher. */
    public record Side(Stats city, List<Stats> districts) {}

    public record PriceMap(
            String city,
            List<String> cities,
            String category,
            List<String> categories,
            Side sale,
            Side rent,
            int minSample,
            String basis,
            LocalDateTime computedAt) {}

    /**
     * Carte d'une ville pour un type de bien : le prix au m² d'une villa et d'un studio ne se
     * comparent pas. Sans type demandé, « Appartement » s'il est publié, sinon tous les types.
     */
    @Transactional(readOnly = true)
    public PriceMap map(String requestedCity, String requestedCategory) {
        List<String> cities =
                orgScope.unfiltered(() -> annonces.findPublicCities(AnnonceStatus.PUBLISHED));
        String city =
                cities.stream()
                        .filter(
                                c ->
                                        requestedCity != null
                                                && c.equalsIgnoreCase(requestedCity.trim()))
                        .findFirst()
                        .orElse(cities.isEmpty() ? null : cities.get(0));
        if (city == null) {
            return new PriceMap(
                    null,
                    cities,
                    null,
                    List.of(),
                    empty(),
                    empty(),
                    MIN_SAMPLE,
                    "ASKING_PRICES",
                    LocalDateTime.now());
        }
        List<PricePoint> sale = prices.pricePoints(city, false);
        List<PricePoint> rent = prices.pricePoints(city, true);
        List<String> categories =
                java.util.stream.Stream.concat(sale.stream(), rent.stream())
                        .map(PricePoint::category)
                        .filter(c -> c != null && !c.isBlank())
                        .map(String::trim)
                        .distinct()
                        .sorted()
                        .toList();
        String category =
                requestedCategory != null && !requestedCategory.isBlank()
                        ? categories.stream()
                                .filter(c -> c.equalsIgnoreCase(requestedCategory.trim()))
                                .findFirst()
                                .orElse(null)
                        : categories.contains("Appartement") ? "Appartement" : null;
        return new PriceMap(
                city,
                cities,
                category,
                categories,
                side(city, only(sale, category)),
                side(city, only(rent, category)),
                MIN_SAMPLE,
                "ASKING_PRICES",
                LocalDateTime.now());
    }

    private static List<PricePoint> only(List<PricePoint> points, String category) {
        return category == null
                ? points
                : points.stream().filter(p -> category.equalsIgnoreCase(p.category())).toList();
    }

    static Side side(String city, List<PricePoint> points) {
        Stats whole = stats(city, points.stream().map(PricePoint::perM2).toList());
        Map<String, List<Double>> byDistrict = new TreeMap<>();
        Map<String, String> label = new TreeMap<>();
        for (PricePoint p : points) {
            if (p.district() == null || p.district().isBlank()) {
                continue;
            }
            String key = p.district().trim().toLowerCase(Locale.ROOT);
            label.putIfAbsent(key, p.district().trim());
            byDistrict.computeIfAbsent(key, k -> new ArrayList<>()).add(p.perM2());
        }
        List<Stats> districts = new ArrayList<>();
        byDistrict.forEach(
                (k, values) -> {
                    Stats s = stats(label.get(k), values);
                    if (s != null) {
                        districts.add(s);
                    }
                });
        districts.sort(Comparator.comparingDouble(Stats::median).reversed());
        return new Side(whole, districts);
    }

    static Stats stats(String area, List<Double> values) {
        if (values.size() < MIN_SAMPLE) {
            return null;
        }
        List<Double> sorted = values.stream().sorted().toList();
        return new Stats(
                area,
                Math.round(PriceReferenceService.quantile(sorted, 0.5)),
                Math.round(PriceReferenceService.quantile(sorted, 0.25)),
                Math.round(PriceReferenceService.quantile(sorted, 0.75)),
                sorted.size());
    }

    private static Side empty() {
        return new Side(null, List.of());
    }
}
