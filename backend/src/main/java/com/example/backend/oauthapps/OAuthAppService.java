package com.example.backend.oauthapps;

import com.example.backend.repository.OrganizationRepository;
import com.example.backend.util.CurrentUser;
import java.net.URI;
import java.net.URISyntaxException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/**
 * Registre des applications privées d'une agence (SF-28, phase 1, EX-OAU-001 à 004). Chaque
 * application a son client dans {@link OAuthClientDirectory} ; Atlas ne garde jamais son secret.
 */
@Service
public class OAuthAppService {

    private static final Logger log = LoggerFactory.getLogger(OAuthAppService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Applications actives d'une agence, au plus. */
    static final int MAX_APPS = 20;

    /** Préfixe des clients d'assistant ; {@code atlas-mcp-platform} est celui de la plateforme. */
    static final String MCP_CLIENT_PREFIX = "atlas-mcp-";

    /** Lecture et actions internes (D-MCP-02) ; jamais les abonnements aux événements. */
    static final Set<OAuthScope> MCP_SCOPES =
            java.util.Collections.unmodifiableSet(
                    java.util.EnumSet.complementOf(
                            java.util.EnumSet.of(OAuthScope.WEBHOOKS_MANAGE)));

    private static final java.util.regex.Pattern CHATGPT_CALLBACK =
            java.util.regex.Pattern.compile(
                    "https://chatgpt\\.com/(connector_platform_oauth_redirect"
                            + "|connector/oauth/[A-Za-z0-9_-]{1,200})");

    static final int MAX_REDIRECT_URIS = 10;

    /** Motif inscrit sur un accord retiré parce que l'application a été supprimée. */
    static final String REVOKED_APP_DELETED = "APP_DELETED";

    /**
     * Fiche d'application. {@code membersAllowed} : les membres peuvent l'autoriser (EX-OAU-009 ;
     * vide = non à la création, inchangé à la modification). {@code agencyScopes} : portées de
     * l'accès pour l'agence, sans membre (EX-OAU-011), lues à la création seulement ; vide = celles
     * du premier jeton du compte de service, liste vide = pas d'accès pour l'agence.
     */
    public record AppRequest(
            String name,
            String description,
            List<String> redirectUris,
            List<String> scopes,
            Boolean membersAllowed,
            List<String> agencyScopes) {

        public AppRequest(
                String name, String description, List<String> redirectUris, List<String> scopes) {
            this(name, description, redirectUris, scopes, null, null);
        }
    }

    public record Created(OAuthApp app, String clientSecret) {}

    private final OAuthAppRepository apps;
    private final OAuthGrantRepository grants;
    private final OAuthClientDirectory directory;
    private final OAuthMemberAccess memberAccess;
    private final OrganizationRepository organizations;

    public OAuthAppService(
            OAuthAppRepository apps,
            OAuthGrantRepository grants,
            OAuthClientDirectory directory,
            OAuthMemberAccess memberAccess,
            OrganizationRepository organizations) {
        this.apps = apps;
        this.grants = grants;
        this.directory = directory;
        this.memberAccess = memberAccess;
        this.organizations = organizations;
    }

    @Transactional(readOnly = true)
    public List<OAuthApp> list(String orgId) {
        return apps.findByOrgIdAndKindAndStatusOrderByIdAsc(
                orgId, OAuthAppKind.SERVER, OAuthAppStatus.ACTIVE);
    }

    @Transactional(readOnly = true)
    public List<OAuthApp> listMcp(String orgId) {
        return apps.findByOrgIdAndKindAndStatusOrderByIdAsc(
                orgId, OAuthAppKind.MCP, OAuthAppStatus.ACTIVE);
    }

    /**
     * Connecte un assistant à l'agence (SF-29, D-MCP-08) : un client public par assistant, dont
     * chaque membre se sert avec son propre compte. L'adresse de retour ne se choisit que pour
     * ChatGPT, qui peut en montrer une propre au connecteur.
     */
    @Transactional
    public OAuthApp createMcp(String orgId, McpAssistant assistant, String redirectUri) {
        List<String> uris = mcpRedirectUris(assistant, redirectUri);
        if (apps.existsByOrgIdAndAssistantAndStatus(orgId, assistant, OAuthAppStatus.ACTIVE)) {
            throw conflict(
                    "MCP_CONNECTION_EXISTS",
                    assistant.label() + " est déjà connecté à votre agence.");
        }
        OAuthApp app = new OAuthApp();
        app.setOrgId(orgId);
        app.setClientId(MCP_CLIENT_PREFIX + random(8));
        app.setAssistant(assistant);
        app.setName(assistant.label());
        app.setRedirectUriList(uris);
        app.setScopeSet(MCP_SCOPES);
        app = apps.save(app);
        directory.create(spec(app));
        String clientId = app.getClientId();
        afterRollback(() -> directory.delete(clientId));
        return app;
    }

    /**
     * Donne aux connexions déjà faites les portées ajoutées depuis à Atlas ; chaque membre garde
     * l'accord qu'il a donné tant qu'il n'en donne pas un nouveau. Keycloak d'abord : une connexion
     * qu'il refuse de mettre à jour est reprise au passage suivant.
     */
    @Transactional
    public int completeMcpScopes() {
        int done = 0;
        for (OAuthApp app : apps.findByKindAndStatus(OAuthAppKind.MCP, OAuthAppStatus.ACTIVE)) {
            if (app.scopeSet().containsAll(MCP_SCOPES)) {
                continue;
            }
            try {
                directory.update(spec(app, MCP_SCOPES));
            } catch (ResponseStatusException e) {
                log.warn("Portées de {} non complétées : {}", app.getClientId(), e.getReason());
                continue;
            }
            app.setScopeSet(MCP_SCOPES);
            done++;
        }
        return done;
    }

    /** Coupe l'assistant pour toute l'agence : ses jetons cessent aussitôt de valoir. */
    @Transactional
    public void deleteMcp(String orgId, Long id) {
        remove(own(orgId, id, OAuthAppKind.MCP));
    }

    private static List<String> mcpRedirectUris(McpAssistant assistant, String raw) {
        String uri = raw == null ? "" : raw.strip();
        if (assistant != McpAssistant.CHATGPT || uri.isEmpty()) {
            return assistant.redirectUris();
        }
        if (!CHATGPT_CALLBACK.matcher(uri).matches()) {
            throw invalid(
                    "MCP_REDIRECT_URI",
                    "Collez l'adresse de retour affichée par ChatGPT : elle commence par"
                            + " https://chatgpt.com/connector.");
        }
        return List.of(uri);
    }

    @Transactional(readOnly = true)
    public long activeGrants(String orgId, Long appId) {
        return grants.findByOrgIdAndAppIdAndRevokedAtIsNull(orgId, appId).size();
    }

    @Transactional
    public Created create(String orgId, AppRequest request) {
        if (apps.countByOrgIdAndKindAndStatus(orgId, OAuthAppKind.SERVER, OAuthAppStatus.ACTIVE)
                >= MAX_APPS) {
            throw conflict(
                    "OAUTH_APP_LIMIT",
                    "Votre agence a déjà " + MAX_APPS + " applications ; supprimez-en une.");
        }
        OAuthApp app = new OAuthApp();
        app.setOrgId(orgId);
        app.setClientId("atlas-app-" + random(8));
        apply(app, request);
        // Sans choix, comme avant : l'accès pour l'agence naît au premier jeton du compte de
        // service, avec les portées de l'application.
        Set<OAuthScope> forAgency =
                request.agencyScopes() == null
                        ? null
                        : agencyScopes(request.agencyScopes(), app.scopeSet(), true);
        app = apps.save(app);
        memberAccess.setAllowed(orgId, app.getId(), Boolean.TRUE.equals(request.membersAllowed()));
        if (forAgency != null && !forAgency.isEmpty()) {
            OAuthGrant agency = new OAuthGrant();
            agency.setOrgId(orgId);
            agency.setAppId(app.getId());
            agency.setScopeSet(forAgency);
            agency.setGrantedAt(LocalDateTime.now());
            grants.save(agency);
        }
        String secret = directory.create(spec(app));
        String clientId = app.getClientId();
        // Base d'abord, puis le client : si la transaction échoue ensuite, le client disparaît.
        afterRollback(() -> directory.delete(clientId));
        if (forAgency != null && forAgency.isEmpty()) {
            directory.setAgencyAccess(clientId, false);
        }
        return new Created(app, secret);
    }

    /**
     * Portées de l'accès pour l'agence (EX-OAU-011) : prises parmi celles de l'application, sans
     * {@code offline_access} (un serveur redemande un jeton avec son secret).
     */
    static Set<OAuthScope> agencyScopes(
            List<String> raw, Set<OAuthScope> ofApp, boolean emptyAllowed) {
        Set<OAuthScope> chosen = new LinkedHashSet<>();
        for (String value : raw) {
            OAuthScope scope =
                    OAuthScope.of(value == null ? "" : value.strip())
                            .orElseThrow(
                                    () ->
                                            invalid(
                                                    "OAUTH_SCOPE_UNKNOWN",
                                                    "Portée inconnue : " + value));
            if (!ofApp.contains(scope)) {
                throw invalid(
                        "OAUTH_SCOPE_NOT_IN_APP",
                        "L'accès pour l'agence ne peut pas dépasser ce que l'application demande : "
                                + scope.value());
            }
            if (scope != OAuthScope.OFFLINE_ACCESS) {
                chosen.add(scope);
            }
        }
        if (chosen.isEmpty() && !emptyAllowed) {
            throw invalid("OAUTH_SCOPE_REQUIRED", "Choisissez au moins un accès aux données.");
        }
        return chosen;
    }

    /** Les membres peuvent-ils s'en servir (politique de l'agence et application permise). */
    @Transactional(readOnly = true)
    public boolean membersMayUse(OAuthApp app) {
        return memberAccess.membersMayUse(app);
    }

    @Transactional(readOnly = true)
    public boolean isAllowedForMembers(String orgId, Long appId) {
        return memberAccess.isAllowed(orgId, appId);
    }

    /**
     * Permet ou non l'application aux membres (EX-OAU-009). Les accords déjà donnés restent : leurs
     * jetons sont refusés tant que l'application n'est plus permise, et valent de nouveau dès
     * qu'elle l'est.
     */
    @Transactional
    public OAuthApp setAllowedForMembers(String orgId, Long id, boolean allow) {
        OAuthApp app = own(orgId, id);
        memberAccess.setAllowed(orgId, id, allow);
        directory.update(spec(app));
        return app;
    }

    /**
     * Politique de l'agence pour ses membres (EX-OAU-009) ; l'écran d'accord de chaque application
     * la suit.
     */
    @Transactional
    public void setMemberPolicy(String orgId, OAuthMemberPolicy policy) {
        memberAccess.setPolicy(orgId, policy);
        for (OAuthApp app : list(orgId)) {
            directory.update(spec(app));
        }
    }

    @Transactional
    public OAuthApp update(String orgId, Long id, AppRequest request) {
        OAuthApp app = own(orgId, id);
        apply(app, request);
        if (request.membersAllowed() != null) {
            memberAccess.setAllowed(orgId, id, request.membersAllowed());
        }
        Set<OAuthScope> allowed = app.scopeSet();
        for (OAuthGrant grant : grants.findByOrgIdAndAppIdAndRevokedAtIsNull(orgId, id)) {
            Set<OAuthScope> kept = new LinkedHashSet<>(grant.scopeSet());
            kept.retainAll(allowed);
            grant.setScopeSet(kept);
        }
        directory.update(spec(app));
        return app;
    }

    /**
     * Nouveau secret (EX-OAU-003). Par défaut l'ancien vaut encore 24 h, le temps de le remplacer
     * dans l'application ; {@code keepPrevious} faux le coupe aussitôt (secret divulgué).
     */
    @Transactional
    public Created rotateSecret(String orgId, Long id, boolean keepPrevious) {
        OAuthApp app = own(orgId, id);
        java.time.Duration grace =
                keepPrevious ? OAuthClientDirectory.PREVIOUS_SECRET_GRACE : java.time.Duration.ZERO;
        String secret = directory.rotateSecret(app.getClientId(), grace);
        LocalDateTime now = LocalDateTime.now();
        app.setSecretRotatedAt(now);
        app.setPreviousSecretUntil(keepPrevious ? now.plus(grace) : null);
        return new Created(app, secret);
    }

    @Transactional
    public Created rotateSecret(String orgId, Long id) {
        return rotateSecret(orgId, id, true);
    }

    /** L'ancien secret cesse aussitôt de valoir. */
    @Transactional
    public OAuthApp endPreviousSecret(String orgId, Long id) {
        OAuthApp app = own(orgId, id);
        directory.endPreviousSecret(app.getClientId());
        app.setPreviousSecretUntil(null);
        return app;
    }

    @Transactional
    public void delete(String orgId, Long id) {
        remove(own(orgId, id));
    }

    private void remove(OAuthApp app) {
        app.setStatus(OAuthAppStatus.DELETED);
        LocalDateTime now = LocalDateTime.now();
        String by = CurrentUser.id().orElse(null);
        for (OAuthGrant grant :
                grants.findByOrgIdAndAppIdAndRevokedAtIsNull(app.getOrgId(), app.getId())) {
            grant.revoke(now, by, REVOKED_APP_DELETED);
        }
        String clientId = app.getClientId();
        afterCommit(() -> directory.delete(clientId));
    }

    private OAuthApp own(String orgId, Long id) {
        return own(orgId, id, OAuthAppKind.SERVER);
    }

    private OAuthApp own(String orgId, Long id, OAuthAppKind kind) {
        return apps.findByIdAndOrgId(id, orgId)
                .filter(a -> a.getKind() == kind)
                .filter(a -> a.getStatus() == OAuthAppStatus.ACTIVE)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Application introuvable"));
    }

    private static void apply(OAuthApp app, AppRequest request) {
        String name = request.name() == null ? "" : request.name().strip();
        if (name.isEmpty() || name.length() > 100) {
            throw invalid("OAUTH_APP_NAME", "Donnez un nom de 1 à 100 caractères.");
        }
        String description =
                request.description() == null || request.description().isBlank()
                        ? null
                        : request.description().strip();
        if (description != null && description.length() > 500) {
            throw invalid("OAUTH_APP_DESCRIPTION", "La description fait au plus 500 caractères.");
        }
        app.setName(name);
        app.setDescription(description);
        app.setRedirectUriList(redirectUris(request.redirectUris()));
        app.setScopeSet(scopes(request.scopes()));
    }

    static List<String> redirectUris(List<String> raw) {
        List<String> uris = new ArrayList<>();
        for (String value : raw == null ? List.<String>of() : raw) {
            String uri = value == null ? "" : value.strip();
            if (!uri.isEmpty() && !uris.contains(uri)) {
                uris.add(checkRedirectUri(uri));
            }
        }
        if (uris.isEmpty() || uris.size() > MAX_REDIRECT_URIS) {
            throw invalid(
                    "OAUTH_REDIRECT_URI",
                    "Donnez de 1 à " + MAX_REDIRECT_URIS + " adresses de retour.");
        }
        return uris;
    }

    /**
     * Adresse de retour exacte (R-OAU-02) : https, sans joker ni fragment ; http seulement vers la
     * machine de l'utilisateur (applications installées, RFC 8252).
     */
    private static String checkRedirectUri(String uri) {
        URI parsed;
        try {
            parsed = new URI(uri);
        } catch (URISyntaxException e) {
            throw invalid("OAUTH_REDIRECT_URI", "Adresse de retour illisible : " + uri);
        }
        String scheme =
                parsed.getScheme() == null ? "" : parsed.getScheme().toLowerCase(Locale.ROOT);
        String host = parsed.getHost() == null ? "" : parsed.getHost().toLowerCase(Locale.ROOT);
        boolean loopback =
                host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]");
        boolean ok =
                parsed.isAbsolute()
                        && !host.isEmpty()
                        && parsed.getFragment() == null
                        && parsed.getUserInfo() == null
                        && !uri.contains("*")
                        && uri.length() <= 300
                        && (scheme.equals("https") || (scheme.equals("http") && loopback));
        if (!ok) {
            throw invalid(
                    "OAUTH_REDIRECT_URI",
                    "Adresse de retour refusée : une adresse https exacte, sans joker ni #, est"
                            + " demandée (http seulement vers localhost).");
        }
        return uri;
    }

