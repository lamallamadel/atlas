package com.example.backend.people;

import com.example.backend.owner.PhoneNumbers;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Numéros qu'Atlas ne sait pas lire au format international (SF-31, EX-QDD-014) : ils restent tels
 * qu'ils ont été saisis ou importés, et l'administrateur les voit ici pour les corriger.
 */
@RestController
@RequestMapping("/api/v1/contacts/unreadable-phones")
@Tag(name = "Qualité des données", description = "Numéros illisibles (SF-31)")
public class UnreadablePhonesController {

    /** Au plus ce nombre de lignes : au-delà, l'écran dit qu'il y en a davantage. */
    static final int LIMIT = 200;

    private final EntityManager em;

    public UnreadablePhonesController(EntityManager em) {
        this.em = em;
    }

    /**
     * Fiche à corriger : un contact ({@code contactId}) ou la personne d'un dossier pas encore
     * qualifié ({@code dossierId}).
     */
    public record UnreadablePhone(Long contactId, Long dossierId, String name, String phone) {}

    public record UnreadablePhones(int total, List<UnreadablePhone> items) {}

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Numéros illisibles des contacts et des leads de l'agence")
    @Transactional(readOnly = true)
    public UnreadablePhones list() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        List<UnreadablePhone> all = new ArrayList<>();
        List<Object[]> contacts =
                em.createQuery(
                                "SELECT c.id, c.displayName, c.phone FROM ContactEntity c WHERE"
                                        + " c.orgId = :orgId AND c.phone IS NOT NULL AND"
                                        + " c.archivedAt IS NULL ORDER BY c.id",
                                Object[].class)
                        .setParameter("orgId", orgId)
                        .getResultList();
        for (Object[] r : contacts) {
            if (!PhoneNumbers.isReadable((String) r[2])) {
                all.add(new UnreadablePhone((Long) r[0], null, (String) r[1], (String) r[2]));
            }
        }
        List<Object[]> leads =
                em.createQuery(
                                "SELECT d.id, l.name, l.phone FROM Dossier d, LeadEntity l WHERE"
                                        + " d.leadId = l.id AND d.contactId IS NULL AND"
                                        + " l.contactId IS NULL AND l.phone IS NOT NULL AND"
                                        + " d.orgId = :orgId ORDER BY d.id",
                                Object[].class)
                        .setParameter("orgId", orgId)
                        .getResultList();
        for (Object[] r : leads) {
            if (!PhoneNumbers.isReadable((String) r[2])) {
                all.add(new UnreadablePhone(null, (Long) r[0], (String) r[1], (String) r[2]));
            }
        }
        return new UnreadablePhones(all.size(), all.stream().limit(LIMIT).toList());
    }
}
