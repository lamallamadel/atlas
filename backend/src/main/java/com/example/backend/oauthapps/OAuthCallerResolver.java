package com.example.backend.oauthapps;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reconnaît un jeton Keycloak délivré à une application d'agence et en tire ses droits (SF-28, lot
 * 4.2) : l'application doit être active, le membre de l'agence de l'application et membre d'agence
 * (pas comptable seul), l'autorisation non retirée ; les portées sont celles du jeton, de
 * l'application et de l'autorisation à la fois.
 */
@Component
public class OAuthCallerResolver {

    /** Préfixe des identifiants client créés par Atlas ({@link OAuthAppService}). */
    static final String CLIENT_PREFIX = "atlas-app-";

    private static final String SERVICE_ACCOUNT_PREFIX = "service-account-";
    private static final Duration TOUCH_EVERY = Duration.ofMinutes(1);

    private final OAuthAppRepository apps;
    private final OAuthGrantRepository grants;
    private final OAuthMemberAccess memberAccess;
    private final OAuthAppRequests requests;
    private final OAuthClientDirectory directory;

    public OAuthCallerResolver(
            OAuthAppRepository apps,
            OAuthGrantRepository grants,
            OAuthMemberAccess memberAccess,
            OAuthAppRequests requests,
            OAuthClientDirectory directory) {
        this.apps = apps;
        this.grants = grants;
        this.memberAccess = memberAccess;
        this.requests = requests;
        this.directory = directory;
    }

    /** Le client du jeton, s'il est une application d'Atlas ; sinon vide. */
    public static Optional<String> appClientId(JwtAuthenticationToken auth) {
        String azp = auth.getToken().getClaimAsString("azp");
        return azp != null && azp.startsWith(CLIENT_PREFIX) ? Optional.of(azp) : Optional.empty();
    }

    /** Le client du jeton, s'il est un assistant connecté (SF-29) ; sinon vide. */
    public static Optional<String> assistantClientId(JwtAuthenticationToken auth) {
        String azp = auth.getToken().getClaimAsString("azp");
        return azp != null && azp.startsWith(OAuthAppService.MCP_CLIENT_PREFIX)
                ? Optional.of(azp)
                : Optional.empty();
    }

    @Transactional(noRollbackFor = OAuthCaller.Refusal.class)
    public OAuthCaller resolve(JwtAuthenticationToken auth, String clientId) {
        return resolve(auth, clientId, OAuthAppKind.SERVER);
    }

    /** Un refus n'annule rien : la demande transmise aux administrateurs part quand même. */
    @Transactional(noRollbackFor = OAuthCaller.Refusal.class)
    public OAuthCaller resolve(JwtAuthenticationToken auth, String clientId, OAuthAppKind kind) {
        Jwt jwt = auth.getToken();
        OAuthApp app =
                apps.findByClientId(clientId)
                        .filter(a -> a.getKind() == kind)
                        .filter(a -> a.getStatus() == OAuthAppStatus.ACTIVE)
                        .orElseThrow(
                                () ->
                                        new OAuthCaller.Refusal(
                                                401,
                                                "OAUTH_APP_INACTIVE",
                                                "Cette application a été supprimée par"
                                                        + " l'agence."));
        if (!app.getOrgId().equals(jwt.getClaimAsString("app_org_id"))) {
            throw new OAuthCaller.Refusal(
                    401, "OAUTH_TOKEN_INVALID", "Ce jeton ne correspond pas à l'application.");
        }
        String username = jwt.getClaimAsString("preferred_username");
        boolean forAgency = username != null && username.startsWith(SERVICE_ACCOUNT_PREFIX);
        if (forAgency && kind == OAuthAppKind.MCP) {
            throw new OAuthCaller.Refusal(
                    401, "OAUTH_TOKEN_INVALID", "Un assistant agit toujours au nom d'un membre.");
        }
        String subject = forAgency ? null : jwt.getSubject();
        if (!forAgency) {
            if (!app.getOrgId().equals(jwt.getClaimAsString("org_id"))) {
                throw new OAuthCaller.Refusal(
                        403,
                        "OAUTH_APP_OTHER_AGENCY",
                        "Cette application est réservée aux membres de son agence.");
            }
            if (!agencyMember(auth)) {
                throw new OAuthCaller.Refusal(
                        403,
                        "OAUTH_ROLE_REFUSED",
                        "Votre rôle ne donne pas accès à ces données par une application.");
            }
            if (kind == OAuthAppKind.SERVER && !hasRole(auth, "ROLE_ADMIN")) {
                checkAllowedForMembers(app, subject, jwt);
            }
        }

        Set<OAuthScope> granted =
                new LinkedHashSet<>(OAuthScope.parse(jwt.getClaimAsString("scope")));
        granted.retainAll(app.scopeSet());
        OAuthGrant grant = grant(app, subject, granted, jwt);
        if (kind == OAuthAppKind.MCP && !grant.scopeSet().containsAll(granted)) {
            // Le membre a accordé davantage depuis : Keycloak ne met dans le jeton que l'accordé.
            Set<OAuthScope> wider = new LinkedHashSet<>(grant.scopeSet());
            wider.addAll(granted);
            grant.setScopeSet(wider);
        }

        Set<OAuthScope> effective = new LinkedHashSet<>(granted);
        effective.retainAll(grant.scopeSet());
        LocalDateTime now = LocalDateTime.now();
        if (grant.getLastUsedAt() == null
                || grant.getLastUsedAt().isBefore(now.minus(TOUCH_EVERY))) {
            grant.setLastUsedAt(now);
        }
        return new OAuthCaller(app, grants.save(grant), effective, signature(app, jwt, forAgency));
    }

