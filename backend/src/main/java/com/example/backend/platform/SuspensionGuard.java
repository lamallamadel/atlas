package com.example.backend.platform;

import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Refuse (403 {@code ORG_SUSPENDED}) toute requête d'une organisation suspendue : membres d'agence,
 * propriétaires et clés de l'API publique. Passe après {@code HibernateFilterInterceptor}, qui a
 * vérifié que l'organisation est bien celle du jeton ou de la clé. Le motif n'est pas donné : il
 * est interne à l'équipe Atlas.
 *
 * <p>Restent ouverts : le portail public et les liens des clients, les webhooks, et {@code GET
 * /api/v1/me}, pour que l'écran sache qui est connecté.
 */
@Component
public class SuspensionGuard implements HandlerInterceptor {

    static final String CODE = "ORG_SUSPENDED";

    private static final List<String> OPEN_PREFIXES =
            List.of(
                    "/api/v1/portal/",
                    "/api/v1/webhooks/",
                    "/api/v1/public/",
                    "/api/v1/auth/",
                    "/api/v1/admin/");

    private final ObjectProvider<SuspendedOrganizations> suspended;

    public SuspensionGuard(ObjectProvider<SuspendedOrganizations> suspended) {
        this.suspended = suspended;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        String path = request.getRequestURI();
        if (!path.startsWith("/api/")
                || OPEN_PREFIXES.stream().anyMatch(path::startsWith)
                || ("GET".equals(request.getMethod()) && "/api/v1/me".equals(path))
                || CurrentUser.hasAnyRole("SUPER_ADMIN", "MODERATOR")) {
            return true;
        }
        SuspendedOrganizations organizations = suspended.getIfAvailable();
        if (organizations == null || !organizations.isSuspended(TenantContext.getOrgId())) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter()
                .write(
                        "{\"type\":\"about:blank\",\"title\":\"Forbidden\",\"status\":403,"
                                + "\"code\":\""
                                + CODE
                                + "\",\"detail\":\"Le compte de votre organisation est suspendu."
                                + " Contactez l'équipe Atlas.\"}");
        return false;
    }
}
