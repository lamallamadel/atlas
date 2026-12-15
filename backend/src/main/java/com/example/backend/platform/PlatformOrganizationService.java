package com.example.backend.platform;

import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Organisations vues par l'équipe Atlas : liste, suspension, réactivation (SF-26). */
@Service
public class PlatformOrganizationService {

    static final int REASON_MIN = 3;
    static final int REASON_MAX = 500;

    public record OrganizationRow(
            String orgId,
            String name,
            String type,
            String city,
            boolean verified,
            LocalDateTime createdAt,
            LocalDateTime suspendedAt) {

        static OrganizationRow of(OrganizationEntity o) {
            return new OrganizationRow(
                    o.getOrgId(),
                    o.getDisplayName() == null ? o.getOrgId() : o.getDisplayName(),
                    o.getOrgType(),
                    o.getCity(),
                    o.isVerified(),
                    o.getCreatedAt(),
                    o.getSuspendedAt());
        }
    }

    private final OrganizationRepository organizations;

    public PlatformOrganizationService(OrganizationRepository organizations) {
        this.organizations = organizations;
    }

    /** {@code q} cherche dans le nom et l'identifiant ; un filtre vide ne filtre pas. */
    @Transactional(readOnly = true)
    public Page<OrganizationRow> list(String q, String type, Boolean suspended, Pageable page) {
        return organizations
                .searchForPlatform(
                        isBlank(q) ? null : "%" + escape(q.trim()) + "%",
                        isBlank(type) ? null : type.trim().toUpperCase(Locale.ROOT),
                        suspended,
                        page)
                .map(OrganizationRow::of);
    }

    /**
     * Ferme l'accès et masque ce qui est public. Les statuts des annonces, des programmes et des
     * mandats ne changent pas, pour que la réactivation rétablisse tout (R-PLT-06).
     */
    @Transactional
    public OrganizationRow suspend(String orgId, String reason) {
        requireReason(reason);
        OrganizationEntity o = find(orgId);
        if (OrganizationEntity.TYPE_PLATFORM.equals(o.getOrgType())
                || orgId.equals(TenantContext.getOrgId())) {
            throw error(
                    HttpStatus.CONFLICT,
                    "ORG_PROTECTED: l'organisation de la plateforme ne peut pas être suspendue.");
        }
        if (o.isSuspended()) {
            throw error(
                    HttpStatus.CONFLICT,
                    "ALREADY_SUSPENDED: cette organisation est déjà suspendue.");
        }
        o.setSuspendedAt(LocalDateTime.now());
        return OrganizationRow.of(organizations.save(o));
    }

    @Transactional
    public OrganizationRow reactivate(String orgId, String reason) {
        requireReason(reason);
        OrganizationEntity o = find(orgId);
        if (!o.isSuspended()) {
            throw error(
                    HttpStatus.CONFLICT, "NOT_SUSPENDED: cette organisation n'est pas suspendue.");
        }
        o.setSuspendedAt(null);
        return OrganizationRow.of(organizations.save(o));
    }

    private OrganizationEntity find(String orgId) {
        return organizations
                .findByOrgId(orgId)
                .orElseThrow(
                        () ->
                                error(
                                        HttpStatus.NOT_FOUND,
                                        "ORG_NOT_FOUND: organisation introuvable."));
    }

    private static void requireReason(String reason) {
        int length = reason == null ? 0 : reason.trim().length();
        if (length < REASON_MIN || length > REASON_MAX) {
            throw error(
                    HttpStatus.BAD_REQUEST,
                    "REASON_REQUIRED: indiquez un motif de 3 à 500 caractères.");
        }
    }

    /** « % » et « _ » se cherchent comme du texte ({@code escape '!'} dans la requête). */
    private static String escape(String q) {
        return q.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static ResponseStatusException error(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}
