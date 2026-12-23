package com.example.backend.mcp;

import com.example.backend.filter.PublicApiRateLimitFilter;
import com.example.backend.oauthapps.OAuthAppKind;
import com.example.backend.oauthapps.OAuthCaller;
import com.example.backend.oauthapps.OAuthCallerResolver;
import com.example.backend.service.ApiUsageTrackingService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Entrée des serveurs MCP des agences et de la plateforme (SF-29, R-MCP-02). Agences : seul passe un jeton délivré à un assistant
 * connecté de l'agence et destiné à ce serveur. L'agence est celle de la connexion, jamais un
 * en-tête ; les droits sont ceux du membre, réduits aux portées accordées.
 */
@Component
public class McpAuthenticationFilter extends OncePerRequestFilter {

    private final ObjectProvider<OAuthCallerResolver> callers;
    private final ObjectProvider<ApiUsageTrackingService> usage;
    private final ObjectProvider<McpChallenge> challenges;
    private final ObjectProvider<McpAddresses> addresses;

    public McpAuthenticationFilter(
            ObjectProvider<OAuthCallerResolver> callers,
            ObjectProvider<ApiUsageTrackingService> usage,
            ObjectProvider<McpChallenge> challenges,
            ObjectProvider<McpAddresses> addresses) {
        this.callers = callers;
        this.usage = usage;
        this.challenges = challenges;
        this.addresses = addresses;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !McpAddresses.isServer(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            McpChallenge.write(response, 405, "METHOD_NOT_ALLOWED", "Seul POST est accepté.");
            return;
        }
        if (McpAddresses.isPlatform(request.getRequestURI())) {
            platform(request, response, chain);
            return;
        }
        McpChallenge challenge = challenges.getObject();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwt)) {
            challenge.unauthorized(
                    response, false, null, "Connectez l'assistant à votre compte Atlas.");
            return;
        }
        Optional<String> clientId = OAuthCallerResolver.assistantClientId(jwt);
        if (clientId.isEmpty()
                || jwt.getToken().getAudience() == null
                || !jwt.getToken()
                        .getAudience()
                        .contains(addresses.getObject().resource(false))) {
            challenge.unauthorized(
                    response, false, "TOKEN_INVALID", "Ce jeton n'est pas destiné à ce serveur.");
            return;
        }
        OAuthCaller caller;
        try {
            caller = callers.getObject().resolve(jwt, clientId.get(), OAuthAppKind.MCP);
        } catch (OAuthCaller.Refusal refusal) {
            if (refusal.status() == 401) {
                challenge.unauthorized(response, false, refusal.code(), refusal.getMessage());
            } else {
                McpChallenge.write(
                        response, refusal.status(), refusal.code(), refusal.getMessage());
            }
            return;
        }
        String orgId = caller.app().getOrgId();
        // Remplace un éventuel X-Org-Id. Effacé ici : un appel arrêté par la limite n'atteint pas
        // TenantFilter, et l'agence resterait sur le fil pour l'appel suivant.
        TenantContext.setOrgId(orgId);
        request.setAttribute("orgId", orgId);
        request.setAttribute("apiKeyName", caller.app().getName());
        request.setAttribute(OAuthCaller.APP_ATTRIBUTE, caller.app().getId());
        request.setAttribute(OAuthCaller.GRANT_ATTRIBUTE, caller.grant().getId());
        request.setAttribute(OAuthCaller.SCOPES_ATTRIBUTE, caller.scopes());
        request.setAttribute(OAuthCaller.AUTHOR_ATTRIBUTE, caller.signature());
        limitPerPerson(request, "grant_" + caller.grant().getId());

        long start = System.currentTimeMillis();
        try {
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
        usage.getObject()
                .trackAppUsage(
                        caller.app().getId(),
                        orgId,
                        "POST " + McpAddresses.PATH,
                        response.getStatus(),
                        System.currentTimeMillis() - start);
    }

    /**
     * Console Atlas : client unique, sans agence. Le rôle est celui du jeton, donc un membre retiré
     * de l'équipe perd l'accès au renouvellement suivant.
     */
    private void platform(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        McpChallenge challenge = challenges.getObject();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwt)) {
            challenge.unauthorized(
                    response, true, null, "Connectez l'assistant à votre compte Atlas.");
            return;
        }
        if (!PlatformMcpController.CLIENT_ID.equals(jwt.getToken().getClaimAsString("azp"))
                || jwt.getToken().getAudience() == null
                || !jwt.getToken().getAudience().contains(addresses.getObject().resource(true))) {
            challenge.unauthorized(
                    response, true, "TOKEN_INVALID", "Ce jeton n'est pas destiné à ce serveur.");
            return;
        }
        if (!CurrentUser.hasAnyRole("SUPER_ADMIN", "MODERATOR")) {
            McpChallenge.write(
                    response, 403, "OAUTH_ROLE_REFUSED", "Réservé à l'équipe Atlas.");
            return;
        }
        limitPerPerson(request, "platform_" + jwt.getToken().getSubject());
        chain.doFilter(request, response);
    }

    private static void limitPerPerson(HttpServletRequest request, String person) {
        request.setAttribute(PublicApiRateLimitFilter.MCP_CALLER_ATTRIBUTE, person);
        request.setAttribute(
                PublicApiRateLimitFilter.LIMIT_ATTRIBUTE, OAuthCaller.REQUESTS_PER_MINUTE);
    }
}
