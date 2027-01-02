package com.example.backend.service;

import com.example.backend.deals.OpportunityEntity;
import com.example.backend.deals.OpportunityRepository;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.mandate.MandateMarketplaceService;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateOfferRepository;
import com.example.backend.repository.MandateRepository;
import com.example.backend.repository.PropertyRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflowCatalog;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Fiche d'un dossier de mandat (SF-03 EX-CRM-055) : le bien confié, le mandat et sa diffusion, lus
 * en une fois depuis le dossier. Le mandat signé sur Atlas, le bien saisi par l'agence (bien confié
 * hors Atlas, ADR 0015) et les annonces de l'agence pour ce bien sont rapprochés ici ; l'écran n'a
 * pas à connaître ces trois chemins.
 */
@Service
public class DossierMandateSheetService {

    /**
     * Le bien confié. {@code price} est le prix attendu par le propriétaire. L'adresse et le titre
     * foncier manquent une fois le mandat signé sur Atlas terminé (R-PROP-02).
     */
    public record Good(
            Long id,
            String title,
            String category,
            Double surface,
            Integer rooms,
            String city,
            String district,
            String address,
            String landTitleNumber,
            BigDecimal price,
            String currency) {}

    /**
     * Le mandat. {@code origin} dit comment le bien a été confié : ATLAS (signé en ligne), PAPER ou
     * VERBAL ; les conditions ne sont connues que pour un mandat signé sur Atlas.
     */
    public record Mandate(
            Long id,
            String origin,
            String mandateType,
            Integer durationMonths,
            String status,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            LocalDateTime signedAt,
            String commissionKind,
            BigDecimal commissionValue,
            String commissionPayer) {}

    public record Listing(
            Long id, String title, String status, BigDecimal price, String currency) {}

    /**
     * {@code matchAnnonceId} : l'annonce publiée sur laquelle se lit l'appariement des clients de
     * l'agence ; absente tant qu'aucune annonce du bien n'est en ligne.
     */
    public record Sheet(
            Good property,
            Mandate mandate,
            List<Listing> listings,
            long visits,
            long offers,
            Long matchAnnonceId) {}

    private final DossierRepository dossiers;
    private final MandateRepository mandates;
    private final PropertyRepository properties;
    private final AnnonceRepository annonces;
    private final OpportunityRepository opportunities;
    private final MandateOfferRepository offers;
    private final EntityManager entityManager;

    public DossierMandateSheetService(
            DossierRepository dossiers,
            MandateRepository mandates,
            PropertyRepository properties,
            AnnonceRepository annonces,
            OpportunityRepository opportunities,
            MandateOfferRepository offers,
            EntityManager entityManager) {
        this.dossiers = dossiers;
        this.mandates = mandates;
        this.properties = properties;
        this.annonces = annonces;
        this.opportunities = opportunities;
        this.offers = offers;
        this.entityManager = entityManager;
    }

    /**
     * Ce qu'un dossier de mandat rapproche : son mandat signé sur Atlas, le bien confié et les
     * annonces de l'agence pour ce bien, celle du dossier en premier. La fiche et la carte « Prix
     * et conditions » (EX-CRM-070) lisent le même rapprochement.
     */
    public record Context(
            Dossier dossier,
            String caseType,
            MandateEntity signed,
            OpportunityEntity opportunity,
            PropertyEntity property,
            Annonce own,
            List<Annonce> listings) {}

    @Transactional(readOnly = true)
    public Sheet sheet(Long dossierId) {
        Context c = context(dossierId);
        MandateEntity signed = c.signed();
        Map<Long, Annonce> found = new LinkedHashMap<>();
        c.listings().forEach(a -> found.put(a.getId(), a));
        List<Listing> listings = new ArrayList<>();
        Long matchAnnonceId = null;
        for (Annonce a : found.values()) {
            AnnonceStatus status = AnnonceStatus.normalize(a.getStatus());
            listings.add(
                    new Listing(
                            a.getId(),
                            a.getTitle(),
                            status == null ? null : status.name(),
                            a.getPrice(),
                            a.getCurrency()));
            if (matchAnnonceId == null && status == AnnonceStatus.PUBLISHED) {
                matchAnnonceId = a.getId();
            }
        }

        // R-PROP-02 : l'adresse et le titre foncier du bien d'un propriétaire ne se lisent que tant
        // que le mandat est en attente de signature ou en cours.
        boolean exact =
                signed == null
                        || MandateMarketplaceService.LIVE_MANDATE.contains(signed.getStatus());
        return new Sheet(
                good(c.property(), signed == null ? shown(c) : null, c.own(), exact),
                mandate(signed, c.opportunity(), c.property()),
                listings,
                visits(found.keySet()),
                signed == null
                        ? 0
                        : offers.findByMandateIdOrderByCreatedAtDesc(signed.getId()).size(),
                matchAnnonceId);
    }

    /** 404 hors de l'agence ou du périmètre de l'agent, 409 si le dossier n'est pas un mandat. */
    @Transactional(readOnly = true)
    public Context context(Long dossierId) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        // Lecture par requête : les filtres de l'entité (agence, « mes dossiers ») s'appliquent.
        Dossier dossier =
                dossiers.findByIdWithRelations(dossierId)
                        .filter(d -> orgId.equals(d.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + dossierId));
        String caseType = DossierStatusCodes.effectiveCaseType(dossier.getCaseType());
        if (!DossierWorkflowCatalog.MANDATE_CASE_TYPES.contains(caseType)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Ce dossier n'est pas un dossier de mandat.");
        }

