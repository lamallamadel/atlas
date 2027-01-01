package com.example.backend.billing;

import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Lecture seule des agences sans abonnement payé (après l'essai et le délai de grâce) : toute
 * écriture de l'espace Pro reçoit 402. Restent ouverts : le règlement lui-même, le profil, le
 * portail public (les demandes des clients continuent d'arriver), les préférences personnelles, les
 * webhooks et l'espace propriétaire. Les lectures ne sont jamais bloquées.
 */
@Component
public class SubscriptionGuard implements HandlerInterceptor {

    static final Set<String> WRITES = Set.of("POST", "PUT", "PATCH", "DELETE");

    static final List<String> OPEN_PREFIXES =
            List.of(
                    "/api/v1/billing",
                    "/api/v1/admin/",
                    "/api/v1/portal/",
                    "/api/v1/webhooks/",
                    "/api/v1/owner/",
                    "/api/v1/public/",
                    "/api/v1/auth/",
                    "/api/v1/me",
                    "/api/v1/user-preferences",
                    "/api/user-preferences/",
                    "/api/v1/user/preferences",
                    "/api/v1/notifications",
                    // Lectures faites en POST : question à l'assistant (qui ne fait que lire ou
                    // proposer), lien vers un tableau de bord ; une agence en lecture seule les
                    // garde. Confirmer une carte de l'assistant écrit : voir WRITING_EXCEPTIONS.
                    "/api/v1/assistant",
                    "/api/v1/analytics/metabase/",
                    // Serveur MCP : lectures en POST ; chaque outil qui écrit vérifie lui-même
                    // l'abonnement et rend la raison à l'assistant (D-MCP-10).
                    "/api/public/mcp",
                    // Couper l'accès d'un assistant à ses données doit toujours être possible.
                    "/api/v1/integrations/mcp/grants");

    /** Sous un préfixe ouvert, mais écrit : les actions confirmées de l'assistant. */
    private static final List<String> WRITING_EXCEPTIONS = List.of("/api/v1/assistant/actions/");

    private final ObjectProvider<SubscriptionService> subscriptions;

    public SubscriptionGuard(ObjectProvider<SubscriptionService> subscriptions) {
        this.subscriptions = subscriptions;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!applies(request.getMethod(), request.getRequestURI())) {
            return true;
        }
        if (CurrentUser.hasAnyRole("SUPER_ADMIN", "OWNER")) {
            return true;
        }
        String orgId = TenantContext.getOrgId();
        SubscriptionService service = subscriptions.getIfAvailable();
        if (orgId == null || orgId.isBlank() || service == null) {
            return true;
        }
        service.requireWritable(orgId);
        return true;
    }

    static boolean applies(String method, String path) {
        if (method == null
                || path == null
                || !WRITES.contains(method)
                || !path.startsWith("/api/")) {
            return false;
        }
        // Couper un assistant pour toute l'agence ; le connecter reste une écriture.
        if ("DELETE".equals(method) && path.startsWith("/api/v1/integrations/mcp/")) {
            return false;
        }
        // Couper l'IA de l'agence ; l'allumer reste une écriture.
        if ("DELETE".equals(method)
                && path.startsWith("/api/v1/integrations/llm/agency/settings")) {
            return false;
        }
        // Essai d'un agent IA : une lecture faite en POST, qui n'écrit rien (SF-33, EX-AGT-020).
        // Allumer et régler un agent IA, sous le même préfixe, restent des écritures.
        if ("POST".equals(method)
                && path.startsWith("/api/v1/agents/")
                && path.endsWith("/preview")) {
            return false;
        }
        if (WRITING_EXCEPTIONS.stream().anyMatch(path::startsWith)) {
            return true;
        }
        return OPEN_PREFIXES.stream().noneMatch(open -> under(path, open));
    }

    /** Segments entiers : « /api/v1/me » n'ouvre pas « /api/v1/meetings ». */
    private static boolean under(String path, String open) {
        return path.startsWith(open)
                && (open.endsWith("/")
                        || path.length() == open.length()
                        || path.charAt(open.length()) == '/');
    }
}
