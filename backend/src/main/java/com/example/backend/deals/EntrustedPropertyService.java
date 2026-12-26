package com.example.backend.deals;

import com.example.backend.dto.DossierCreateRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.PartiePrenanteEntity;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.PartiePrenanteRole;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.PartiePrenanteRepository;
import com.example.backend.repository.PropertyRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.DossierService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Bien confié à l'agence hors d'Atlas, sur mandat papier ou de vive voix (ADR 0015). L'agence
 * saisit la fiche sans en être propriétaire ; le nom du propriétaire est facultatif et peut être
 * confidentiel. Un nom confidentiel ne va jamais sur le dossier : exports, API publique, assistant
 * et messages lisent le dossier, ils ne peuvent donc pas le sortir.
 */
@Service
public class EntrustedPropertyService {

    private static final Set<AnnonceType> RENTALS =
            Set.of(AnnonceType.RENT, AnnonceType.RENTAL, AnnonceType.LEASE, AnnonceType.SEASONAL);

    private static final BigDecimal WHOLE = BigDecimal.valueOf(100);

    public record OwnerView(
            Long id, Long contactId, String name, boolean confidential, BigDecimal share) {}

    /**
     * @param origin absent si le bien n'est pas confié ou si personne ne l'a dit (import)
     * @param dossierId absent si le dossier est hors de vos droits
     * @param agent qui suit le bien
     */
    public record EntrustmentView(
            boolean entrusted,
            OpportunityEntity.Origin origin,
            String agent,
            Long dossierId,
            List<OwnerView> owners) {}

    public record OwnerRequest(
            @jakarta.validation.constraints.Size(max = 255) String name,
            @jakarta.validation.constraints.Size(max = 50) String phone,
            @jakarta.validation.constraints.Email @jakarta.validation.constraints.Size(max = 255)
                    String email,
            @jakarta.validation.constraints.DecimalMin(value = "0", inclusive = false)
                    @jakarta.validation.constraints.DecimalMax("100")
                    @jakarta.validation.constraints.Digits(integer = 3, fraction = 2)
                    BigDecimal share,
            boolean confidential) {}

    private final AnnonceRepository annonces;
    private final PropertyRepository properties;
    private final PropertyOwnerRepository owners;
    private final OpportunityRepository opportunities;
    private final ContactOpportunityRepository links;
    private final ContactRepository contacts;
    private final AccountRepository accounts;
    private final DossierRepository dossiers;
    private final PartiePrenanteRepository parties;
    private final DossierService dossierService;
    private final DealConversionService conversion;

    public EntrustedPropertyService(
            AnnonceRepository annonces,
            PropertyRepository properties,
            PropertyOwnerRepository owners,
            OpportunityRepository opportunities,
            ContactOpportunityRepository links,
            ContactRepository contacts,
            AccountRepository accounts,
            DossierRepository dossiers,
            PartiePrenanteRepository parties,
            DossierService dossierService,
            DealConversionService conversion) {
        this.annonces = annonces;
        this.properties = properties;
        this.owners = owners;
        this.opportunities = opportunities;
        this.links = links;
        this.contacts = contacts;
        this.accounts = accounts;
        this.dossiers = dossiers;
        this.parties = parties;
        this.dossierService = dossierService;
        this.conversion = conversion;
    }

    @Transactional(readOnly = true)
    public EntrustmentView view(Long annonceId) {
        Annonce a = annonce(annonceId);
        PropertyEntity property = enteredHere(a);
        if (property == null) {
            boolean atlas = a.getMandateId() != null || a.getPropertyId() != null;
            return new EntrustmentView(
                    atlas, atlas ? OpportunityEntity.Origin.ATLAS : null, null, null, List.of());
        }
        Deal deal = deal(property);
        if (deal == null) {
            return new EntrustmentView(true, null, null, null, List.of());
        }
        return new EntrustmentView(
                true,
                deal.opportunity().getOrigin(),
                deal.dossier().getAssignedToName(),
                deal.dossier().getId(),
                ownersOf(property, deal));
    }

