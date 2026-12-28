package com.example.backend.filter;

import com.example.backend.entity.ApiKeyEntity;
import com.example.backend.service.ApiKeyService;
import com.example.backend.service.ApiUsageTrackingService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    private final ApiKeyService apiKeyService;
    private final ApiUsageTrackingService usageTrackingService;
    private final com.example.backend.oauthapps.OAuthCallerResolver callerResolver;
    private final org.springframework.beans.factory.ObjectProvider<
                    com.example.backend.publicapi.ApiKeyLimits>
            limits;

    public ApiKeyAuthenticationFilter(
            ApiKeyService apiKeyService,
            ApiUsageTrackingService usageTrackingService,
            com.example.backend.oauthapps.OAuthCallerResolver callerResolver,
            org.springframework.beans.factory.ObjectProvider<
                            com.example.backend.publicapi.ApiKeyLimits>
                    limits) {
        this.apiKeyService = apiKeyService;
        this.usageTrackingService = usageTrackingService;
        this.callerResolver = callerResolver;
        this.limits = limits;
    }

    /**
     * Limite par minute d'une application dans son agence (EX-OAU-020, D-API-03) : celle d'une clé,
     * 60 ou 600 au palier Réseau.
     */
    private int appLimit(String orgId) {
        com.example.backend.publicapi.ApiKeyLimits found = limits.getIfAvailable();
        return found == null
                ? com.example.backend.oauthapps.OAuthCaller.REQUESTS_PER_MINUTE
                : found.ceiling(orgId);
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        String requestUri = request.getRequestURI();

        if (!requestUri.startsWith("/api/public/v1")) {
            filterChain.doFilter(request, response);
            return;
        }

        // Jeton d'une application d'agence (SF-28) : validé par Keycloak avant ce filtre.
        if (org.springframework.security.core.context.SecurityContextHolder.getContext()
                        .getAuthentication()
                instanceof
                org.springframework.security.oauth2.server.resource.authentication
                                        .JwtAuthenticationToken
                                jwt) {
            java.util.Optional<String> clientId =
                    com.example.backend.oauthapps.OAuthCallerResolver.appClientId(jwt);
            if (clientId.isPresent()) {
                handleApp(request, response, filterChain, jwt, clientId.get(), requestUri);
                return;
            }
        }

        String apiKey = extractApiKey(request);

        if (apiKey == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.getWriter().write("{\"error\":\"Missing API key\"}");
            return;
        }

        ApiKeyEntity keyEntity = apiKeyService.validateApiKey(apiKey).orElse(null);

        if (keyEntity == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.getWriter().write("{\"error\":\"Invalid API key\"}");
            return;
        }

        request.setAttribute("orgId", keyEntity.getOrgId());
        request.setAttribute("apiKeyId", keyEntity.getId());
        request.setAttribute("apiTier", keyEntity.getTier());
        request.setAttribute("apiKeyName", keyEntity.getName());
        request.setAttribute(
                com.example.backend.publicapi.ApiScopeInterceptor.SCOPES_ATTRIBUTE,
                com.example.backend.publicapi.ApiScope.of(keyEntity.getScopes()));
        request.setAttribute(
                PublicApiRateLimitFilter.LIMIT_ATTRIBUTE,
                com.example.backend.publicapi.ApiKeyLimits.effective(keyEntity));

        long startTime = System.currentTimeMillis();

        filterChain.doFilter(request, response);

        long duration = System.currentTimeMillis() - startTime;
        apiKeyService.updateLastUsed(keyEntity.getId());
        usageTrackingService.trackApiUsage(
                keyEntity.getId(),
                keyEntity.getOrgId(),
                route(request, requestUri),
                response.getStatus(),
                duration);
    }

    private void handleApp(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain,
            org.springframework.security.oauth2.server.resource.authentication
                            .JwtAuthenticationToken
                    jwt,
            String clientId,
            String requestUri)
            throws IOException, ServletException {
        com.example.backend.oauthapps.OAuthCaller caller;
        try {
            caller = callerResolver.resolve(jwt, clientId);
        } catch (com.example.backend.oauthapps.OAuthCaller.Refusal refusal) {
            response.setStatus(refusal.status());
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter()
                    .write(
                            "{\"error\":\""
                                    + refusal.code()
                                    + "\",\"message\":\""
                                    + refusal.getMessage()
                                    + "\"}");
            return;
        }
        String orgId = caller.app().getOrgId();
        request.setAttribute("orgId", orgId);
        request.setAttribute("apiKeyName", caller.app().getName());
        request.setAttribute(
                com.example.backend.oauthapps.OAuthCaller.APP_ATTRIBUTE, caller.app().getId());
        request.setAttribute(
                com.example.backend.oauthapps.OAuthCaller.GRANT_ATTRIBUTE, caller.grant().getId());
        request.setAttribute(
                com.example.backend.oauthapps.OAuthCaller.SCOPES_ATTRIBUTE, caller.scopes());
        request.setAttribute(
                com.example.backend.oauthapps.OAuthCaller.AUTHOR_ATTRIBUTE, caller.signature());
        request.setAttribute(PublicApiRateLimitFilter.LIMIT_ATTRIBUTE, appLimit(orgId));

        long startTime = System.currentTimeMillis();
        filterChain.doFilter(request, response);
        usageTrackingService.trackAppUsage(
                caller.app().getId(),
                caller.grant().getSubject(),
                orgId,
                route(request, requestUri),
                response.getStatus(),
                System.currentTimeMillis() - startTime);
    }

    /**
     * Route appelée, regroupée par modèle (« GET /api/public/v1/dossiers/{id} ») : le modèle de
     * Spring quand la requête est arrivée au contrôleur, sinon les segments numériques remplacés.
     */
    static String route(HttpServletRequest request, String uri) {
        Object pattern =
                request.getAttribute(
                        org.springframework.web.servlet.HandlerMapping
                                .BEST_MATCHING_PATTERN_ATTRIBUTE);
        String path =
                pattern instanceof String p && !p.isBlank()
                        ? p
                        : (uri == null ? "" : uri.replaceAll("/\\d+(?=/|$)", "/{id}"));
        String r = request.getMethod() + " " + path;
        return r.length() > 500 ? r.substring(0, 500) : r;
    }

    private String extractApiKey(HttpServletRequest request) {
        String header = request.getHeader("X-API-Key");
        if (header != null && !header.isBlank()) {
            return header;
        }

        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7);
        }

        return null;
    }
}
