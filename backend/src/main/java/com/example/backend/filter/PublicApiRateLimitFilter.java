package com.example.backend.filter;

import com.example.backend.publicapi.ApiKeyLimitAlerts;
import com.example.backend.publicapi.ApiKeyLimits;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.Refill;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limite de débit de l'API publique, clé par clé (SF-20, EX-API-014) : chaque réponse porte
 * {@code X-RateLimit-Limit} et {@code X-RateLimit-Remaining}, un 429 porte {@code Retry-After} (en
 * secondes, jusqu'au retour d'un jeton).
 */
@Component
public class PublicApiRateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(PublicApiRateLimitFilter.class);

    /** Attribut posé par {@link ApiKeyAuthenticationFilter} : limite par minute de la clé. */
    public static final String LIMIT_ATTRIBUTE = "apiRequestsPerMinute";

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final ObjectProvider<ApiKeyLimitAlerts> alerts;

    @Autowired
    public PublicApiRateLimitFilter(ObjectProvider<ApiKeyLimitAlerts> alerts) {
        this.alerts = alerts;
    }

    /** Sans avis aux administrateurs (tests en tranche web). */
    public PublicApiRateLimitFilter() {
        this.alerts = null;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        String requestUri = request.getRequestURI();

        boolean mcp = requestUri.equals("/api/public/mcp");
        if (!mcp && !requestUri.startsWith("/api/public/v1")) {
            filterChain.doFilter(request, response);
            return;
        }

        Long apiKeyId = (Long) request.getAttribute("apiKeyId");
        Integer limit = (Integer) request.getAttribute(LIMIT_ATTRIBUTE);
        // Application (SF-28) : un seau par application et par agence.
        Object appId =
                request.getAttribute(com.example.backend.oauthapps.OAuthCaller.APP_ATTRIBUTE);
        String owner = null;
        if (apiKeyId != null) {
            owner = "api_key_" + apiKeyId;
        } else if (mcp && appId != null) {
            // Une seule connexion sert toute l'agence : un seau par accord, donc par membre.
            owner =
                    "mcp_grant_"
                            + request.getAttribute(
                                    com.example.backend.oauthapps.OAuthCaller.GRANT_ATTRIBUTE);
        } else if (appId != null) {
            owner = "oauth_app_" + appId + "_" + request.getAttribute("orgId");
        }

        if (owner == null || limit == null) {
            filterChain.doFilter(request, response);
            return;
        }

        // La limite fait partie de la clé du seau : une limite changée repart d'un seau neuf.
        Bucket bucket = buckets.computeIfAbsent(owner + "_" + limit, k -> bucket(limit));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

        response.setHeader("X-RateLimit-Limit", String.valueOf(limit));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(probe.getRemainingTokens()));

        if (!probe.isConsumed()) {
            long seconds =
                    Math.max(1, (probe.getNanosToWaitForRefill() + 999_999_999L) / 1_000_000_000L);
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(seconds));
            response.setContentType("application/json");
            response.getWriter()
                    .write(
                            "{\"error\":\"RATE_LIMITED\",\"message\":\"Limite de "
                                    + limit
                                    + " requêtes par minute atteinte pour cette clé ou"
                                    + " application.\"}");
            return;
        }

        if (apiKeyId != null
                && ApiKeyLimitAlerts.crossesWarning(probe.getRemainingTokens(), limit)) {
            warn(request, apiKeyId, limit);
        }
        filterChain.doFilter(request, response);
    }

    private void warn(HttpServletRequest request, Long apiKeyId, int limit) {
        ApiKeyLimitAlerts sender = alerts == null ? null : alerts.getIfAvailable();
        Object orgId = request.getAttribute("orgId");
        if (sender == null || !(orgId instanceof String org)) {
            return;
        }
        try {
            Object name = request.getAttribute("apiKeyName");
            sender.warn(org, apiKeyId, name == null ? "sans nom" : name.toString(), limit);
        } catch (RuntimeException e) {
            // Un avis qui échoue ne doit pas faire échouer l'appel du client.
            log.warn("Avis de limite de la clé {} non envoyé : {}", apiKeyId, e.getMessage());
        }
    }

    private static Bucket bucket(int requestsPerMinute) {
        Bandwidth limit =
                Bandwidth.classic(
                        requestsPerMinute,
                        Refill.intervally(requestsPerMinute, Duration.ofMinutes(1)));
        return Bucket.builder().addLimit(limit).build();
    }
}
