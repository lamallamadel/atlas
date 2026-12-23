package com.example.backend.mcp;

import com.example.backend.filter.PublicApiRateLimitFilter;
import com.example.backend.oauthapps.OAuthAppKind;
import com.example.backend.oauthapps.OAuthCaller;
import com.example.backend.oauthapps.OAuthCallerResolver;
import com.example.backend.service.ApiUsageTrackingService;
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
 * Entrée du serveur MCP des agences (SF-29, R-MCP-02) : seul passe un jeton délivré à un assistant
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
        return !McpAddresses.PATH.equals(request.getRequestURI());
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
        // Remplace un éventuel X-Org-Id ; effacé par TenantFilter à la fin de l'appel.
        TenantContext.setOrgId(orgId);
        request.setAttribute("orgId", orgId);
        request.setAttribute("apiKeyName", caller.app().getName());
        request.setAttribute(OAuthCaller.APP_ATTRIBUTE, caller.app().getId());
        request.setAttribute(OAuthCaller.GRANT_ATTRIBUTE, caller.grant().getId());
        request.setAttribute(OAuthCaller.SCOPES_ATTRIBUTE, caller.scopes());
        request.setAttribute(OAuthCaller.AUTHOR_ATTRIBUTE, caller.signature());
        request.setAttribute(
                PublicApiRateLimitFilter.LIMIT_ATTRIBUTE, OAuthCaller.REQUESTS_PER_MINUTE);

        long start = System.currentTimeMillis();
        chain.doFilter(request, response);
        usage.getObject()
                .trackAppUsage(
                        caller.app().getId(),
                        orgId,
                        "POST " + McpAddresses.PATH,
                        response.getStatus(),
                        System.currentTimeMillis() - start);
    }
}
