package com.example.backend.platform;

import com.example.backend.adoption.AgencyUsageService;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.config.RateLimitConfig;
import com.example.backend.dto.RateLimitTierDto;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.mandate.OrgScope;
import com.example.backend.messagequota.MessageQuotaService;
import com.example.backend.platform.PlatformOrganizationService.OrganizationRow;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.service.RateLimitService;
import com.example.backend.service.TeamDirectoryService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fiche d'une agence pour l'équipe Atlas (EX-PLT-009) : ce que la plateforme sait d'elle, sans
 * aucune donnée de ses clients. Celles-ci demandent un accès support.
 */
@Service
public class PlatformAgencyService {

    public record Contact(String address, String phone, String email, String website) {}

    /** {@code custom} null : l'agence suit la limite standard. */
    public record RequestLimit(Integer custom, int standard) {}

    static final int MIN_REQUESTS = 30;
    static final int MAX_REQUESTS = 5_000;

    public record Verification(
            String status,
            String rc,
            String ice,
            String contact,
            LocalDateTime requestedAt,
            String note) {}

    public record Sheet(
            OrganizationRow organization,
            Contact contact,
            Verification verification,
            SubscriptionService.PlatformRow subscription,
            AgencyUsageService.UsageRow usage,
            List<EntitlementService.FeatureStatus> modules,
            MessageQuotaService.Status messages,
            RequestLimit requestLimit,
            List<TeamMemberResponse> members,
            /** Faux : annuaire injoignable, la liste vient des dossiers et peut être incomplète. */
            boolean membersFromDirectory,
            /** Démo gagnée d'où l'agence a été créée, avec son profil ; vide sinon (SF-04). */
            Demo demo) {}

    /** Profil saisi dans la demande de démo, recopié à la création de l'agence (décision D5). */
    public record Demo(Long dossierId, Map<String, Object> profile) {}

    private final OrganizationRepository organizations;
    private final SubscriptionService subscriptions;
    private final AgencyUsageService usage;
    private final EntitlementService entitlements;
    private final MessageQuotaService messages;
    private final TeamDirectoryService team;
    private final OrgScope orgScope;
    private final RateLimitService rateLimits;
    private final RateLimitConfig rateLimitConfig;

    public PlatformAgencyService(
            OrganizationRepository organizations,
            SubscriptionService subscriptions,
            AgencyUsageService usage,
            EntitlementService entitlements,
            MessageQuotaService messages,
            TeamDirectoryService team,
            OrgScope orgScope,
            RateLimitService rateLimits,
            RateLimitConfig rateLimitConfig) {
        this.organizations = organizations;
        this.subscriptions = subscriptions;
        this.usage = usage;
        this.entitlements = entitlements;
        this.messages = messages;
        this.team = team;
        this.orgScope = orgScope;
        this.rateLimits = rateLimits;
        this.rateLimitConfig = rateLimitConfig;
    }

    @Transactional(readOnly = true)
    public Sheet sheet(String orgId) {
        OrganizationEntity o = agency(orgId);
        TeamDirectoryService.Team members = orgScope.as(orgId, () -> team.team(orgId, true));
        return new Sheet(
                OrganizationRow.of(o),
                new Contact(
                        o.getAddressLine(),
                        o.getContactPhone(),
                        o.getContactEmail(),
                        o.getWebsite()),
                new Verification(
                        o.isVerified()
                                ? "VERIFIED"
                                : o.getVerificationStatus() == null
                                        ? "NONE"
                                        : o.getVerificationStatus(),
                        o.getVerificationRc(),
                        o.getVerificationIce(),
                        o.getVerificationContact(),
                        o.getVerificationRequestedAt(),
                        o.getVerificationNote()),
                subscriptions.platformRow(orgId),
                usage.withoutMembers().stream()
                        .filter(u -> u.orgId().equals(orgId))
                        .findFirst()
                        .orElse(null),
                entitlements.list(orgId),
                orgScope.as(orgId, () -> messages.status(orgId)),
                new RequestLimit(
                        rateLimits
                                .getRateLimitByOrgId(orgId)
                                .map(RateLimitTierDto::getRequestsPerMinute)
                                .orElse(null),
                        rateLimitConfig.getDefaultRequestsPerMinute()),
                members.members(),
                members.authoritative(),
                o.getDemoDossierId() == null
                        ? null
                        : new Demo(
                                o.getDemoDossierId(),
                                o.getDemoProfile() == null ? Map.of() : o.getDemoProfile()));
    }

    /**
     * Requêtes par minute de toute l'agence ; null : retour à la limite standard. Le plancher évite
     * de bloquer une agence par une faute de frappe.
     */
    @Transactional
    public void setRequestLimit(String orgId, Integer perMinute) {
        agency(orgId);
        if (perMinute != null && (perMinute < MIN_REQUESTS || perMinute > MAX_REQUESTS)) {
            throw PlatformErrors.bad(
                    "LIMIT_INVALID: entre "
                            + MIN_REQUESTS
                            + " et "
                            + MAX_REQUESTS
                            + " requêtes par minute.");
        }
        boolean exists = rateLimits.getRateLimitByOrgId(orgId).isPresent();
        if (perMinute == null) {
            if (exists) {
                rateLimits.deleteRateLimit(orgId);
            }
            return;
        }
        RateLimitTierDto dto = new RateLimitTierDto();
        dto.setOrgId(orgId);
        dto.setTierName("CUSTOM");
        dto.setRequestsPerMinute(perMinute);
        if (exists) {
            rateLimits.updateRateLimit(orgId, dto);
        } else {
            rateLimits.createRateLimit(dto);
        }
    }

    /**
     * 404 pour une organisation inconnue ou qui n'est pas une agence. À appeler avant toute écriture
     * de la console qui vise une agence : une faute de frappe ne doit rien créer.
     */
    public OrganizationEntity agency(String orgId) {
        return organizations
                .findByOrgId(orgId)
                .filter(o -> OrganizationEntity.TYPE_AGENCY.equals(o.getOrgType()))
                .orElseThrow(
                        () -> PlatformErrors.notFound("AGENCY_NOT_FOUND: agence introuvable."));
    }
}
