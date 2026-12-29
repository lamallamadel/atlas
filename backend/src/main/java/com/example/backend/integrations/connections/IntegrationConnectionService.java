package com.example.backend.integrations.connections;

import com.example.backend.mandate.OrgScope;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Relier et délier une application (SF-15 § 4) : écran de consentement de l'éditeur, retour signé,
 * jetons chiffrés, compte relié une seule fois par agence (R-INT-03), déconnexion avec révocation,
 * fermeture des connexions d'un membre qui quitte l'agence (EX-INT-011) ou d'une application que
 * l'agence interdit (EX-INT-012). Chaque étape est inscrite au journal {@code integration_event}.
 */
@Service
public class IntegrationConnectionService {

    private static final Logger log = LoggerFactory.getLogger(IntegrationConnectionService.class);

    static final Duration STATE_VALIDITY = Duration.ofMinutes(10);
    static final String CALLBACK_PATH = "/api/v1/portal/integrations/oauth/callback";

    /** Résultat du retour de l'éditeur, lu par l'écran dans {@code ?connexion=}. */
    public enum Outcome {
        OK("ok"),
        INCOMPLETE("incomplete"),
        REFUSED("refus"),
        EXPIRED("expiree"),
        OTHER_BROWSER("autre-navigateur"),
        ALREADY_LINKED("deja-relie"),
        UNAVAILABLE("indisponible"),
        ERROR("erreur");

        private final String param;

        Outcome(String param) {
            this.param = param;
        }

        public String param() {
            return param;
        }
    }

    private final IntegrationConnectors connectors;
    private final IntegrationAccess access;
    private final IntegrationConnectionRepository connections;
    private final IntegrationOAuthStateRepository states;
    private final IntegrationEventRepository events;
    private final IntegrationOrgSettingRepository settings;
    private final OrgScope orgScope;
    private final ObjectProvider<IntegrationCloseHook> closeHooks;
    private final ApplicationEventPublisher publisher;
    private final String baseUrl;
    private final SecureRandom random = new SecureRandom();
    Clock clock = Clock.systemDefaultZone();

