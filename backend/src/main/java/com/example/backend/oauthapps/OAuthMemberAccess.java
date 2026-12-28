package com.example.backend.oauthapps;

import com.example.backend.util.CurrentUser;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ce que les membres d'une agence peuvent autoriser (SF-28, EX-OAU-009, D-OAU-04) : la politique de
 * l'agence ({@link OAuthMemberPolicy}, « seulement les applications permises » par défaut) et les
 * applications que l'administrateur a permises. L'administrateur autorise toujours une application
 * en son nom ; les assistants MCP (SF-29) ne passent pas par ce choix.
 */
@Component
public class OAuthMemberAccess {

    private final OAuthOrgPolicyRepository policies;
    private final OAuthAllowedAppRepository allowed;

    public OAuthMemberAccess(OAuthOrgPolicyRepository policies, OAuthAllowedAppRepository allowed) {
        this.policies = policies;
        this.allowed = allowed;
    }

    @Transactional(readOnly = true)
    public OAuthMemberPolicy policy(String orgId) {
        return policies.findByOrgId(orgId)
                .map(OAuthOrgPolicy::getMemberPolicy)
                .orElse(OAuthMemberPolicy.ALLOWED_ONLY);
    }

    @Transactional
    public void setPolicy(String orgId, OAuthMemberPolicy policy) {
        OAuthOrgPolicy row =
                policies.findByOrgId(orgId)
                        .orElseGet(
                                () -> {
                                    OAuthOrgPolicy created = new OAuthOrgPolicy();
                                    created.setOrgId(orgId);
                                    return created;
                                });
        row.setMemberPolicy(policy);
        policies.save(row);
    }

    /** L'administrateur a permis l'application à ses membres (quelle que soit la politique). */
    @Transactional(readOnly = true)
    public boolean isAllowed(String orgId, Long appId) {
        return appId != null && allowed.existsByOrgIdAndAppId(orgId, appId);
    }

    @Transactional
    public void setAllowed(String orgId, Long appId, boolean allow) {
        var current = allowed.findByOrgIdAndAppId(orgId, appId);
        if (allow && current.isEmpty()) {
            OAuthAllowedApp row = new OAuthAllowedApp();
            row.setOrgId(orgId);
            row.setAppId(appId);
            row.setAllowedBy(CurrentUser.id().orElse(null));
            row.setAllowedAt(LocalDateTime.now());
            allowed.save(row);
        } else if (!allow) {
            current.ifPresent(allowed::delete);
        }
    }

    /** Un membre (non administrateur) peut se servir de l'application en son nom. */
    @Transactional(readOnly = true)
    public boolean membersMayUse(OAuthApp app) {
        if (app.getKind() != OAuthAppKind.SERVER) {
            return true;
        }
        return policy(app.getOrgId()) == OAuthMemberPolicy.ALLOWED_ONLY
                && isAllowed(app.getOrgId(), app.getId());
    }
}
