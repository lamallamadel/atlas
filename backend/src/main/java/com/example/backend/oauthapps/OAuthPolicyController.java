package com.example.backend.oauthapps;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.util.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Ce que les membres peuvent autoriser (SF-28, EX-OAU-009, § 8) : l'administrateur choisit, le
 * manager lit.
 */
@RestController
@RequestMapping("/api/v1/developer/oauth-policy")
@RequiresFeature(Feature.ADDON_PUBLIC_API)
public class OAuthPolicyController {

    public record PolicyView(OAuthMemberPolicy memberPolicy) {}

    public record PolicyRequest(String memberPolicy) {}

    public record AllowRequest(Boolean allowed) {}

    private final OAuthMemberAccess access;
    private final OAuthAppService apps;

    public OAuthPolicyController(OAuthMemberAccess access, OAuthAppService apps) {
        this.access = access;
        this.apps = apps;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public PolicyView get() {
        return new PolicyView(access.policy(TenantContext.getOrgId()));
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public PolicyView set(@RequestBody PolicyRequest request) {
        OAuthMemberPolicy policy;
        try {
            policy = OAuthMemberPolicy.valueOf(request.memberPolicy());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "OAUTH_POLICY_UNKNOWN: choisissez ALLOWED_ONLY (applications permises) ou NONE"
                            + " (aucune).");
        }
        String orgId = TenantContext.getOrgId();
        apps.setMemberPolicy(orgId, policy);
        return new PolicyView(policy);
    }

    @PutMapping("/apps/{appId}")
    @PreAuthorize("hasRole('ADMIN')")
    public OAuthAppController.AppView allow(
            @PathVariable Long appId, @RequestBody AllowRequest request) {
        if (request.allowed() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "OAUTH_ALLOWED_REQUIRED: dites oui ou non.");
        }
        String orgId = TenantContext.getOrgId();
        return OAuthAppController.view(
                apps, orgId, apps.setAllowedForMembers(orgId, appId, request.allowed()));
    }
}