    /** Déclare le bien confié, avec les renseignements de l'annonce, ou corrige la façon. */
    @Transactional
    public EntrustmentView entrust(Long annonceId, OpportunityEntity.Origin origin) {
        if (origin == null || origin == OpportunityEntity.Origin.ATLAS) {
            throw new IllegalArgumentException("Indiquez un mandat papier ou un accord verbal.");
        }
        Annonce a = annonce(annonceId);
        PropertyEntity property = enteredHere(a);
        if (property != null) {
            requireDeal(property).opportunity().setOrigin(origin);
            return view(annonceId);
        }
        if (a.getMandateId() != null || a.getPropertyId() != null) {
            throw conflict("Ce bien est déjà suivi par un mandat de la bourse.");
        }
        PropertyEntity p = newProperty(a);
        boolean rent = "RENT".equals(p.getTransactionType());

        DossierCreateRequest request = new DossierCreateRequest();
        request.setCaseType(rent ? "CRM_MANDATE_RENT" : "CRM_MANDATE_SALE");
        request.setLeadName(DealConversionService.UNNAMED_OWNER);
        request.setNotes("Bien confié à l'agence : " + a.getTitle());
        Dossier dossier = dossiers.findById(dossierService.create(request).getId()).orElseThrow();
        newOpportunity(p, origin, dossier);
        return view(annonceId);
    }

    @Transactional
    public EntrustmentView addOwner(Long annonceId, OwnerRequest in) {
        PropertyEntity property = requireEntered(annonceId);
        Deal deal = requireDeal(property);
        // Le verrou sur le bien garde le total des parts sous 100 %, même à deux en même temps.
        properties.lock(property.getId());
        List<PropertyOwnerEntity> current =
                owners.findByPropertyIdAndEndedOnIsNullOrderById(property.getId());
        BigDecimal total =
                current.stream()
                        .map(PropertyOwnerEntity::getSharePercent)
                        .filter(Objects::nonNull)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (in.share() != null && total.add(in.share()).compareTo(WHOLE) > 0) {
            throw conflict(
                    "Le total des parts dépasserait 100 % : il reste "
                            + WHOLE.subtract(total).stripTrailingZeros().toPlainString()
                            + " %.");
        }
        String name = trim(in.name());
        if (name == null && (trim(in.phone()) != null || trim(in.email()) != null)) {
            throw new IllegalArgumentException("Donnez un nom à ce propriétaire.");
        }
        if (name == null && in.share() == null) {
            throw new IllegalArgumentException("Indiquez un nom ou une part.");
        }
        PropertyOwnerEntity owner =
                owners.save(
                        new PropertyOwnerEntity(
                                property.getId(), null, in.share(), CurrentUser.id().orElse(null)));
        if (name != null) {
            ContactEntity contact = new ContactEntity();
            contact.setOrgId(org());
            contact.setDisplayName(name);
            contact.setPhone(trim(in.phone()));
            contact.setEmail(trim(in.email()));
            contact.setConfidential(in.confidential());
            contacts.save(contact);
            linkOwner(contact.getId(), deal.opportunity().getId(), owner.getId());
            nameDossier(deal.dossier());
            // Mandat déjà signé sans nom : le compte du vendeur peut enfin s'ouvrir.
            conversion.sync(deal.dossier(), deal.dossier().getStatusCode());
        }
        return view(annonceId);
    }