    /**
     * L'accord en cours ; le premier appel après le consentement le crée. Un accord retiré reste
     * retiré : seul un jeton émis après le retrait (donc après un nouveau consentement) en ouvre un
     * nouveau.
     */
    private OAuthGrant grant(OAuthApp app, String subject, Set<OAuthScope> scopes, Jwt jwt) {
        Optional<OAuthGrant> last =
                subject == null
                        ? grants.findFirstByAppIdAndSubjectIsNullOrderByIdDesc(app.getId())
                        : grants.findFirstByAppIdAndSubjectOrderByIdDesc(app.getId(), subject);
        if (last.isPresent() && last.get().isActive()) {
            return last.get();
        }
        if (last.isPresent() && subject == null) {
            // Mode serveur à serveur retiré : seul l'administrateur le rouvre (allowAgency).
            throw new OAuthCaller.Refusal(
                    401,
                    "OAUTH_GRANT_REVOKED",
                    "L'accès de cette application pour l'agence a été retiré.");
        }
        if (last.isPresent()) {
            LocalDateTime issued =
                    jwt.getIssuedAt() == null
                            ? null
                            : LocalDateTime.ofInstant(jwt.getIssuedAt(), ZoneId.systemDefault());
            if (issued == null || !issued.isAfter(last.get().getRevokedAt())) {
                throw new OAuthCaller.Refusal(
                        401,
                        "OAUTH_GRANT_REVOKED",
                        "L'accès de cette application a été retiré : autorisez-la de nouveau.");
            }
        }
        OAuthGrant grant = new OAuthGrant();
        grant.setOrgId(app.getOrgId());
        grant.setAppId(app.getId());
        grant.setSubject(subject);
        grant.setScopeSet(scopes);
        grant.setGrantedAt(LocalDateTime.now());
        return grant;
    }

    /**
     * EX-OAU-009 : un membre n'utilise que les applications que l'administrateur lui permet. Un
     * premier accord n'est pas enregistré (Keycloak l'oublie aussi, il sera redemandé) et les
     * administrateurs reçoivent la demande ; un accord déjà donné est seulement suspendu.
     */
    private void checkAllowedForMembers(OAuthApp app, String subject, Jwt jwt) {
        if (memberAccess.membersMayUse(app)) {
            return;
        }
        boolean none = memberAccess.policy(app.getOrgId()) == OAuthMemberPolicy.NONE;
        boolean known =
                grants.findFirstByAppIdAndSubjectOrderByIdDesc(app.getId(), subject)
                        .filter(OAuthGrant::isActive)
                        .isPresent();
        if (known) {
            throw new OAuthCaller.Refusal(
                    403,
                    "OAUTH_APP_NOT_ALLOWED",
                    none
                            ? "Votre agence ne permet plus aux membres d'utiliser des applications."
                            : "Votre administrateur ne permet plus cette application aux membres.");
        }
        directory.revokeMember(app.getClientId(), subject);
        if (none) {
            throw new OAuthCaller.Refusal(
                    403,
                    "OAUTH_APP_NOT_ALLOWED",
                    "Votre agence ne permet pas aux membres d'autoriser des applications.");
        }
        String name = jwt.getClaimAsString("name");
        requests.requested(
                app, subject, name == null ? jwt.getClaimAsString("preferred_username") : name);
        throw new OAuthCaller.Refusal(
                403,
                "OAUTH_APP_NOT_ALLOWED",
                "Votre administrateur n'a pas encore permis cette application : votre demande lui a"
                        + " été transmise.");
    }

    private static boolean hasRole(JwtAuthenticationToken auth, String role) {
        return auth.getAuthorities().stream().anyMatch(a -> role.equals(a.getAuthority()));
    }

    private static boolean agencyMember(JwtAuthenticationToken auth) {
        for (GrantedAuthority authority : auth.getAuthorities()) {
            String name = authority.getAuthority();
            if ("ROLE_ADMIN".equals(name) || "ROLE_PRO".equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Signature des écritures (EX-OAU-013), 255 caractères au plus. */
    static String signature(OAuthApp app, Jwt jwt, boolean forAgency) {
        String text;
        if (forAgency) {
            text = "Application « " + app.getName() + " »";
        } else {
            String member = jwt.getClaimAsString("name");
            if (member == null || member.isBlank()) {
                member = jwt.getClaimAsString("preferred_username");
            }
            if (member == null || member.isBlank()) {
                member = "Un membre";
            }
            text = member.trim() + " via « " + app.getName() + " »";
        }
        return text.length() > 255 ? text.substring(0, 255) : text;
    }
}
