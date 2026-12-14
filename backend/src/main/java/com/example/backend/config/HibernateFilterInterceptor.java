package com.example.backend.config;

import com.example.backend.security.AccessPolicy;
import com.example.backend.security.AgencyRole;
import com.example.backend.security.DossierScope;
import com.example.backend.service.TeamSettingsService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.hibernate.Filter;
import org.hibernate.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Active le filtre Hibernate {@code orgIdFilter} sur la session de la requête.
 *
 * <p>Doit passer APRÈS l'intercepteur « open-in-view », qui ouvre la session de la requête : activé
 * avant, le filtre tombait sur une session jetable et aucune liste n'était filtrée par agence. Sans
 * organisation (webhooks, page publique de consentement), on n'active rien : ces routes retrouvent
 * l'agence elles-mêmes.
 *
 * <p>Le portail public ({@code /api/v1/portal/}) cherche dans toutes les agences : pas de filtre.
 *
 * <p>Avec une clé d'API ({@code /api/public/v1}), l'agence est celle de la clé, jamais l'en-tête
 * {@code X-Org-Id} : un en-tête différent est refusé (403).
 *
 * <p>Avec un jeton JWT, l'en-tête doit correspondre à son {@code org_id} (403 sinon), sauf pour un
 * SUPER_ADMIN. Un jeton sans {@code org_id} (compte Keycloak créé sans agence) est refusé (403) :
 * sinon il pourrait lire n'importe quelle agence en changeant l'en-tête.
 */
@Component
public class HibernateFilterInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(HibernateFilterInterceptor.class);

    /** Jeton sans claim {@code org_id} : compte Keycloak sans attribut {@code orgId}. */
    static final String CODE_ORG_CLAIM_MISSING = "ORG_CLAIM_MISSING";

    /** L'en-tête {@code X-Org-Id} ne correspond pas à l'agence du jeton. */
    static final String CODE_ORG_MISMATCH = "ORG_MISMATCH";

    /** Attribut posé par {@code ApiKeyAuthenticationFilter} : l'agence de la clé d'API. */
    static final String API_KEY_ORG_ATTRIBUTE = "orgId";

    private static final String PORTAL_PREFIX = "/api/v1/portal/";
    private static final String ORG_ID_CLAIM = "org_id";
    private static final String SUPER_ADMIN_AUTHORITY = "ROLE_SUPER_ADMIN";

    // Absent dans les tests en tranche web (@WebMvcTest) : l'intercepteur ne fait alors rien.
    private final ObjectProvider<EntityManager> entityManagerProvider;

    private final ObjectProvider<TeamSettingsService> teamSettingsProvider;

    public HibernateFilterInterceptor(
            ObjectProvider<EntityManager> entityManagerProvider,
            ObjectProvider<TeamSettingsService> teamSettingsProvider) {
        this.entityManagerProvider = entityManagerProvider;
        this.teamSettingsProvider = teamSettingsProvider;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        DossierScope.clear();
        String path = request.getRequestURI();
        if (!path.startsWith("/api/") || path.startsWith(PORTAL_PREFIX)) {
            return true; // pas de filtre sur /ping, ni sur le portail public inter-agences
        }

        String orgId = TenantContext.getOrgId();

        Object keyOrg = request.getAttribute(API_KEY_ORG_ATTRIBUTE);
        if (keyOrg instanceof String apiKeyOrgId && !apiKeyOrgId.isBlank()) {
            if (orgId != null && !orgId.isBlank() && !orgId.equals(apiKeyOrgId)) {
                response.sendError(
                        HttpServletResponse.SC_FORBIDDEN,
                        "X-Org-Id does not match the API key organization");
                return false;
            }
            orgId = apiKeyOrgId;
            TenantContext.setOrgId(orgId);
        } else if (orgId != null && !orgId.isBlank()) {
            Refusal refusal = tokenRefusal(orgId);
            if (refusal != null) {
                log.warn(
                        "Accès refusé ({}) pour le compte {} sur {} : {}",
                        refusal.code(),
                        CurrentUser.id().orElse("?"),
                        path,
                        refusal.detail());
                writeRefusal(response, refusal);
                return false;
            }
        }

        if (orgId == null || orgId.isBlank()) {
            return true;
        }

        EntityManager entityManager = entityManagerProvider.getIfAvailable();
        if (entityManager == null) {
            return true;
        }
        Session session = entityManager.unwrap(Session.class);
        Filter filter = session.enableFilter("orgIdFilter");
        filter.setParameter("orgId", orgId);

        enableDossierScope(session, orgId);
        return true;
    }

    /**
     * Périmètre « mes dossiers » : un agent (pas un manager ni un admin) d'une agence qui l'a
     * activé ne voit que ses dossiers et ceux à attribuer. Voir {@link DossierScope}.
     */
    private void enableDossierScope(Session session, String orgId) {
        if (AccessPolicy.currentRole() != AgencyRole.AGENT) {
            return;
        }
        String userId = CurrentUser.id().orElse(null);
        TeamSettingsService teamSettings = teamSettingsProvider.getIfAvailable();
        if (userId == null || teamSettings == null || !teamSettings.restrictAgents(orgId)) {
            return;
        }
        session.enableFilter(DossierScope.FILTER).setParameter(DossierScope.PARAM, userId);
        DossierScope.enter(userId);
    }

    /** Motif d'un refus : code lisible par l'interface et explication. */
    record Refusal(String code, String detail) {}

    /**
     * Le jeton doit porter l'agence de l'en-tête ({@code org_id}). Un SUPER_ADMIN agit sur
     * plusieurs agences et n'est pas contrôlé. Renvoie le motif du refus, ou {@code null}.
     */
    static Refusal tokenRefusal(String headerOrgId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwtAuth)) {
            return null;
        }
        boolean superAdmin =
                auth.getAuthorities().stream()
                        .anyMatch(a -> SUPER_ADMIN_AUTHORITY.equals(a.getAuthority()));
        if (superAdmin) {
            return null;
        }
        String tokenOrgId = jwtAuth.getToken().getClaimAsString(ORG_ID_CLAIM);
        if (tokenOrgId == null || tokenOrgId.isBlank()) {
            return new Refusal(
                    CODE_ORG_CLAIM_MISSING,
                    "Votre compte n'est rattaché à aucune agence : le jeton ne contient pas"
                            + " org_id (attribut orgId du compte Keycloak).");
        }
        if (!tokenOrgId.equals(headerOrgId)) {
            return new Refusal(
                    CODE_ORG_MISMATCH,
                    "L'agence demandée (X-Org-Id) n'est pas celle de votre compte.");
        }
        return null;
    }

    /** Réponse 403 au format problem+json, avec un code que l'interface sait expliquer. */
    private static void writeRefusal(HttpServletResponse response, Refusal refusal)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter()
                .write(
                        "{\"type\":\"about:blank\",\"title\":\"Forbidden\",\"status\":403,"
                                + "\"code\":\""
                                + refusal.code()
                                + "\",\"detail\":\""
                                + refusal.detail().replace("\"", "\\\"")
                                + "\"}");
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception ex) {
        DossierScope.clear();
        try {
            EntityManager entityManager = entityManagerProvider.getIfAvailable();
            if (entityManager == null) {
                return;
            }
            Session session = entityManager.unwrap(Session.class);
            session.disableFilter("orgIdFilter");
            session.disableFilter(DossierScope.FILTER);
        } catch (Exception ignore) {
        }
    }
}
