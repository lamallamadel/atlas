package com.example.backend.valuation;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.PropertyCategory;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.PropertyRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * La lecture des annonces comparables d'un bien (SF-33, EX-AGT-094, R-AGT-29). L'estimation de
 * l'agence, le repère de prix du particulier et l'alerte de prix d'une annonce passent tous par ici
 * : une annonce est comparable, ou ne l'est pas, de la même façon pour les trois.
 *
 * <p>Comparable : publiée, avec un prix et une surface, dans la ville, de la même transaction, du
 * même type de bien (toutes ses orthographes), en dirhams, touchée depuis {@value
 * ValuationRules#MAX_AGE_MONTHS} mois au plus. Un bien publié par plusieurs annonceurs ne compte
 * qu'une fois. Le quartier d'une annonce est celui qu'elle porte, sinon celui de la fiche du bien,
 * sinon l'adresse saisie.
 *
 * <p>C'est une lecture inter-agences : elle rend des annonces de toutes les organisations, celles
 * des particuliers comprises (D-AGT-13). Rien n'est réduit ici ; ce qui sort à un utilisateur est
 * réduit par le service qui appelle. La carte des prix du portail ne passe pas par ici (D-AGT-25).
 */
@Component
public class ComparableReader {

    private static final Collection<AnnonceType> SALE_TYPES = List.of(AnnonceType.SALE);
    private static final Collection<AnnonceType> RENT_TYPES =
            List.of(AnnonceType.RENT, AnnonceType.RENTAL, AnnonceType.LEASE);

    private final AnnonceRepository annonces;
    private final PropertyRepository properties;
    private final OrgScope orgScope;

    public ComparableReader(
            AnnonceRepository annonces, PropertyRepository properties, OrgScope orgScope) {
        this.annonces = annonces;
        this.properties = properties;
        this.orgScope = orgScope;
    }

    /**
     * Le bien dont on cherche les comparables. {@code category} vide : tous les types. {@code
     * exceptAnnonceId} et {@code exceptPropertyId} : l'annonce du bien et les autres annonces du
     * même bien, qui ne se comparent pas à lui. {@code firstOrgId} : l'organisation dont on garde
     * l'annonce quand un bien est publié par plusieurs annonceurs.
     */
    public record Query(
            String city,
            boolean rent,
            String category,
            Long exceptAnnonceId,
            Long exceptPropertyId,
            String firstOrgId) {}

    /** Une annonce comparable et son quartier ({@code ""} quand rien ne le dit). */
    public record Found(Annonce annonce, String district) {

        public double perM2() {
            return annonce.getPrice().doubleValue() / annonce.getSurface();
        }
    }

    /**
     * Les annonces comparables de la ville, et toutes les organisations dont une annonce de la
     * ville a été lue, gardée ou non.
     */
    public record Read(List<Found> found, Set<String> orgsRead) {

        /** Celles du quartier. */
        public List<Found> inDistrict(String district) {
            String wanted = district == null ? "" : district.trim();
            return found.stream().filter(f -> wanted.equalsIgnoreCase(f.district())).toList();
        }
    }

    public Read read(Query q, LocalDateTime now) {
        List<Annonce> city =
                orgScope.unfiltered(
                        () ->
                                annonces.findPublishedPricedInCity(
                                        AnnonceStatus.PUBLISHED,
                                        q.city(),
                                        q.rent() ? RENT_TYPES : SALE_TYPES));
        Set<String> categories =
                q.category() == null || q.category().isBlank()
                        ? null
                        : PropertyCategory.spellings(q.category());
        LocalDateTime oldest = now.minusMonths(ValuationRules.MAX_AGE_MONTHS);
        List<Annonce> kept =
                city.stream()
                        .filter(a -> !Objects.equals(a.getId(), q.exceptAnnonceId()))
                        .filter(
                                a ->
                                        q.exceptPropertyId() == null
                                                || !Objects.equals(
                                                        a.getPropertyId(), q.exceptPropertyId()))
                        .filter(
                                a ->
                                        a.getCurrency() == null
                                                || a.getCurrency().isBlank()
                                                || "MAD".equalsIgnoreCase(a.getCurrency().trim()))
                        .filter(
                                a ->
                                        categories == null
                                                || (a.getCategory() != null
                                                        && categories.contains(
                                                                a.getCategory()
                                                                        .trim()
                                                                        .toLowerCase(Locale.ROOT))))
                        .filter(a -> !lastTouched(a).isBefore(oldest))
                        // D'un bien publié par plusieurs annonceurs, on garde l'annonce de
                        // l'organisation qui demande, sinon la plus ancienne.
                        .sorted(
                                Comparator.comparing(
                                                (Annonce a) ->
                                                        !Objects.equals(
                                                                q.firstOrgId(), a.getOrgId()))
                                        .thenComparing(Annonce::getId))
                        .toList();
        kept = onePerProperty(kept);
        Map<Long, String> districts = propertyDistricts(kept);
        List<Found> found = kept.stream().map(a -> new Found(a, districtOf(a, districts))).toList();
        Set<String> orgsRead =
                city.stream()
                        .map(Annonce::getOrgId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        return new Read(found, orgsRead);
    }

    /** Quartier d'une annonce, lu comme celui d'une annonce comparable. */
    public String districtOf(Annonce a) {
        return districtOf(a, propertyDistricts(List.of(a)));
    }

    private static LocalDateTime lastTouched(Annonce a) {
        if (a.getUpdatedAt() != null) {
            return a.getUpdatedAt();
        }
        return a.getCreatedAt() != null ? a.getCreatedAt() : LocalDateTime.MIN;
    }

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

    /** Quartier de la fiche du bien, pour les annonces qui ne portent pas le leur. */
    private Map<Long, String> propertyDistricts(List<Annonce> list) {
        List<Long> ids =
                list.stream()
                        .filter(a -> a.getDistrict() == null || a.getDistrict().isBlank())
                        .map(Annonce::getPropertyId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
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

    private static String districtOf(Annonce a, Map<Long, String> districts) {
        if (a.getDistrict() != null && !a.getDistrict().isBlank()) {
            return a.getDistrict().trim();
        }
        String d = a.getPropertyId() == null ? null : districts.get(a.getPropertyId());
        String v = d != null ? d : a.getAddress();
        return v == null ? "" : v.trim();
    }
}
