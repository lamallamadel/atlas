package com.example.backend.platform;

import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Un {@code SUPER_ADMIN} échappe au contrôle de {@code X-Org-Id} ({@code
 * HibernateFilterInterceptor}) : sans ce garde, changer l'en-tête suffirait pour entrer dans une
 * agence. Hors de sa propre organisation, il lui faut un accès support ouvert (R-PLT-17), et il ne
 * peut que lire (R-PLT-19).
 *
 * <p>Les routes {@code /api/v1/admin/**} agissent sur l'organisation de leur adresse ou de leur
 * corps, pas de l'en-tête : elles passent, sauf les réglages d'agence, rangés là par leur histoire.
 */
@Component
public class SupportAccessGuard implements HandlerInterceptor {

    private static final String AGENCY_SETTINGS = "/api/v1/admin/organization/settings";
    private static final List<String> OPEN_PREFIXES =
            List.of(
                    "/api/v1/admin/",
                    "/api/v1/system/config",
                    "/api/v1/portal/",
                    "/api/v1/webhooks/",
                    "/api/v1/public/",
                    "/api/v1/auth/");

    private final ObjectProvider<SupportAccessService> access;
    private final String platformOrgId;

    public SupportAccessGuard(
            ObjectProvider<SupportAccessService> access,
            @Value("${atlas.portal.platform-org-id:ORG-001}") String platformOrgId) {
        this.access = access;
        this.platformOrgId = platformOrgId;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        String orgId = TenantContext.getOrgId();
        if (orgId == null
                || !appliesTo(request.getRequestURI())
                || !CurrentUser.hasAnyRole("SUPER_ADMIN")
                || orgId.equals(ownOrganization())) {
            return true;
        }
        SupportAccessService service = access.getIfAvailable();
        if (service == null) {
            return true; // tests en tranche web, sans base
        }
        if (!service.isOpen(orgId)) {
            PlatformRefusal.write(
                    response,
                    "SUPPORT_ACCESS_REQUIRED",
                    "Ouvrez un accès support, avec un motif, pour consulter cette agence.");
            return false;
        }
        if (!isRead(request.getMethod())) {
            PlatformRefusal.write(
                    response,
                    "SUPPORT_READ_ONLY",
                    "L'accès support est en lecture seule : rien n'a été modifié.");
            return false;
        }
        return true;
    }

    private static boolean appliesTo(String path) {
        return path.startsWith("/api/")
                && (path.startsWith(AGENCY_SETTINGS)
                        || OPEN_PREFIXES.stream().noneMatch(path::startsWith));
    }

    private static boolean isRead(String method) {
        return "GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method);
    }

    /** Organisation du jeton, à défaut celle de la plateforme. */
    private String ownOrganization() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String claim =
                auth instanceof JwtAuthenticationToken jwt
                        ? jwt.getToken().getClaimAsString("org_id")
                        : null;
        return claim == null || claim.isBlank() ? platformOrgId : claim;
    }
}
