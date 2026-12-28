package com.example.backend.owner;

import com.example.backend.deals.PropertyOwnerEntity;
import com.example.backend.deals.PropertyOwnerRepository;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.PropertyRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Biens du propriétaire connecté (UC-P2), toujours dans son organisation personnelle. */
@Service
public class OwnerPropertyService {

    static final Set<String> TRANSACTIONS = Set.of("SALE", "RENT");

    private final OwnerContext ownerContext;
    private final PropertyRepository properties;
    private final PropertyOwnerRepository owners;
    private final AnnonceRepository annonces;

    public OwnerPropertyService(
            OwnerContext ownerContext,
            PropertyRepository properties,
            PropertyOwnerRepository owners,
            AnnonceRepository annonces) {
        this.annonces = annonces;
        this.owners = owners;
        this.ownerContext = ownerContext;
        this.properties = properties;
    }

    public record PropertyRequest(
            String title,
            String propertyType,
            String transactionType,
            String city,
            String district,
            String address,
            Double surface,
            Integer rooms,
            BigDecimal expectedPrice,
            String description,
            String landTitleNumber) {}

    @Transactional(readOnly = true)
    public List<PropertyEntity> list() {
        String orgId = ownerContext.requireOwnerOrg().getOrgId();
        return properties.findByOrgIdOrderByCreatedAtDesc(orgId);
    }

    @Transactional(readOnly = true)
    public PropertyEntity get(Long id) {
        String orgId = ownerContext.requireOwnerOrg().getOrgId();
        return properties
                .findById(id)
                .filter(p -> orgId.equals(p.getOrgId()))
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Bien introuvable"));
    }

    @Transactional
    public PropertyEntity create(PropertyRequest request) {
        String orgId = ownerContext.requireOwnerOrg().getOrgId();
        PropertyEntity p = new PropertyEntity();
        p.setOrgId(orgId);
        apply(p, request);
        properties.save(p);
        owners.save(new PropertyOwnerEntity(p.getId(), orgId, null, p.getCreatedBy()));
        return p;
    }

    @Transactional
    public PropertyEntity update(Long id, PropertyRequest request) {
        PropertyEntity p = get(id);
        apply(p, request);
        annonces.findFirstByOrgIdAndPropertyId(p.getOrgId(), p.getId())
                .ifPresent(a -> updateListing(a, p));
        return properties.save(p);
    }

    /** L'annonce suit le bien : sinon une surface corrigée continue de bloquer la publication. */
    private void updateListing(Annonce annonce, PropertyEntity p) {
        boolean otherTransaction = annonce.getType() != OwnerAnnonceService.typeOf(p);
        boolean onlineOrPending =
                AnnonceStatus.normalize(annonce.getStatus()) == AnnonceStatus.PUBLISHED
                        || OwnerAnnonceService.MOD_PENDING.equals(annonce.getModerationStatus());
        if (onlineOrPending && otherTransaction) {
            // Le prix affiché n'a plus de sens : un prix de vente deviendrait un loyer.
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "ANNONCE_ONLINE: retirez d'abord l'annonce pour passer de la vente à la"
                            + " location, ou l'inverse.");
        }
        if (otherTransaction) {
            // Un prix de vente ne devient pas un loyer : le propriétaire le redonne.
            annonce.setPrice(null);
        }
        OwnerAnnonceService.copyProperty(annonce, p);
        annonce.setUpdatedAt(LocalDateTime.now());
        annonces.save(annonce);
    }

    private static void apply(PropertyEntity p, PropertyRequest r) {
        if (r.title() == null || r.title().isBlank()) {
            throw bad("TITLE_REQUIRED: donnez un titre au bien.");
        }
        if (r.city() == null || r.city().isBlank()) {
            throw bad("CITY_REQUIRED: indiquez la ville.");
        }
        String tx = r.transactionType() == null ? "" : r.transactionType().trim().toUpperCase();
        if (!TRANSACTIONS.contains(tx)) {
            throw bad("TRANSACTION_REQUIRED: vente (SALE) ou location (RENT).");
        }
        if (r.surface() != null && !(r.surface() > 0)) {
            throw bad("SURFACE_INVALID: la surface doit être supérieure à 0.");
        }
        if (r.rooms() != null && r.rooms() <= 0) {
            throw bad("ROOMS_INVALID: le nombre de pièces doit être supérieur à 0.");
        }
        if (r.expectedPrice() != null && r.expectedPrice().signum() <= 0) {
            throw bad("PRICE_INVALID: le prix doit être supérieur à 0.");
        }
        p.setTitle(r.title().trim());
        p.setPropertyType(trim(r.propertyType()));
        p.setTransactionType(tx);
        p.setCity(r.city().trim());
        p.setDistrict(trim(r.district()));
        p.setAddress(trim(r.address()));
        p.setSurface(r.surface());
        p.setRooms(r.rooms());
        p.setExpectedPrice(r.expectedPrice());
        p.setCurrency("MAD");
        p.setDescription(trim(r.description()));
        String landTitle = trim(r.landTitleNumber());
        if (!java.util.Objects.equals(landTitle, p.getLandTitleNumber())) {
            // Un autre titre foncier n'a pas été contrôlé : le badge « Bien vérifié » tombe.
            p.setVerificationStatus(PropertyEntity.VERIFICATION_NONE);
        }
        p.setLandTitleNumber(landTitle);
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
