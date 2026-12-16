package com.example.backend.portal;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.mandate.AgencyDirectoryService;
import com.example.backend.mandate.OrgScope;
import com.example.backend.mandate.PropertyListingService;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.repository.AnnonceRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Badge « Vérifié Atlas » qui voyage avec l'annonce : mention et lien ajoutés au texte des flux de
 * diffusion (Mubawab, Avito), et page publique {@code /verifie/<id>} qui dit ce qu'Atlas a
 * contrôlé. Le badge n'est posé que si l'agence qui publie est vérifiée ; le titre foncier vérifié
 * est mentionné en plus quand il l'est.
 */
@Service
public class ListingVerificationService {

    private final AnnonceRepository annonces;
    private final AgencyDirectoryService agencies;
    private final PropertyListingService listings;
    private final OrgScope orgScope;
    private final String publicBaseUrl;

    private final SuspendedOrganizations suspended;

    public ListingVerificationService(
            AnnonceRepository annonces,
            AgencyDirectoryService agencies,
            PropertyListingService listings,
            OrgScope orgScope,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl,
            SuspendedOrganizations suspended) {
        this.suspended = suspended;
        this.annonces = annonces;
        this.agencies = agencies;
        this.listings = listings;
        this.orgScope = orgScope;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /**
     * Ce que montre la page publique de vérification. {@code verified} : l'annonce est en ligne et
     * publiée par une agence vérifiée ; {@code listingUrl} : la fiche sur le portail Atlas.
     */
    public record PublicVerification(
            Long annonceId,
            String title,
            String city,
            String publisherName,
            boolean published,
            boolean agencyVerified,
            boolean propertyVerified,
            boolean verified,
            String listingUrl,
            LocalDateTime checkedAt) {}

    @Transactional(readOnly = true)
    public PublicVerification check(Long annonceId) {
        Annonce a =
                orgScope.unfiltered(() -> annonces.findById(annonceId))
                        .filter(x -> !suspended.isSuspended(x.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Annonce inconnue d'Atlas Immobilier"));
        boolean published = AnnonceStatus.normalize(a.getStatus()) == AnnonceStatus.PUBLISHED;
        boolean owner = "OWNER".equals(a.getPublisherKind());
        boolean agencyVerified = !owner && agencies.isVerified(a.getOrgId());
        boolean propertyVerified = orgScope.unfiltered(() -> listings.propertyVerified(a));
        return new PublicVerification(
                a.getId(),
                published ? a.getTitle() : null,
                published ? a.getCity() : null,
                owner ? "Particulier" : agencies.agencyName(a.getOrgId()),
                published,
                agencyVerified,
                propertyVerified,
                published && agencyVerified,
                published ? publicBaseUrl + "/annonces/" + a.getId() : null,
                LocalDateTime.now());
    }

    /** Lien public de vérification d'une annonce. */
    public String verificationUrl(Long annonceId) {
        return publicBaseUrl + "/verifie/" + annonceId;
    }

    /**
     * Mention à ajouter au texte d'une annonce diffusée, ou rien si l'agence qui publie n'est pas
     * vérifiée (pas de badge sans contrôle).
     */
    @Transactional(readOnly = true)
    public Optional<String> badge(Annonce a) {
        if ("OWNER".equals(a.getPublisherKind()) || !agencies.isVerified(a.getOrgId())) {
            return Optional.empty();
        }
        boolean title = listings.propertyVerified(a);
        return Optional.of(
                "✓ Vérifié Atlas : agence contrôlée par Atlas Immobilier (registre de commerce et"
                        + " ICE)"
                        + (title ? ", titre foncier vérifié" : "")
                        + ". Vérifier cette annonce : "
                        + verificationUrl(a.getId()));
    }
}
