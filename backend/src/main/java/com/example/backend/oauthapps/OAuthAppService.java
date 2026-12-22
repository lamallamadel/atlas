package com.example.backend.oauthapps;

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

    static final int MAX_REDIRECT_URIS = 10;

    /** Motif inscrit sur un accord retiré parce que l'application a été supprimée. */
    static final String REVOKED_APP_DELETED = "APP_DELETED";

    public record AppRequest(
            String name,
            String description,
            List<String> redirectUris,
            List<String> scopes) {}

    public record Created(OAuthApp app, String clientSecret) {}

    private final OAuthAppRepository apps;
    private final OAuthGrantRepository grants;
    private final OAuthClientDirectory directory;

    public OAuthAppService(
            OAuthAppRepository apps, OAuthGrantRepository grants, OAuthClientDirectory directory) {
        this.apps = apps;
        this.grants = grants;
        this.directory = directory;
    }

    @Transactional(readOnly = true)
    public List<OAuthApp> list(String orgId) {
        return apps.findByOrgIdAndStatusOrderByIdAsc(orgId, OAuthAppStatus.ACTIVE);
    }

    @Transactional(readOnly = true)
    public long activeGrants(String orgId, Long appId) {
        return grants.findByOrgIdAndAppIdAndRevokedAtIsNull(orgId, appId).size();
    }

    @Transactional
    public Created create(String orgId, AppRequest request) {
        if (apps.countByOrgIdAndStatus(orgId, OAuthAppStatus.ACTIVE) >= MAX_APPS) {
            throw conflict(
                    "OAUTH_APP_LIMIT",
                    "Votre agence a déjà " + MAX_APPS + " applications ; supprimez-en une.");
        }
        OAuthApp app = new OAuthApp();
        app.setOrgId(orgId);
        app.setClientId("atlas-app-" + random(8));
        apply(app, request);
        app = apps.save(app);
        String secret = directory.create(spec(app));
        String clientId = app.getClientId();
        // Base d'abord, puis le client : si la transaction échoue ensuite, le client disparaît.
        afterRollback(() -> directory.delete(clientId));
        return new Created(app, secret);
    }

    @Transactional
    public OAuthApp update(String orgId, Long id, AppRequest request) {
        OAuthApp app = own(orgId, id);
        apply(app, request);
        Set<OAuthScope> allowed = app.scopeSet();
        for (OAuthGrant grant : grants.findByOrgIdAndAppIdAndRevokedAtIsNull(orgId, id)) {
            Set<OAuthScope> kept = new LinkedHashSet<>(grant.scopeSet());
            kept.retainAll(allowed);
            grant.setScopeSet(kept);
        }
        directory.update(spec(app));
        return app;
    }

    @Transactional
    public Created rotateSecret(String orgId, Long id) {
        OAuthApp app = own(orgId, id);
        String secret = directory.rotateSecret(app.getClientId());
        app.setSecretRotatedAt(LocalDateTime.now());
        return new Created(app, secret);
    }

    @Transactional
    public void delete(String orgId, Long id) {
        OAuthApp app = own(orgId, id);
        app.setStatus(OAuthAppStatus.DELETED);
        LocalDateTime now = LocalDateTime.now();
        String by = CurrentUser.id().orElse(null);
        for (OAuthGrant grant : grants.findByOrgIdAndAppIdAndRevokedAtIsNull(orgId, id)) {
            grant.revoke(now, by, REVOKED_APP_DELETED);
        }
        String clientId = app.getClientId();
        afterCommit(() -> directory.delete(clientId));
    }

    private OAuthApp own(String orgId, Long id) {
        return apps.findByIdAndOrgId(id, orgId)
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
     * Adresse de retour exacte (R-OAU-02) : https, sans joker ni fragment ; http seulement vers
     * la machine de l'utilisateur (applications installées, RFC 8252).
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

    private static OAuthClientDirectory.ClientSpec spec(OAuthApp app) {
        return new OAuthClientDirectory.ClientSpec(
                app.getClientId(),
                app.getOrgId(),
                app.getName(),
                app.getDescription(),
                app.redirectUriList(),
                app.scopeSet());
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