    /** L'ancien propriétaire reste dans l'historique du bien, sans son nom. */
    @Transactional
    public EntrustmentView removeOwner(Long annonceId, Long ownerId) {
        PropertyEntity property = requireEntered(annonceId);
        Deal deal = requireDeal(property);
        PropertyOwnerEntity owner =
                owners.findByPropertyIdAndEndedOnIsNullOrderById(property.getId()).stream()
                        .filter(o -> o.getId().equals(ownerId))
                        .findFirst()
                        .orElseThrow(() -> new EntityNotFoundException("Propriétaire introuvable"));
        List<ContactOpportunityEntity> all =
                links.findByOpportunityIdOrderById(deal.opportunity().getId());
        for (ContactOpportunityEntity link : all) {
            if (!ownerId.equals(link.getPropertyOwnerId())) {
                continue;
            }
            ContactEntity contact = contacts.findById(link.getContactId()).orElseThrow();
            if (!AccessPolicy.canSeeContact(contact.isConfidential(), contact.getCreatedBy())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Ce propriétaire est confidentiel : demandez à la personne qui l'a saisi ou"
                                + " à un manager.");
            }
            if (link.getId().equals(all.get(0).getId())
                    && !accounts.findByOpportunityIdOrderById(deal.opportunity().getId())
                            .isEmpty()) {
                throw conflict(
                        "Un compte est ouvert à son nom : ce propriétaire ne se retire pas.");
            }
            // Le compromis lit les parties du dossier : l'ancien propriétaire en sort aussi.
            List<PartiePrenanteEntity> held =
                    parties.findByDossierId(deal.dossier().getId()).stream()
                            .filter(
                                    x ->
                                            x.getRole() == PartiePrenanteRole.OWNER
                                                    || x.getRole() == PartiePrenanteRole.SELLER)
                            .filter(x -> contact.getId().equals(x.getContactId()))
                            .toList();
            parties.deleteAll(held);
            if (held.isEmpty() && !contact.isConfidential()) {
                conversion.closedRole(
                        deal.dossier(),
                        contact.getId(),
                        PartiePrenanteRole.OWNER,
                        link.getCreatedAt(),
                        java.time.LocalDateTime.now());
            }
            links.delete(link);
            links.flush();
            nameDossier(deal.dossier());
            conversion.deleteIfUnused(contact.getId());
        }
        owner.end();
        owners.save(owner);
        nameDossier(deal.dossier());
        return view(annonceId);
    }

    /**
     * Annonce importée avec son propriétaire : fiche du bien et affaire, sans dire comment il a été
     * confié, le fichier ne le sait pas.
     *
     * @param known contact déjà créé pour la même personne dans ce fichier, sinon {@code null}
     * @return le contact du propriétaire
     */
    @Transactional
    public Long linkImported(Long annonceId, Dossier dossier, Long known) {
        PropertyEntity p = newProperty(annonce(annonceId));
        OpportunityEntity opportunity = newOpportunity(p, null, dossier);
        PropertyOwnerEntity owner =
                owners.save(
                        new PropertyOwnerEntity(
                                p.getId(), null, null, CurrentUser.id().orElse(null)));
        Long contactId = known;
        Long opened = dossier.getContactId();
        if (contactId == null) {
            // Le dossier a pu ouvrir la fiche avant que l'e-mail du fichier soit posé.
            ContactEntity contact =
                    opened == null
                            ? new ContactEntity()
                            : contacts.findById(opened).orElseGet(ContactEntity::new);
            contact.setOrgId(org());
            contact.setDisplayName(dossier.getLeadName());
            contact.setPhone(dossier.getLeadPhone());
            contact.setEmail(dossier.getLeadEmail());
            contactId = contacts.save(contact).getId();
        }
        linkOwner(contactId, opportunity.getId(), owner.getId());
        dossier.setContactId(contactId);
        dossiers.saveAndFlush(dossier);
        if (opened != null && !opened.equals(contactId)) {
            conversion.moveParties(dossier.getId(), opened, contactId);
            conversion.deleteIfUnused(opened);
        }
        return contactId;
    }

    private PropertyEntity newProperty(Annonce a) {
        boolean rent = a.getType() != null && RENTALS.contains(a.getType());
        PropertyEntity p = new PropertyEntity();
        p.setEnteredByOrgId(org());
        p.setTitle(a.getTitle());
        p.setPropertyType(a.getCategory());
        p.setTransactionType(rent ? "RENT" : "SALE");
        p.setCity(a.getCity() == null || a.getCity().isBlank() ? "Non précisée" : a.getCity());
        p.setDistrict(a.getDistrict());
        p.setAddress(a.getAddress());
        p.setSurface(a.getSurface());
        p.setRooms(a.getRooms());
        p.setExpectedPrice(a.getPrice());
        p.setCurrency(a.getCurrency());
        properties.save(p);
        a.setPropertyId(p.getId());
        annonces.save(a);
        return p;
    }

    private OpportunityEntity newOpportunity(
            PropertyEntity p, OpportunityEntity.Origin origin, Dossier dossier) {
        OpportunityEntity opportunity = new OpportunityEntity();
        opportunity.setOrgId(org());
        opportunity.setKind(OpportunityEntity.Kind.MANDATE);
        opportunity.setOrigin(origin);
        opportunity.setPropertyId(p.getId());
        opportunities.save(opportunity);
        dossier.setOpportunityId(opportunity.getId());
        dossiers.saveAndFlush(dossier);
        return opportunity;
    }

    private void linkOwner(Long contactId, Long opportunityId, Long ownerId) {
        ContactOpportunityEntity link = new ContactOpportunityEntity();
        link.setOrgId(org());
        link.setContactId(contactId);
        link.setOpportunityId(opportunityId);
        link.setRole("OWNER");
        link.setPropertyOwnerId(ownerId);
        links.saveAndFlush(link);
    }

    /** Le dossier porte le premier propriétaire nommé, sauf s'il est confidentiel. */
    private void nameDossier(Dossier dossier) {
        ContactEntity owner =
                links.findByOpportunityIdOrderById(dossier.getOpportunityId()).stream()
                        .findFirst()
                        .flatMap(l -> contacts.findById(l.getContactId()))
                        .orElse(null);
        dossier.setContactId(owner == null ? null : owner.getId());
        ContactEntity main = owner == null || owner.isConfidential() ? null : owner;
        dossier.setLeadName(
                main == null ? DealConversionService.UNNAMED_OWNER : main.getDisplayName());
        dossier.setLeadPhone(main == null ? null : main.getPhone());
        dossier.setLeadEmail(main == null ? null : main.getEmail());
        dossiers.saveAndFlush(dossier);
    }

    private List<OwnerView> ownersOf(PropertyEntity property, Deal deal) {
        Map<Long, ContactOpportunityEntity> byOwner =
                links.findByOpportunityIdOrderById(deal.opportunity().getId()).stream()
                        .filter(l -> l.getPropertyOwnerId() != null)
                        .collect(
                                Collectors.toMap(
                                        ContactOpportunityEntity::getPropertyOwnerId,
                                        Function.identity()));
        return owners.findByPropertyIdAndEndedOnIsNullOrderById(property.getId()).stream()
                .map(
                        o -> {
                            ContactOpportunityEntity link = byOwner.get(o.getId());
                            ContactEntity c =
                                    link == null
                                            ? null
                                            : contacts.findById(link.getContactId()).orElse(null);
                            boolean seen =
                                    c != null
                                            && AccessPolicy.canSeeContact(
                                                    c.isConfidential(), c.getCreatedBy());
                            return new OwnerView(
                                    o.getId(),
                                    seen ? c.getId() : null,
                                    seen ? c.getDisplayName() : null,
                                    c != null && c.isConfidential(),
                                    o.getSharePercent());
                        })
                .toList();
    }

    private record Deal(OpportunityEntity opportunity, Dossier dossier) {}

    /** Affaire et dossier du bien, ou {@code null} s'ils sont hors des droits de l'agent. */
    private Deal deal(PropertyEntity property) {
        return opportunities
                .findFirstByOrgIdAndPropertyIdOrderByIdDesc(org(), property.getId())
                .flatMap(
                        o ->
                                dossiers.findByOpportunityIdIn(List.of(o.getId())).stream()
                                        .findFirst()
                                        .map(d -> new Deal(o, d)))
                .orElse(null);
    }

    private Deal requireDeal(PropertyEntity property) {
        Deal deal = deal(property);
        if (deal == null) {
            throw new EntityNotFoundException("Bien introuvable, ou hors de vos droits");
        }
        return deal;
    }

    private Annonce annonce(Long id) {
        return annonces.findById(id)
                .filter(a -> org().equals(a.getOrgId()))
                .orElseThrow(() -> new EntityNotFoundException("Annonce introuvable"));
    }

    /** Fiche saisie par cette agence, seul accès hors mandat Atlas. */
    private PropertyEntity enteredHere(Annonce a) {
        return a.getPropertyId() == null
                ? null
                : properties
                        .findById(a.getPropertyId())
                        .filter(p -> org().equals(p.getEnteredByOrgId()))
                        .orElse(null);
    }

    private PropertyEntity requireEntered(Long annonceId) {
        PropertyEntity property = enteredHere(annonce(annonceId));
        if (property == null) {
            throw conflict("Indiquez d'abord comment ce bien est confié à l'agence.");
        }
        return property;
    }

    private static String org() {
        String org = TenantContext.getOrgId();
        if (org == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return org;
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