        MandateEntity signed =
                mandates.findByDossierId(dossierId)
                        .filter(m -> orgId.equals(m.getAgencyOrgId()))
                        .orElse(null);
        OpportunityEntity opportunity =
                dossier.getOpportunityId() == null
                        ? null
                        : opportunities.findById(dossier.getOpportunityId()).orElse(null);
        Annonce own =
                dossier.getAnnonceId() == null
                        ? null
                        : annonces.findById(dossier.getAnnonceId())
                                .filter(a -> orgId.equals(a.getOrgId()))
                                .orElse(null);

        // Le bien : celui du mandat signé, sinon celui de l'affaire, sinon celui de l'annonce.
        Long propertyId =
                signed != null
                        ? signed.getPropertyId()
                        : opportunity != null && opportunity.getPropertyId() != null
                                ? opportunity.getPropertyId()
                                : own != null ? own.getPropertyId() : null;
        PropertyEntity property =
                propertyId == null
                        ? null
                        : properties
                                .findById(propertyId)
                                // Hors mandat signé, seul un bien saisi par cette agence se lit.
                                .filter(p -> signed != null || orgId.equals(p.getEnteredByOrgId()))
                                .orElse(null);

        // Les annonces de l'agence pour ce bien, celle du dossier comprise.
        Map<Long, Annonce> found = new LinkedHashMap<>();
        if (own != null) {
            found.put(own.getId(), own);
        }
        if (property != null) {
            annonces.findByPropertyIdOrderByIdAsc(property.getId()).stream()
                    .filter(a -> orgId.equals(a.getOrgId()))
                    .forEach(a -> found.putIfAbsent(a.getId(), a));
        }
        return new Context(
                dossier, caseType, signed, opportunity, property, own, List.copyOf(found.values()));
    }

    /**
     * L'annonce qui dit le bien aujourd'hui : même choix que la liste des dossiers et que la carte
     * « Prix et conditions ».
     */
    private static Annonce shown(Context c) {
        if (c.own() != null) {
            return c.own();
        }
        return c.listings().stream()
                .filter(a -> a.getStatus() != AnnonceStatus.ARCHIVED)
                .min(
                        java.util.Comparator.comparingInt(
                                a -> DossierSummaryService.rank(a.getStatus())))
                .orElse(null);
    }

    /**
     * Le bien, ou à défaut ce que l'annonce du dossier en dit. {@code shown} : pour un bien confié
     * hors d'Atlas, l'annonce de l'agence, qui suit le prix et le titre ; le bien n'en est que la
     * copie du premier jour.
     */
    private static Good good(PropertyEntity p, Annonce shown, Annonce a, boolean exact) {
        if (p != null && shown != null) {
            return new Good(
                    p.getId(),
                    shown.getTitle(),
                    shown.getCategory(),
                    shown.getSurface(),
                    shown.getRooms(),
                    shown.getCity(),
                    shown.getDistrict(),
                    exact ? p.getAddress() : null,
                    exact ? p.getLandTitleNumber() : null,
                    shown.getPrice(),
                    shown.getCurrency());
        }
        if (p != null) {
            return new Good(
                    p.getId(),
                    p.getTitle(),
                    p.getPropertyType(),
                    p.getSurface(),
                    p.getRooms(),
                    p.getCity(),
                    p.getDistrict(),
                    exact ? p.getAddress() : null,
                    exact ? p.getLandTitleNumber() : null,
                    p.getExpectedPrice(),
                    p.getCurrency());
        }
        if (a == null) {
            return null;
        }
        return new Good(
                null,
                a.getTitle(),
                a.getCategory(),
                a.getSurface(),
                a.getRooms(),
                a.getCity(),
                a.getDistrict(),
                a.getAddress(),
                null,
                a.getPrice(),
                a.getCurrency());
    }

    private static Mandate mandate(
            MandateEntity m, OpportunityEntity opportunity, PropertyEntity property) {
        if (m != null) {
            return new Mandate(
                    m.getId(),
                    OpportunityEntity.Origin.ATLAS.name(),
                    m.getMandateType(),
                    m.getDurationMonths(),
                    m.getStatus(),
                    m.getStartsAt(),
                    m.getEndsAt(),
                    m.getSignedAt(),
                    m.getCommissionKind(),
                    m.getCommissionValue(),
                    m.getCommissionPayer());
        }
        // Bien confié hors Atlas : seule la façon est connue (papier, verbal).
        boolean entrusted =
                opportunity != null
                        && property != null
                        && property.getId().equals(opportunity.getPropertyId());
        if (!entrusted || opportunity.getOrigin() == null) {
            return null;
        }
        return new Mandate(
                null,
                opportunity.getOrigin().name(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /**
     * Visites planifiées sur les annonces du bien. Un agent borné à ses dossiers ne compte que
     * celles de ses clients : le filtre de l'appariement s'applique.
     */
    private long visits(java.util.Collection<Long> annonceIds) {
        if (annonceIds.isEmpty()) {
            return 0;
        }
        return entityManager
                .createQuery(
                        "SELECT COUNT(m) FROM AnnonceDossierMatch m"
                                + " WHERE m.annonceId IN :ids AND m.visitAppointmentId IS NOT NULL",
                        Long.class)
                .setParameter("ids", annonceIds)
                .getSingleResult();
    }
}
