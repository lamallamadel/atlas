package com.example.backend.owner;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.PropertyRepository;
import com.example.backend.valuation.ComparableReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Repère de prix d'un bien : fourchette tirée des <b>prix affichés</b> des annonces publiées
 * comparables (même type de bien, même transaction), toutes agences confondues. D'abord dans le
 * quartier, sinon dans la ville, à partir de {@value #MIN_COMPARABLES} références ; en dessous,
 * aucun chiffre plutôt qu'un chiffre trompeur.
 *
 * <p>Les annonces comparables sont celles que lit l'estimation d'une agence ({@link
 * ComparableReader}, SF-33 R-AGT-29). Le repère n'en diffère que sur trois points : il passe seul
 * du quartier à la ville, n'applique aucune correction et ne porte pas de fiabilité. La carte des
 * prix du portail ({@link #pricePoints}) garde sa propre lecture (D-AGT-25).
 *
 * <p>Ce n'est pas une estimation de prix vendu : Atlas ne dispose pas des actes. Le libellé côté
 * propriétaire le dit.
 */
@Service
public class PriceReferenceService {

    static final int MIN_COMPARABLES = 3;

    private final OwnerPropertyService ownerProperties;
    private final AnnonceRepository annonces;
    private final PropertyRepository properties;
    private final OrgScope orgScope;
    private final ComparableReader comparables;

    public PriceReferenceService(
            OwnerPropertyService ownerProperties,
            AnnonceRepository annonces,
            PropertyRepository properties,
            OrgScope orgScope,
            ComparableReader comparables) {
        this.ownerProperties = ownerProperties;
        this.annonces = annonces;
        this.properties = properties;
        this.orgScope = orgScope;
        this.comparables = comparables;
    }

    /**
     * {@code scope} : {@code DISTRICT} ou {@code CITY} ; {@code area} : le quartier ou la ville
     * retenus. Prix au m² (quartiles) et fourchette pour la surface du bien. {@code available =
     * false} quand il manque la ville, la surface ou des références.
     */
    public record PriceReference(
            boolean available,
            String scope,
            String area,
            int comparables,
            BigDecimal perM2Low,
            BigDecimal perM2Median,
            BigDecimal perM2High,
            BigDecimal low,
            BigDecimal mid,
            BigDecimal high,
            String currency,
            String basis) {

        static PriceReference unavailable(int comparables) {
            return new PriceReference(
                    false,
                    null,
                    null,
                    comparables,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "MAD",
                    "ASKING_PRICES");
        }
    }

    @Transactional(readOnly = true)
    public PriceReference forOwnerProperty(Long propertyId) {
        return compute(ownerProperties.get(propertyId));
    }

    PriceReference compute(PropertyEntity p) {
        if (p.getCity() == null || p.getSurface() == null || p.getSurface() <= 0) {
            return PriceReference.unavailable(0);
        }
        boolean rent = "RENT".equalsIgnoreCase(p.getTransactionType());
        // Lecture inter-agences, la même que celle de l'estimation d'une agence (R-AGT-29).
        ComparableReader.Read read =
                comparables.read(
                        new ComparableReader.Query(
                                p.getCity(),
                                rent,
                                p.getPropertyType(),
                                null,
                                p.getId(),
                                p.getOrgId()),
                        LocalDateTime.now());

        if (p.getDistrict() != null && !p.getDistrict().isBlank()) {
            List<ComparableReader.Found> district = read.inDistrict(p.getDistrict());
            if (district.size() >= MIN_COMPARABLES) {
                return reference(
                        "DISTRICT", p.getDistrict().trim(), district, p.getSurface(), rent);
            }
        }
        // Le repère passe seul à la ville ; l'estimation, elle, attend que l'agent élargisse.
        if (read.found().size() >= MIN_COMPARABLES) {
            return reference("CITY", p.getCity(), read.found(), p.getSurface(), rent);
        }
        return PriceReference.unavailable(read.found().size());
    }

    /**
     * Fourchette du quartier d'une annonce, calculée sans elle ni les autres annonces du même bien
     * (SF-33, EX-AGT-100), sur les mêmes annonces comparables que l'estimation (D-AGT-25). Vide
     * sans ville, surface, quartier ou {@value #MIN_COMPARABLES} références dans le quartier : pas
     * de repli sur la ville, une alerte de prix ne se tire pas d'une comparaison aussi large.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<PriceReference> districtReferenceFor(Annonce a) {
        if (a.getCity() == null
                || a.getCity().isBlank()
                || a.getSurface() == null
                || a.getSurface() <= 0
                || a.getType() == null) {
            return java.util.Optional.empty();
        }
        boolean rent;
        switch (a.getType()) {
            case SALE -> rent = false;
            case RENT, RENTAL, LEASE -> rent = true;
            default -> {
                return java.util.Optional.empty();
            }
        }
        String district = comparables.districtOf(a);
        if (district.isBlank()) {
            return java.util.Optional.empty();
        }
        List<ComparableReader.Found> refs =
                comparables
                        .read(
                                new ComparableReader.Query(
                                        a.getCity(),
                                        rent,
                                        a.getCategory(),
                                        a.getId(),
                                        a.getPropertyId(),
                                        a.getOrgId()),
                                LocalDateTime.now())
                        .inDistrict(district);
        if (refs.size() < MIN_COMPARABLES) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(reference("DISTRICT", district, refs, a.getSurface(), rent));
    }

    private PriceReference reference(
            String scope,
            String area,
            List<ComparableReader.Found> refs,
            double surface,
            boolean rent) {
        List<Double> perM2 = refs.stream().map(ComparableReader.Found::perM2).sorted().toList();
        double q1 = quantile(perM2, 0.25);
        double q2 = quantile(perM2, 0.5);
        double q3 = quantile(perM2, 0.75);
        int step = rent ? 100 : 10_000;
        return new PriceReference(
                true,
                scope,
                area,
                refs.size(),
                round(q1, 1),
                round(q2, 1),
                round(q3, 1),
                round(q1 * surface, step),
                round(q2 * surface, step),
                round(q3 * surface, step),
                "MAD",
                "ASKING_PRICES");
    }

    /**
     * Annonce publiée ramenée à son prix au m², avec son quartier (fiche du bien, sinon adresse).
     */
    public record PricePoint(
            Long annonceId, Long propertyId, String category, String district, double perM2) {}

    /** Prix au m² des annonces publiées d'une ville, une par bien (carte des prix du portail). */
    @Transactional(readOnly = true)
    public List<PricePoint> pricePoints(String city, boolean rent) {
        Collection<AnnonceType> types =
                rent
                        ? List.of(AnnonceType.RENT, AnnonceType.RENTAL, AnnonceType.LEASE)
                        : List.of(AnnonceType.SALE);
        List<Annonce> list =
                onePerProperty(
                        orgScope.unfiltered(
                                () ->
                                        annonces.findPublishedPricedInCity(
                                                AnnonceStatus.PUBLISHED, city, types)));
        Map<Long, String> districts = districtsOf(list);
        return list.stream()
                .map(
                        a ->
                                new PricePoint(
                                        a.getId(),
                                        a.getPropertyId(),
                                        a.getCategory(),
                                        districtOf(a, districts),
                                        a.getPrice().doubleValue() / a.getSurface()))
                .toList();
    }

    /** Quantile par interpolation linéaire sur une liste triée. */
    public static double quantile(List<Double> sorted, double q) {
        double pos = q * (sorted.size() - 1);
        int lo = (int) Math.floor(pos);
        int hi = (int) Math.ceil(pos);
        return sorted.get(lo) + (sorted.get(hi) - sorted.get(lo)) * (pos - lo);
    }

    static BigDecimal round(double value, int step) {
        return BigDecimal.valueOf(Math.round(value / step) * (long) step)
                .setScale(0, RoundingMode.HALF_UP);
    }

    /** Un bien publié par plusieurs agences (mandats simples) ne compte qu'une fois. */
    private static List<Annonce> onePerProperty(List<Annonce> list) {
        Set<Long> seen = new HashSet<>();
        List<Annonce> out = new ArrayList<>();
        for (Annonce a : list) {
            if (a.getPropertyId() == null || seen.add(a.getPropertyId())) {
                out.add(a);
            }
        }
        return out;
    }

    private Map<Long, String> districtsOf(List<Annonce> list) {
        List<Long> ids =
                list.stream().map(Annonce::getPropertyId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return orgScope.unfiltered(
                () ->
                        properties.findAllById(ids).stream()
                                .filter(x -> x.getDistrict() != null)
                                .collect(
                                        Collectors.toMap(
                                                PropertyEntity::getId,
                                                PropertyEntity::getDistrict,
                                                (a, b) -> a)));
    }

    /** Quartier d'une annonce pour la carte des prix : la fiche du bien, sinon l'adresse saisie. */
    private static String districtOf(Annonce a, Map<Long, String> districts) {
        String d = a.getPropertyId() == null ? null : districts.get(a.getPropertyId());
        String v = d != null ? d : a.getAddress();
        return v == null ? "" : v.trim();
    }
}