    static Set<OAuthScope> scopes(List<String> raw) {
        Set<OAuthScope> scopes = new LinkedHashSet<>();
        for (String value : raw == null ? List.<String>of() : raw) {
            scopes.add(
                    OAuthScope.of(value == null ? "" : value.strip())
                            .filter(s -> !s.assistantOnly())
                            .orElseThrow(
                                    () ->
                                            invalid(
                                                    "OAUTH_SCOPE_UNKNOWN",
                                                    "Portée inconnue : " + value)));
        }
        if (scopes.isEmpty() || scopes.equals(Set.of(OAuthScope.OFFLINE_ACCESS))) {
            throw invalid("OAUTH_SCOPE_REQUIRED", "Choisissez au moins un accès aux données.");
        }
        return scopes;
    }

    private OAuthClientDirectory.ClientSpec spec(OAuthApp app) {
        return spec(app, app.scopeSet());
    }

    private OAuthClientDirectory.ClientSpec spec(OAuthApp app, Set<OAuthScope> scopes) {
        if (app.getKind() == OAuthAppKind.MCP) {
            return new OAuthClientDirectory.ClientSpec(
                    app.getClientId(),
                    app.getOrgId(),
                    app.getName(),
                    app.getDescription(),
                    app.redirectUriList(),
                    scopes,
                    app.getKind());
        }
        return new OAuthClientDirectory.ClientSpec(
                app.getClientId(),
                app.getOrgId(),
                app.getName(),
                app.getDescription(),
                app.redirectUriList(),
                scopes,
                app.getKind(),
                agencyName(app.getOrgId()),
                app.getId() != null && memberAccess.membersMayUse(app));
    }

    /** Nom de l'agence montré sur l'écran d'accord (EX-OAU-006). */
    private String agencyName(String orgId) {
        return organizations
                .findByOrgId(orgId)
                .map(o -> o.getDisplayName())
                .filter(n -> n != null && !n.isBlank())
                .map(String::strip)
                .orElse(null);
    }

    private static void afterRollback(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            run(action);
                        }
                    }
                });
    }

    private static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            run(action);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        run(action);
                    }
                });
    }

    private static void run(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.error("Action différée sur le serveur d'autorisation en échec", e);
        }
    }

    private static String random(int bytes) {
        byte[] value = new byte[bytes];
        RANDOM.nextBytes(value);
        return HexFormat.of().formatHex(value);
    }

    private static ResponseStatusException invalid(String code, String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, code + ": " + message);
    }

    private static ResponseStatusException conflict(String code, String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, code + ": " + message);
    }
}
