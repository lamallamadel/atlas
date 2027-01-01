package com.example.backend.filter;

import com.example.backend.config.RateLimitConfig;
import com.example.backend.service.RateLimitService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limites de débit.
 *
 * <ul>
 *   <li>Portail public ({@code /api/v1/portal/**}) : par IP, avec des compteurs plus stricts pour
 *       les formulaires (contact, signalement, visite, alerte, inscription) et la réservation en
 *       ligne d'un lot.
 *   <li>Webhooks et consentement public : par IP.
 *   <li>Reste de l'API : par agence, l'agence étant lue dans le jeton déjà authentifié (claim
 *       {@code org_id}) et jamais dans l'en-tête {@code X-Org-Id}, qu'un appelant peut choisir pour
 *       épuiser le compteur d'une autre agence. Sans agence dans le jeton : par IP.
 * </ul>
 *
 * <p>L'IP est celle que Nginx transmet dans {@code X-Real-IP} ($remote_addr, corrigé par real_ip
 * pour les plages Cloudflare), sinon l'adresse de la connexion. {@code X-Forwarded-For} n'est pas
 * lu : son premier élément est fourni par le client.
 *
 * <p>Ordre : ce filtre tourne après la chaîne Spring Security (ordre -100), ce qui permet de lire
 * l'authentification. La valeur est la même qu'avant ({@code HIGHEST_PRECEDENCE - 50} débordait
 * vers {@code LOWEST_PRECEDENCE - 49}), écrite ici sans débordement.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 49)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger logger = LoggerFactory.getLogger(RateLimitFilter.class);
    private static final String ORG_ID_CLAIM = "org_id";
    private static final String PORTAL_PREFIX = "/api/v1/portal/";
    private static final String LOT_RESERVATION_PATTERN =
            "^/api/v1/portal/programmes/[^/]+/lots/[^/]+/reservations/?$";
    private static final int RETRY_AFTER_SECONDS = 60;
    private static final String VIDEO_WEBHOOK = "/api/v1/webhooks/livekit";
    private static final int VIDEO_MESSAGES_PER_MINUTE = 6000;

    private final RateLimitService rateLimitService;
    private final ObjectMapper objectMapper;
    private final RateLimitConfig rateLimitConfig;

    public RateLimitFilter(
            RateLimitService rateLimitService,
            ObjectMapper objectMapper,
            RateLimitConfig rateLimitConfig) {
        this.rateLimitService = rateLimitService;
        this.objectMapper = objectMapper;
        this.rateLimitConfig = rateLimitConfig;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        if (!rateLimitConfig.getEnabled()) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();

        if (isExemptEndpoint(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        String rateLimitType = null;

        if (path.startsWith(PORTAL_PREFIX)) {
            rateLimitType = checkPortal(request, path);
        } else if (path.equals(VIDEO_WEBHOOK)) {
            // Une seule adresse pour toutes les agences : la limite commune perdrait des entrées
            // dans la salle. Le message est de toute façon refusé sans signature.
            if (!rateLimitService.tryConsumeForPortal(
                    "livekit", getClientIpAddress(request), VIDEO_MESSAGES_PER_MINUTE, 0, 0)) {
                rateLimitType = "IP address";
            }
        } else if (path.startsWith("/api/public/mcp")) {
            // Serveur MCP : limité par membre dans PublicApiRateLimitFilter. Pas par adresse IP :
            // tous les utilisateurs de Claude arrivent par celles d'Anthropic.
        } else if (path.startsWith("/api/public/v1/")) {
            // API publique par clé : limitée par PublicApiRateLimitFilter (palier de la clé).
        } else if (path.startsWith("/api/")) {
            String orgId = authenticatedOrgId();
            if (orgId != null) {
                if (!rateLimitService.tryConsumeForMember(orgId, authenticatedUserId())) {
                    rateLimitType = "member";
                    logger.warn(
                            "Rate limit exceeded for a member. OrgId: {}, Path: {}, IP: {}",
                            orgId,
                            path,
                            getClientIpAddress(request));
                }
            } else if (isPublicEndpoint(path) || !isAuthenticated()) {
                String ipAddress = getClientIpAddress(request);
                if (!rateLimitService.tryConsumeForIp(ipAddress)) {
                    rateLimitType = "IP address";
                    logger.warn(
                            "Rate limit exceeded for public endpoint. IP: {}, Path: {}",
                            ipAddress,
                            path);
                }
            }
        }
        boolean rateLimitExceeded = rateLimitType != null;

        if (rateLimitExceeded) {
            sendRateLimitExceededResponse(response, rateLimitType);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void sendRateLimitExceededResponse(HttpServletResponse response, String rateLimitType)
            throws IOException {
        ProblemDetail problemDetail =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.TOO_MANY_REQUESTS,
                        String.format(
                                "Rate limit exceeded for %s. Please try again later.",
                                rateLimitType));
        problemDetail.setTitle("Too Many Requests");
        problemDetail.setProperty("retryAfter", RETRY_AFTER_SECONDS);
        problemDetail.setProperty("limitType", rateLimitType);

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader("Retry-After", String.valueOf(RETRY_AFTER_SECONDS));
        response.setHeader("X-RateLimit-Limit-Type", rateLimitType);
        response.setHeader("X-RateLimit-Retry-After", String.valueOf(RETRY_AFTER_SECONDS));
        response.getWriter().write(objectMapper.writeValueAsString(problemDetail));
    }

    /** Renvoie le type de limite dépassée, ou {@code null} si la requête passe. */
    private String checkPortal(HttpServletRequest request, String path) {
        String ip = getClientIpAddress(request);
        if (!rateLimitService.tryConsumeForPortal(
                "all", ip, rateLimitConfig.getPortalRequestsPerMinute(), 0, 0)) {
            return "IP address";
        }
        String method = request.getMethod();
        if ("POST".equalsIgnoreCase(method) && path.matches(LOT_RESERVATION_PATTERN)) {
            if (!rateLimitService.tryConsumeForPortal(
                    "lot-reservation",
                    ip,
                    0,
                    rateLimitConfig.getPortalLotReservationsPerHour(),
                    rateLimitConfig.getPortalLotReservationsPerDay())) {
                return "IP address";
            }
        } else if (isPortalForm(method, path)) {
            if (!rateLimitService.tryConsumeForPortal(
                    "forms",
                    ip,
                    rateLimitConfig.getPortalFormsPerMinute(),
                    rateLimitConfig.getPortalFormsPerHour(),
                    0)) {
                return "IP address";
            }
        } else if (isAssistantOpening(method, path)) {
            if (!rateLimitService.tryConsumeForPortal(
                    "assistant-open",
                    ip,
                    rateLimitConfig.getPortalFormsPerMinute(),
                    rateLimitConfig.getPortalFormsPerHour(),
                    0)) {
                return "IP address";
            }
        }
        return null;
    }

    /**
     * Ouverture de la fenêtre de l'assistant du portail : elle entame le plafond du jour d'une
     * agence (SF-33, EX-AGT-040). Même débit par IP que les formulaires, dans un compteur à part :
     * ouvrir la fenêtre ne prend rien sur les demandes de contact, et une seule adresse ne vide pas
     * le plafond d'une agence.
     */
    static boolean isAssistantOpening(String method, String path) {
        return "POST".equalsIgnoreCase(method)
                && path.equals("/api/v1/portal/assistant/conversations");
    }

    /**
     * Formulaires publics sans compte qui créent quelque chose chez une agence ou envoient un
     * message (SMS, e-mail) : demande de contact, passage de main de l'assistant du portail,
     * signalement, réservation de visite, alerte, inscription d'un propriétaire, demande
     * d'ouverture d'agence.
     */
    static boolean isPortalForm(String method, String path) {
        if (!"POST".equalsIgnoreCase(method)) {
            return false;
        }
        return path.equals("/api/v1/portal/leads")
                || path.equals("/api/v1/portal/assistant/handoff")
                || path.matches("^/api/v1/portal/annonces/[^/]+/(reports|visits)/?$")
                || path.equals("/api/v1/portal/alerts")
                || path.equals("/api/v1/portal/agency-requests")
                || path.equals("/api/v1/portal/referral/partner-applications")
                || path.startsWith("/api/v1/portal/owner/signup/");
    }

    private static String authenticatedOrgId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            String orgId = jwtAuth.getToken().getClaimAsString(ORG_ID_CLAIM);
            if (orgId != null && !orgId.isBlank()) {
                return orgId;
            }
        }
        return null;
    }

    private static String authenticatedUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null || auth.getName() == null ? "" : auth.getName();
    }

    private static boolean isAuthenticated() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null
                && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken);
    }

    private boolean isExemptEndpoint(String path) {
        return path.startsWith("/actuator/")
                || path.startsWith("/swagger-ui/")
                || path.startsWith("/swagger-ui.html")
                || path.startsWith("/api-docs/")
                || path.startsWith("/v3/api-docs/");
    }

    private boolean isPublicEndpoint(String path) {
        return path.startsWith("/api/v1/webhooks/") || path.startsWith("/api/v1/public/");
    }

    static String getClientIpAddress(HttpServletRequest request) {
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isBlank()) {
            return xRealIp.trim();
        }
        return request.getRemoteAddr();
    }
}
