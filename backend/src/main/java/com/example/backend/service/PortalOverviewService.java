package com.example.backend.service;

import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.OrganizationRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chiffres de l'accueil du portail, lus dans la base (lot « points ouverts T3 ») : l'accueil
 * affichait « plus de 1 200 annonces vérifiées », 342 annonces à Casablanca et « 150+
 * professionnels », écrits en dur.
 */
@Service
public class PortalOverviewService {

    /** Villes montrées sur l'accueil, les plus fournies d'abord. */
    static final int MAX_CITIES = 8;

    public record CityCount(String name, long count) {}

    public record PortalOverview(long listings, long verifiedAgencies, List<CityCount> cities) {}

    private final AnnonceRepository annonces;
    private final OrganizationRepository organizations;

    public PortalOverviewService(AnnonceRepository annonces, OrganizationRepository organizations) {
        this.annonces = annonces;
        this.organizations = organizations;
    }

    @Transactional(readOnly = true)
    public PortalOverview overview() {
        Long listings = annonces.countByStatus(AnnonceStatus.PUBLISHED);
        List<CityCount> cities =
                annonces.countPublicByCity(AnnonceStatus.PUBLISHED).stream()
                        .limit(MAX_CITIES)
                        .map(r -> new CityCount((String) r[0], ((Number) r[1]).longValue()))
                        .toList();
        return new PortalOverview(
                listings == null ? 0 : listings,
                organizations.countByOrgTypeAndVerifiedTrue(OrganizationEntity.TYPE_AGENCY),
                cities);
    }
}
