package com.example.backend.platform;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.workflow.DossierWorkflowCatalog;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Une démo gagnée propose de créer l'agence (SF-04, EX-DEM-026, décision D4) : fiche préremplie
 * depuis la demande, rien n'est créé avant que l'équipe confirme le formulaire de la console. La
 * démo se lit dans l'organisation de la plateforme, quelle que soit l'organisation de l'en-tête.
 */
@Service
public class DemoAgencyService {

    static final String DEMO_CASE_TYPE = "CRM_LEAD_B2B_DEMO";

    /**
     * Fiche proposée pour l'agence. Le formulaire de démo ne demande pas le nom de l'agence :
     * {@code name} reste vide, à saisir. {@code agencyOrgId} rempli : l'agence existe déjà.
     */
    public record Draft(
            Long dossierId,
            String statusCode,
            boolean won,
            String name,
            String city,
            String phone,
            String email,
            String adminFirstName,
            String adminLastName,
            Map<String, Object> profile,
            String agencyOrgId,
            String agencyName) {}

    private final DossierRepository dossiers;
    private final OrganizationRepository organizations;
    private final OrgScope orgScope;
    private final String platformOrgId;

    public DemoAgencyService(
            DossierRepository dossiers,
            OrganizationRepository organizations,
            OrgScope orgScope,
            @Value("${atlas.portal.platform-org-id:ORG-001}") String platformOrgId) {
        this.dossiers = dossiers;
        this.organizations = organizations;
        this.orgScope = orgScope;
        this.platformOrgId = platformOrgId;
    }

    @Transactional(readOnly = true)
    public Draft draft(Long dossierId) {
        Dossier d = demo(dossierId);
        Optional<OrganizationEntity> agency = organizations.findByDemoDossierId(d.getId());
        String[] names = splitName(d.getLeadName());
        return new Draft(
                d.getId(),
                d.getStatusCode(),
                DossierWorkflowCatalog.B2B_WON.equals(d.getStatusCode()),
                null,
                text(profile(d).get("city")),
                d.getLeadPhone(),
                d.getLeadEmail(),
                names[0],
                names[1],
                profile(d),
                agency.map(OrganizationEntity::getOrgId).orElse(null),
                agency.map(OrganizationEntity::getDisplayName).orElse(null));
    }

    /**
     * Démo gagnée sans agence, dont le profil est recopié dans la fiche de l'agence créée : 404,
     * sinon 409 si elle n'est pas gagnée ou a déjà son agence.
     */
    Map<String, Object> claim(Long dossierId) {
        Dossier d = demo(dossierId);
        if (!DossierWorkflowCatalog.B2B_WON.equals(d.getStatusCode())) {
            throw PlatformErrors.conflict(
                    "DEMO_NOT_WON: l'agence se crée depuis une démo gagnée seulement.");
        }
        organizations
                .findByDemoDossierId(d.getId())
                .ifPresent(
                        o -> {
                            throw PlatformErrors.conflict(
                                    "DEMO_AGENCY_EXISTS: l'agence de cette démo existe déjà ("
                                            + o.getDisplayName()
                                            + ").");
                        });
        return profile(d);
    }

    private Dossier demo(Long dossierId) {
        if (dossierId == null) {
            throw PlatformErrors.notFound("DEMO_NOT_FOUND: demande de démo introuvable.");
        }
        return orgScope.as(platformOrgId, () -> dossiers.findById(dossierId))
                .filter(d -> platformOrgId.equals(d.getOrgId()))
                .filter(d -> DEMO_CASE_TYPE.equals(d.getCaseType()))
                .orElseThrow(
                        () ->
                                PlatformErrors.notFound(
                                        "DEMO_NOT_FOUND: demande de démo introuvable."));
    }

    private static Map<String, Object> profile(Dossier d) {
        Map<String, Object> details = d.getLeadDetails();
        return details == null ? Map.of() : new LinkedHashMap<>(details);
    }

    /** « Karim Alaoui » : prénom puis nom ; un seul mot va au prénom. */
    static String[] splitName(String fullName) {
        String n = fullName == null ? "" : fullName.trim().replaceAll("\\s+", " ");
        int space = n.indexOf(' ');
        if (n.isEmpty()) {
            return new String[] {null, null};
        }
        return space < 0
                ? new String[] {n, null}
                : new String[] {n.substring(0, space), n.substring(space + 1)};
    }

    private static String text(Object value) {
        return value instanceof String s && !s.isBlank() ? s : null;
    }
}
