package com.example.backend.portal;

import com.example.backend.branding.AgencyBrand;
import com.example.backend.branding.AgencyBrandService;
import com.example.backend.branding.PublicAgency;
import com.example.backend.dto.PublicAnnonceResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.mandate.PropertyListingService;
import com.example.backend.service.AnnonceMediaService;
import com.example.backend.service.AnnonceService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/**
 * Recherche publique des annonces publiées, commune au portail ({@code PortalPublicController}) et
 * à son assistant ({@code PortalAssistantController}) : mêmes critères, même tri, aucune mise en
 * avant (SF-33, R-AGT-05).
 *
 * <p>Tous les critères sont appliqués en base, avant la pagination : le total et les pages
 * correspondent toujours à la recherche.
 */
@Service
public class PortalAnnonceSearch {

    /** Organisation qui n'existe pas : filtre d'une agence inconnue (résultat vide). */
    public static final String NO_AGENCY = "\u0000none";

    /** Colonnes de tri acceptées ; toute autre valeur retombe sur les plus récentes. */
    public static final Set<String> SORTABLE = Set.of("id", "price", "surface", "createdAt");

    /**
     * @param agencyOrgId organisation de l'agence à laquelle la recherche est bornée ; null =
     *     toutes les agences
     */
    public record Query(
            String q,
            String city,
            String type,
            BigDecimal priceMin,
            BigDecimal priceMax,
            Double surfaceMin,
            Double surfaceMax,
            Integer rooms,
            String category,
            String district,
            String agencyOrgId,
            List<String> features,
            AnnonceService.MapBounds bounds,
            int page,
            int size,
            String sort) {}

    private final AnnonceService annonceService;
    private final AnnonceMediaService annonceMediaService;
    private final PropertyListingService propertyListings;
    private final AgencyBrandService brands;

    public PortalAnnonceSearch(
            AnnonceService annonceService,
            AnnonceMediaService annonceMediaService,
            PropertyListingService propertyListings,
            AgencyBrandService brands) {
        this.annonceService = annonceService;
        this.annonceMediaService = annonceMediaService;
        this.propertyListings = propertyListings;
        this.brands = brands;
    }

    /**
     * Organisation de l'agence désignée par sa clé publique ; null sans clé. Agence inconnue :
     * {@link #NO_AGENCY}, aucune annonce, jamais tout le portail.
     */
    public String agencyOrgId(String agencyKey) {
        if (agencyKey == null || agencyKey.isBlank()) {
            return null;
        }
        return brands.byKey(AgencyBrand.keyOf(agencyKey)).map(AgencyBrand::orgId).orElse(NO_AGENCY);
    }

    public Page<PublicAnnonceResponse> search(Query query) {
        return search(query, null);
    }

    /**
     * La même recherche, qui remet à {@code seen} les annonces de la page rendue : l'assistant du
     * portail commun y compte les annonces citées par annonceur (SF-33, EX-AGT-111). Ni les
     * critères, ni l'ordre, ni la page ne changent.
     */
    public Page<PublicAnnonceResponse> search(Query query, Consumer<List<Annonce>> seen) {
        String[] sortParams = (query.sort() == null ? "id,desc" : query.sort()).split(",");
        String sortField = SORTABLE.contains(sortParams[0]) ? sortParams[0] : "id";
        Sort.Direction direction =
                sortParams.length > 1 && sortParams[1].equalsIgnoreCase("asc")
                        ? Sort.Direction.ASC
                        : Sort.Direction.DESC;
        Pageable pageable =
                PageRequest.of(
                        Math.max(query.page(), 0),
                        Math.min(Math.max(query.size(), 1), 50),
                        Sort.by(direction, sortField).and(Sort.by(Sort.Direction.DESC, "id")));
        // Page d'une agence : ses seules annonces (toutes, même si un autre annonceur publie le
        // même bien).
        String agencyOrgId = query.agencyOrgId();
        AnnonceService.PortalFilters filters =
                new AnnonceService.PortalFilters(
                        query.priceMin(),
                        query.priceMax(),
                        query.surfaceMin(),
                        query.surfaceMax(),
                        query.rooms(),
                        query.category(),
                        query.district(),
                        agencyOrgId,
                        query.features(),
                        query.bounds());
        Page<Annonce> results =
                annonceService.findAll(
                        AnnonceStatus.PUBLISHED,
                        query.q(),
                        query.city(),
                        query.type(),
                        pageable,
                        agencyOrgId == null,
                        filters);
        if (seen != null) {
            seen.accept(results.getContent());
        }
        Map<Long, List<Long>> photos =
                annonceMediaService.uploadedPhotoIds(
                        results.getContent().stream().map(Annonce::getId).toList());
        Map<Long, PropertyListingService.ListingInfo> info =
                propertyListings.listingInfo(results.getContent());
        Map<String, AgencyBrand> brandByOrg =
                brands.brands(
                        results.getContent().stream()
                                .filter(a -> !"OWNER".equals(a.getPublisherKind()))
                                .map(Annonce::getOrgId)
                                .toList());
        return results.map(
                a -> {
                    var i = info.get(a.getId());
                    return PublicAnnonceResponse.from(a, photos.getOrDefault(a.getId(), List.of()))
                            .withListingInfo(
                                    i == null ? null : i.agencyName(), i == null ? null : i.rooms())
                            .withAgency(
                                    PublicAgency.from(
                                            "OWNER".equals(a.getPublisherKind())
                                                    ? null
                                                    : brandByOrg.get(a.getOrgId())));
                });
    }
}
