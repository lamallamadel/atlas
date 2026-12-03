package com.example.backend.account;

import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.security.AgencyRole;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Compte de l'utilisateur connecté (Paramètres → Profil). Lecture seule : nom, e-mail et téléphone
 * viennent du jeton Keycloak, l'agence de la table {@code organization}. La modification passera
 * par Keycloak (lot 2).
 */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Account", description = "Compte de l'utilisateur connecté")
@PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
public class AccountController {

    public record AccountResponse(
            String userId,
            String name,
            String firstName,
            String lastName,
            String email,
            String phone,
            String role,
            String roleLabel,
            String orgId,
            String agencyName,
            boolean agencyVerified) {}

    private final OrganizationRepository organizations;

    public AccountController(OrganizationRepository organizations) {
        this.organizations = organizations;
    }

    @GetMapping
    @Operation(summary = "Compte de l'utilisateur connecté et son agence")
    public AccountResponse me() {
        Jwt jwt = currentJwt();
        String orgId = TenantContext.getOrgId();
        OrganizationEntity org =
                orgId == null ? null : organizations.findByOrgId(orgId).orElse(null);
        AgencyRole role = AccessPolicy.currentRole();
        String agencyName =
                org != null && org.getDisplayName() != null && !org.getDisplayName().isBlank()
                        ? org.getDisplayName()
                        : orgId;
        return new AccountResponse(
                CurrentUser.id().orElse(null),
                CurrentUser.displayName().orElse(null),
                claim(jwt, "given_name"),
                claim(jwt, "family_name"),
                claim(jwt, "email"),
                claim(jwt, "phone_number"),
                role == null ? null : role.name(),
                role == null ? null : role.label(),
                orgId,
                agencyName,
                org != null && org.isVerified());
    }

    private static Jwt currentJwt() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Jwt jwt ? jwt : null;
    }

    private static String claim(Jwt jwt, String name) {
        if (jwt == null) {
            return null;
        }
        String value = jwt.getClaimAsString(name);
        return value == null || value.isBlank() ? null : value.trim();
    }
}