    public IntegrationConnectionService(
            IntegrationConnectors connectors,
            IntegrationAccess access,
            IntegrationConnectionRepository connections,
            IntegrationOAuthStateRepository states,
            IntegrationEventRepository events,
            IntegrationOrgSettingRepository settings,
            OrgScope orgScope,
            ObjectProvider<IntegrationCloseHook> closeHooks,
            ApplicationEventPublisher publisher,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String baseUrl) {
        this.connectors = connectors;
        this.access = access;
        this.connections = connections;
        this.states = states;
        this.events = events;
        this.settings = settings;
        this.orgScope = orgScope;
        this.closeHooks = closeHooks;
        this.publisher = publisher;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    public String redirectUri() {
        return baseUrl + CALLBACK_PATH;
    }

    /** Écran Intégrations avec le résultat d'une connexion. */
    public String settingsUrl(Outcome outcome, IntegrationProvider provider, IntegrationProduct p) {
        if (p == IntegrationProduct.CALENDAR) {
            // L'agenda garde son écran (Paramètres → Agenda) et ses messages.
            String agenda =
                    switch (outcome) {
                        case OK, INCOMPLETE -> "connecte";
                        case REFUSED -> "refus";
                        default -> "erreur";
                    };
            return baseUrl + "/pro/parametres/agenda?agenda=" + agenda;
        }
        String app =
                provider == null || p == null
                        ? ""
                        : "&app="
                                + p.name().toLowerCase(Locale.ROOT)
                                + "-"
                                + provider.name().toLowerCase(Locale.ROOT);
        return baseUrl + "/pro/parametres/integrations?connexion=" + outcome.param() + app;
    }

    // ── relier ───────────────────────────────────────────────────────────────

    /**
     * Adresse de l'écran de consentement de l'éditeur pour le membre connecté. Une connexion
     * d'agence ({@link ScopeLevel#ORG}) est réservée à l'administrateur (R-INT-02).
     */
    @Transactional
    public String start(
            IntegrationProduct product, IntegrationProvider provider, ScopeLevel scope) {
        String orgId = requireOrg();
        String userId = me();
        if (scope == ScopeLevel.ORG && !CurrentUser.hasAnyRole("ADMIN", "SUPER_ADMIN")) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "ORG_CONNECTION_ADMIN_ONLY: seul un administrateur relie un compte de"
                            + " l'agence.");
        }
        access.require(orgId, CurrentUser.email().orElse(null), provider, product);
        IntegrationConnector connector = configured(provider, product);
        String state = newState();
        String browser = newState();
        OAuthBrowserCookie.write(browser, secureCookie(), STATE_VALIDITY);
        states.save(
                new IntegrationOAuthState(
                        orgId,
                        userId,
                        provider,
                        product,
                        scope,
                        sha256(state),
                        sha256(browser),
                        now().plus(STATE_VALIDITY)));
        return connector.authorizationUrl(state, redirectUri());
    }

    /** Cookie réservé à https dès que l'adresse publique d'Atlas l'est. */
    public boolean secureCookie() {
        return baseUrl.startsWith("https://");
    }

    /**
     * Retour de l'éditeur, sans session Atlas : l'état signé désigne le membre, son agence et
     * l'application (EX-INT-004) ; {@code browser}, le secret du cookie posé au départ, prouve que
     * le retour arrive dans le navigateur qui a demandé la connexion. Renvoie l'adresse de l'écran,
     * avec le résultat.
     */
    @Transactional
    public String callback(String code, String state, String error, String browser) {
        if (state == null || state.isBlank()) {
            return settingsUrl(Outcome.EXPIRED, null, null);
        }
        Optional<IntegrationOAuthState> found =
                orgScope.unfiltered(() -> states.findByStateHash(sha256(state)));
        if (found.isEmpty()) {
            return settingsUrl(Outcome.EXPIRED, null, null);
        }
        IntegrationOAuthState s = found.get();
        orgScope.run(s.getOrgId(), () -> states.delete(s));
        IntegrationProvider provider = s.getProvider();
        IntegrationProduct product = s.getProduct();
        if (!s.validFor(s.getUserId(), now())) {
            return settingsUrl(Outcome.EXPIRED, provider, product);
        }
        if (browser == null || browser.isBlank() || !s.sameBrowser(sha256(browser))) {
            // Lien de consentement ouvert ailleurs (transmis à un tiers, autre appareil) : l'état
            // est consommé, rien n'est relié.
            log.warn("Retour {} {} hors du navigateur qui l'a demandé", provider, product);
            return settingsUrl(Outcome.OTHER_BROWSER, provider, product);
        }
        if (error != null && !error.isBlank()) {
            return settingsUrl(Outcome.REFUSED, provider, product);
        }
        if (code == null || code.isBlank()) {
            return settingsUrl(Outcome.ERROR, provider, product);
        }
        Outcome outcome;
        try {
            outcome = orgScope.as(s.getOrgId(), () -> link(s, code));
        } catch (ResponseStatusException e) {
            outcome = Outcome.UNAVAILABLE;
        } catch (IntegrationAuthException | IntegrationTransientException e) {
            log.warn("Connexion {} {} échouée : {}", provider, product, e.getMessage());
            outcome = Outcome.ERROR;
        }
        return settingsUrl(outcome, provider, product);
    }

    private Outcome link(IntegrationOAuthState s, String code) {
        // L'application a pu être interdite ou suspendue pendant que le membre était chez
        // l'éditeur. Les testeurs ont été vérifiés au départ (le retour n'a pas de session).
        IntegrationAccess.AppAccess a =
                access.of(s.getOrgId(), null, s.getProvider(), s.getProduct());
        if (!access.featureEnabled(s.getOrgId(), s.getProduct())
                || !a.allowedByAgency()
                || a.suspended()) {
            return Outcome.UNAVAILABLE;
        }
        IntegrationConnector connector = configured(s.getProvider(), s.getProduct());
        IntegrationConnector.Tokens t = connector.exchange(code, redirectUri());
        IntegrationConnector.Account account = connector.account(t.accessToken());
        boolean orgScoped = s.getScopeLevel() == ScopeLevel.ORG;
        Optional<IntegrationConnection> existing =
                connections.findByOrgIdAndProviderAndAccountIdAndProduct(
                        s.getOrgId(), s.getProvider(), account.id(), s.getProduct());
        if (existing.isPresent() && !sameOwner(existing.get(), s)) {
            IntegrationConnection other = existing.get();
            if (other.getStatus() != ConnectionStatus.DECONNECTEE || other.hasTokens()) {
                // R-INT-03 : déjà relié dans l'agence, par un autre membre ou par l'agence.
                revokeQuietly(connector, t.accessToken());
                return Outcome.ALREADY_LINKED;
            }
            // Personne ne s'en sert plus (départ, déconnexion) : le compte change de main.
            other.handOverTo(s.getScopeLevel(), s.getUserId());
        }
        IntegrationConnection c =
                existing.orElseGet(
                        () ->
                                orgScoped
                                        ? IntegrationConnection.forOrg(
                                                s.getOrgId(),
                                                s.getProvider(),
                                                s.getProduct(),
                                                account.id())
                                        : IntegrationConnection.forUser(
                                                s.getOrgId(),
                                                s.getUserId(),
                                                s.getProvider(),
                                                s.getProduct(),
                                                account.id()));
        LocalDateTime now = now();
        c.setAccountLabel(account.label());
        c.markLinkedBy(s.getUserId());
        c.storeTokens(
                t.accessToken(),
                t.refreshToken(),
                IntegrationTokenService.expiry(now, t.expiresInSeconds()));
        String granted = t.grantedScopes();
        c.setGrantedScopes(granted);
        List<String> missing = missingScopes(connector.requiredScopes(), granted);
        ConnectionStatus status =
                missing.isEmpty() ? ConnectionStatus.CONNECTEE : ConnectionStatus.INCOMPLETE;
        c.moveTo(status, now);
        c.clearFailures();
        c = connections.save(c);
        if (!orgScoped && IntegrationApps.onePerMember(s.getProduct())) {
            replaceOthers(c);
        }
        events.save(
                IntegrationEvent.of(
                        c,
                        missing.isEmpty()
                                ? IntegrationEventType.CONNECTED
                                : IntegrationEventType.INCOMPLETE,
                        missing.isEmpty() ? null : "Manque : " + String.join(" ", missing)));
        publisher.publishEvent(
                IntegrationConnectionChanged.of(
                        IntegrationConnectionChanged.Change.CONNECTED, c, false));
        return missing.isEmpty() ? Outcome.OK : Outcome.INCOMPLETE;
    }

    /**
     * Un seul compte par membre pour cette application : les autres connexions vivantes du membre
     * sont fermées, ce qu'elles avaient écrit avec (l'ancien agenda perd les rendez-vous Atlas
     * poussés, qui partent dans le nouveau).
     */
    private void replaceOthers(IntegrationConnection kept) {
        for (IntegrationConnection other :
                connections.findByOrgIdAndUserIdAndProductOrderByStatusSinceDesc(
                        kept.getOrgId(), kept.getUserId(), kept.getProduct())) {
            if (!other.getId().equals(kept.getId())
                    && (other.hasTokens() || other.getStatus() != ConnectionStatus.DECONNECTEE)) {
                close(other, IntegrationEventType.DISCONNECTED, true);
            }
        }
    }

    private static boolean sameOwner(IntegrationConnection c, IntegrationOAuthState s) {
        if (s.getScopeLevel() == ScopeLevel.ORG) {
            return c.getScopeLevel() == ScopeLevel.ORG;
        }
        return c.getScopeLevel() == ScopeLevel.USER && s.getUserId().equals(c.getUserId());
    }

    /** Autorisations demandées que l'éditeur n'a pas accordées ; vide si l'éditeur ne dit rien. */
    static List<String> missingScopes(List<String> required, String granted) {
        if (granted == null || granted.isBlank()) {
            return List.of();
        }
        Set<String> given =
                Arrays.stream(granted.trim().split("[\\s,]+")).collect(Collectors.toSet());
        return required.stream().filter(r -> !given.contains(r)).toList();
    }

    // ── délier ───────────────────────────────────────────────────────────────

    /**
     * Déconnecte une connexion du membre connecté, ou de l'agence pour un administrateur. La
     * connexion d'un autre membre répond 404 (EX-INT-017). {@code purge} : le produit efface aussi
     * ce qu'il a rattaché aux dossiers (EX-INT-010) ; par défaut, tout est gardé.
     */
    @Transactional
    public void disconnect(Long id, boolean purge) {
        close(owned(id), IntegrationEventType.DISCONNECTED, purge);
    }

    /**
     * Connexion du membre connecté, ou de l'agence pour un administrateur ; celle d'un autre membre
     * ou d'une autre agence répond 404 (EX-INT-017).
     */
    private IntegrationConnection owned(Long id) {
        String orgId = requireOrg();
        IntegrationConnection c =
                connections
                        .findById(id)
                        .filter(x -> orgId.equals(x.getOrgId()))
                        .orElseThrow(IntegrationConnectionService::notFound);
        if (c.getScopeLevel() == ScopeLevel.USER) {
            if (!me().equals(c.getUserId())) {
                throw notFound();
            }
        } else if (!CurrentUser.hasAnyRole("ADMIN", "SUPER_ADMIN")) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "ORG_CONNECTION_ADMIN_ONLY: seul un administrateur gère un compte de"
                            + " l'agence.");
        }
        return c;
    }

    /** Le propriétaire de la connexion (l'administrateur pour l'agence) demande une synchro. */
    @Transactional(readOnly = true)
    public void requestSync(Long id) {
        IntegrationConnection c = owned(id);
        if (!c.getStatus().syncs()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "CONNECTION_NOT_ACTIVE: cette connexion ne synchronise pas ("
                            + c.getStatus()
                            + ").");
        }
        publisher.publishEvent(
                IntegrationConnectionChanged.of(
                        IntegrationConnectionChanged.Change.SYNC_REQUESTED, c, false));
    }

    /**
     * Membre désactivé : ses connexions personnelles sont révoquées et leurs jetons effacés ; ce
     * qu'il a rattaché reste à l'agence (EX-INT-011). Les connexions d'agence qu'il avait reliées
     * restent valides, et les administrateurs sont prévenus une fois (R-INT-02). Renvoie le nombre
     * de connexions fermées.
     */
    @Transactional
    public int closeMemberConnections(String orgId, String userId) {
        return orgScope.as(
                orgId,
                () -> {
                    int closed = 0;
                    for (IntegrationConnection c :
                            connections.findByOrgIdAndUserIdOrderByIdAsc(orgId, userId)) {
                        if (c.getScopeLevel() == ScopeLevel.USER && c.hasTokens()) {
                            close(c, IntegrationEventType.MEMBER_LEFT, false);
                            closed++;
                        }
                    }
                    warnAgencyConnectionsOf(orgId, userId);
                    return closed;
                });
    }

    /** R-INT-02 : connexions d'agence reliées par un membre parti, signalées une seule fois. */
    private void warnAgencyConnectionsOf(String orgId, String userId) {
        LocalDateTime now = now();
        for (IntegrationConnection c :
                connections.findByOrgIdAndScopeLevelAndLinkedByOrderByIdAsc(
                        orgId, ScopeLevel.ORG, userId)) {
            if (!c.hasTokens() || c.getOwnerLeftNotifiedAt() != null) {
                continue;
            }
            c.markOwnerLeftNotified(now);
            connections.save(c);
            events.save(IntegrationEvent.of(c, IntegrationEventType.LINKER_LEFT, null));
            publisher.publishEvent(IntegrationNotice.of(IntegrationNotice.Kind.LINKER_LEFT, c));
        }
    }

    /**
     * Application interdite par l'administrateur : les connexions de l'agence à cette application
     * sont fermées, leurs membres prévenus (EX-INT-012). Renvoie le nombre de connexions fermées.
     */
    @Transactional
    public int closeForbiddenApp(
            String orgId, IntegrationProvider provider, IntegrationProduct product) {
        int closed = 0;
        for (IntegrationConnection c :
                connections.findByOrgIdAndProviderAndProduct(orgId, provider, product)) {
            if (c.hasTokens() || c.getStatus() != ConnectionStatus.DECONNECTEE) {
                close(c, IntegrationEventType.APP_FORBIDDEN, false);
                publisher.publishEvent(IntegrationNotice.of(IntegrationNotice.Kind.FORBIDDEN, c));
                closed++;
            }
        }
        return closed;
    }

    /**
     * Réglage de l'administrateur (EX-INT-012) : autoriser ou interdire une application pour
     * l'agence. Interdire ferme les connexions ouvertes et prévient leurs membres ; renvoie leur
     * nombre.
     */
    @Transactional
    public int setAllowed(
            IntegrationProvider provider, IntegrationProduct product, boolean allowed) {
        String orgId = requireOrg();
        IntegrationOrgSetting setting =
                settings.findByOrgIdAndProviderAndProduct(orgId, provider, product)
                        .orElseGet(() -> new IntegrationOrgSetting(orgId, provider, product, true));
        setting.setAllowed(allowed);
        settings.save(setting);
        return allowed ? 0 : closeForbiddenApp(orgId, provider, product);
    }

    /** Révoque au mieux, efface les jetons même si la révocation échoue, inscrit au journal. */
    void close(IntegrationConnection c, IntegrationEventType reason, boolean purge) {
        closeHooks
                .orderedStream()
                .filter(h -> h.product() == c.getProduct())
                .forEach(
                        h -> {
                            try {
                                h.beforeClose(c, purge);
                            } catch (RuntimeException e) {
                                log.info(
                                        "Nettoyage {} avant fermeture incomplet : {}",
                                        c.getProduct(),
                                        e.getMessage());
                            }
                        });
        if (c.hasTokens()) {
            Optional<IntegrationConnector> connector =
                    connectors.find(c.getProvider(), c.getProduct());
            String token = c.getRefreshToken() != null ? c.getRefreshToken() : c.getAccessToken();
            boolean revoked = connector.isPresent() && revokeQuietly(connector.get(), token);
            if (!revoked) {
                events.save(IntegrationEvent.of(c, IntegrationEventType.REVOKE_FAILED, null));
            }
        }
        c.moveTo(ConnectionStatus.DECONNECTEE, now());
        connections.save(c);
        events.save(IntegrationEvent.of(c, reason, null));
        if (purge) {
            events.save(IntegrationEvent.of(c, IntegrationEventType.PURGED, null));
        }
        publisher.publishEvent(
                IntegrationConnectionChanged.of(
                        IntegrationConnectionChanged.Change.DISCONNECTED, c, purge));
    }

    private static boolean revokeQuietly(IntegrationConnector connector, String token) {
        try {
            connector.revoke(token);
            return true;
        } catch (RuntimeException e) {
            log.info(
                    "Révocation {} {} échouée : {}",
                    connector.provider(),
                    connector.product(),
                    e.getMessage());
            return false;
        }
    }

    // ── outils ───────────────────────────────────────────────────────────────

    private IntegrationConnector configured(
            IntegrationProvider provider, IntegrationProduct product) {
        return connectors
                .find(provider, product)
                .filter(IntegrationConnector::configured)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "PROVIDER_NOT_CONFIGURED: la connexion à "
                                                + IntegrationApps.label(provider, product)
                                                + " n'est pas encore ouverte sur Atlas."));
    }

    private String newState() {
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    static String sha256(String s) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String requireOrg() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null || orgId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Agence absente.");
        }
        return orgId;
    }

    private static String me() {
        return CurrentUser.id()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Connexion introuvable.");
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
