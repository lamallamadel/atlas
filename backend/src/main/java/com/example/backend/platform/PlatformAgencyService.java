package com.example.backend.platform;

import com.example.backend.adoption.AgencyUsageService;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.mandate.OrgScope;
import com.example.backend.messagequota.MessageQuotaService;
import com.example.backend.platform.PlatformOrganizationService.OrganizationRow;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.service.TeamDirectoryService;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fiche d'une agence pour l'équipe Atlas (EX-PLT-009) : ce que la plateforme sait d'elle, sans
 * aucune donnée de ses clients. Celles-ci demandent un accès support.
 */
@Service
public class PlatformAgencyService {

    public record Contact(String address, String phone, String email, String website) {}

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
            List<TeamMemberResponse> members,
            /** Faux : annuaire injoignable, la liste vient des dossiers et peut être incomplète. */
            boolean membersFromDirectory) {}

    private final OrganizationRepository organizations;
    private final SubscriptionService subscriptions;
    private final AgencyUsageService usage;
    private final EntitlementService entitlements;
    private final MessageQuotaService messages;
    private final TeamDirectoryService team;
    private final OrgScope orgScope;

    public PlatformAgencyService(
            OrganizationRepository organizations,
            SubscriptionService subscriptions,
            AgencyUsageService usage,
            EntitlementService entitlements,
            MessageQuotaService messages,
            TeamDirectoryService team,
            OrgScope orgScope) {
        this.organizations = organizations;
        this.subscriptions = subscriptions;
        this.usage = usage;
        this.entitlements = entitlements;
        this.messages = messages;
        this.team = team;
        this.orgScope = orgScope;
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
                usage.usage().stream()
                        .filter(u -> u.orgId().equals(orgId))
                        .findFirst()
                        .orElse(null),
                entitlements.list(orgId),
                orgScope.as(orgId, () -> messages.status(orgId)),
                members.members(),
                members.authoritative());
    }

    /** 404 pour une organisation inconnue ou qui n'est pas une agence. */
    OrganizationEntity agency(String orgId) {
        return organizations
                .findByOrgId(orgId)
                .filter(o -> OrganizationEntity.TYPE_AGENCY.equals(o.getOrgType()))
                .orElseThrow(
                        () -> PlatformErrors.notFound("AGENCY_NOT_FOUND: agence introuvable."));
    }
}
