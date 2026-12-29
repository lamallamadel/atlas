package com.example.backend.integrations.connections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.support.AgencyStates;
import com.example.backend.support.FakeIntegrationConnector;
import com.example.backend.util.TenantContext;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.util.AopTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

/** Relier et délier une application par le socle (SF-15, lot 1.2), avec un éditeur factice. */
@BackendE2ETest
class IntegrationConnectionServiceBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-INT-A";
    private static final IntegrationProvider NOTION = IntegrationProvider.NOTION;
    private static final IntegrationProduct NOTES = IntegrationProduct.NOTES;
    private static final Pattern STATE = Pattern.compile("state=([^&]+)");

    @Autowired private IntegrationConnectionService service;
    @Autowired private IntegrationConnectionRepository connections;
    @Autowired private IntegrationEventRepository events;
    @Autowired private IntegrationOrgSettingRepository settings;
    @Autowired private IntegrationAppStatusRepository appStatuses;
    @Autowired private IntegrationTesterRepository testers;
    @Autowired private FakeIntegrationConnector editor;
    @Autowired private AgencyStates agencyStates;
    @Autowired private IntegrationAccess access;
    @Autowired private JdbcTemplate jdbc;

    /** Réponse de la requête en cours : le départ y pose le cookie du navigateur. */
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest(), response));
        editor.reset();
        target().clock = Clock.systemDefaultZone();
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        target().clock = Clock.systemDefaultZone();
        // L'état des modules est gardé en cache : le retour arrière de la transaction ne le
        // remet pas.
        agencyStates.moduleOn(ORG, Feature.ADDON_INTEGRATIONS);
    }

    /** Le service lui-même, derrière son proxy transactionnel (pour régler son horloge). */
    private IntegrationConnectionService target() {
        return AopTestUtils.getTargetObject(service);
    }

    /** Membre connecté comme dans une requête de l'espace Pro. */
    private void signIn(String orgId, String userId, String... roles) {
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(userId)
                        .claim("org_id", orgId)
                        .claim("email", userId + "@agence.ma")
                        .build();
        List<SimpleGrantedAuthority> authorities =
                Arrays.stream(roles).map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(jwt, authorities));
        TenantContext.setOrgId(orgId);
    }

    /** Secret du dernier cookie posé par un départ : ce que le navigateur renverra au retour. */
    private String browser() {
        List<String> cookies = response.getHeaders("Set-Cookie");
        String last = cookies.get(cookies.size() - 1);
        assertThat(last)
                .startsWith(OAuthBrowserCookie.NAME + "=")
                .contains("HttpOnly")
                .contains("SameSite=Lax");
        return last.substring(OAuthBrowserCookie.NAME.length() + 1, last.indexOf(';'));
    }

    private static String stateOf(String url) {
        Matcher m = STATE.matcher(url);
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    /** Le membre relie Notion jusqu'au retour de l'éditeur ; renvoie l'adresse de l'écran. */
    private String connect(String userId, String code) {
        signIn(ORG, userId, "PRO");
        String state = stateOf(service.start(NOTES, NOTION, ScopeLevel.USER));
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        return service.callback(code, state, null, browser());
    }

    private IntegrationConnection only() {
        List<IntegrationConnection> all = connections.findByOrgIdOrderByIdAsc(ORG);
        assertThat(all).hasSize(1);
        return all.get(0);
    }

    private List<IntegrationEventType> journal(IntegrationConnection c) {
        return events.findByConnectionIdOrderByIdAsc(c.getId()).stream()
                .map(IntegrationEvent::getEventType)
                .toList();
    }

    @Test
    void aMemberLinksAnAppThroughTheEditorConsentScreen() {
        signIn(ORG, "agent-1", "PRO");
        String url = service.start(NOTES, NOTION, ScopeLevel.USER);
        assertThat(url).startsWith("https://editeur.test/autoriser?state=");
        String state = stateOf(url);

        // Seule l'empreinte de l'état est gardée.
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM integration_oauth_state WHERE state_hash = ?",
                                Long.class,
                                state))
                .isZero();

        SecurityContextHolder.clearContext();
        TenantContext.clear();
        String back = service.callback("code-1", state, null, browser());

        assertThat(back).endsWith("/pro/parametres/integrations?connexion=ok&app=notes-notion");
        IntegrationConnection c = only();
        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.CONNECTEE);
        assertThat(c.getUserId()).isEqualTo("agent-1");
        assertThat(c.getAccountLabel()).isEqualTo("Espace compte@exemple.ma");
        assertThat(c.getAccessToken()).isEqualTo("acces-code-1");
        assertThat(journal(c)).containsExactly(IntegrationEventType.CONNECTED);

        // L'état ne sert qu'une fois.
        assertThat(service.callback("code-1", state, null, browser()))
                .contains("connexion=expiree");
    }

    @Test
    void aConsentLinkOpenedInAnotherBrowserLinksNothing() {
        signIn(ORG, "agent-1", "PRO");
        String state = stateOf(service.start(NOTES, NOTION, ScopeLevel.USER));
        String mine = browser();
        SecurityContextHolder.clearContext();
        TenantContext.clear();

        // Le lien de l'éditeur, transmis à quelqu'un d'autre : son navigateur n'a pas le cookie.
        assertThat(service.callback("code-victime", state, null, null))
                .contains("connexion=autre-navigateur&app=notes-notion");
        assertThat(connections.findByOrgIdOrderByIdAsc(ORG)).isEmpty();
        // L'état est consommé : même le bon navigateur ne peut plus s'en servir.
        assertThat(service.callback("code-1", state, null, mine)).contains("connexion=expiree");

        signIn(ORG, "agent-1", "PRO");
        state = stateOf(service.start(NOTES, NOTION, ScopeLevel.USER));
        assertThat(service.callback("code-1", state, null, "un-autre-secret"))
                .contains("connexion=autre-navigateur");
        assertThat(connections.findByOrgIdOrderByIdAsc(ORG)).isEmpty();
    }

    @Test
    void aStateOlderThanTenMinutesIsRefused_CA_INT_002() {
        signIn(ORG, "agent-1", "PRO");
        String state = stateOf(service.start(NOTES, NOTION, ScopeLevel.USER));
        SecurityContextHolder.clearContext();
        TenantContext.clear();

        target().clock = Clock.offset(Clock.system(ZoneId.systemDefault()), Duration.ofMinutes(11));
        assertThat(service.callback("code-1", state, null, browser()))
                .contains("connexion=expiree&app=notes-notion");
        assertThat(connections.findByOrgIdOrderByIdAsc(ORG)).isEmpty();
    }

    @Test
    void anUnknownStateOrARefusalOnTheEditorSideConnectsNothing() {
        assertThat(service.callback("code", "inconnu", null, null)).contains("connexion=expiree");

        signIn(ORG, "agent-1", "PRO");
        String state = stateOf(service.start(NOTES, NOTION, ScopeLevel.USER));
        assertThat(service.callback(null, state, "access_denied", browser()))
                .contains("connexion=refus");
        assertThat(connections.findByOrgIdOrderByIdAsc(ORG)).isEmpty();
    }

    @Test
    void missingPermissionsLeaveTheConnectionIncomplete() {
        editor.grantedScopes = FakeIntegrationConnector.SCOPE_READ;

        assertThat(connect("agent-1", "code-1")).contains("connexion=incomplete");
        IntegrationConnection c = only();
        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.INCOMPLETE);
        assertThat(journal(c)).containsExactly(IntegrationEventType.INCOMPLETE);
    }

    @Test
    void anAccountIsLinkedOnlyOnceInTheAgency_R_INT_03() {
        connect("agent-1", "code-1");

        // Un autre membre tente de relier le même compte : refusé, et son jeton est révoqué.
        assertThat(connect("agent-2", "code-2")).contains("connexion=deja-relie");
        assertThat(editor.revoked).containsExactly("acces-code-2");
        assertThat(only().getUserId()).isEqualTo("agent-1");

        // Le même membre peut le relier à nouveau : la même connexion reprend.
        assertThat(connect("agent-1", "code-3")).contains("connexion=ok");
        assertThat(only().getAccessToken()).isEqualTo("acces-code-3");
    }

    @Test
    void anAccountNobodyUsesAnyMoreCanBeLinkedByAnotherMember() {
        connect("agent-1", "code-1");
        // L'agent 1 quitte l'agence : sa connexion est fermée, le compte n'a plus de propriétaire.
        assertThat(service.closeMemberConnections(ORG, "agent-1")).isEqualTo(1);

        assertThat(connect("agent-2", "code-2")).contains("connexion=ok");
        IntegrationConnection c = only();
        assertThat(c.getUserId()).isEqualTo("agent-2");
        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.CONNECTEE);
        assertThat(c.getAccessToken()).isEqualTo("acces-code-2");
    }

    @Test
    void onlyAnAdminLinksAnAgencyAccount() {
        signIn(ORG, "agent-1", "PRO");
        assertThatThrownBy(() -> service.start(NOTES, NOTION, ScopeLevel.ORG))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("ORG_CONNECTION_ADMIN_ONLY");

        signIn(ORG, "admin-1", "ADMIN");
        String state = stateOf(service.start(NOTES, NOTION, ScopeLevel.ORG));
        service.callback("code-1", state, null, browser());
        IntegrationConnection c = only();
        assertThat(c.getScopeLevel()).isEqualTo(ScopeLevel.ORG);
        assertThat(c.getUserId()).isNull();
    }

    @Test
    void anAppForbiddenByTheAgencyCannotBeLinked_CA_INT_008() {
        settings.save(new IntegrationOrgSetting(ORG, NOTION, NOTES, false));
        signIn(ORG, "agent-1", "PRO");

        assertThatThrownBy(() -> service.start(NOTES, NOTION, ScopeLevel.USER))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("403")
                .hasMessageContaining("INTEGRATION_FORBIDDEN");
    }

    @Test
    void anAppForbiddenWhileTheMemberWasAtTheEditorIsNotLinked() {
        signIn(ORG, "agent-1", "PRO");
        String state = stateOf(service.start(NOTES, NOTION, ScopeLevel.USER));
        settings.save(new IntegrationOrgSetting(ORG, NOTION, NOTES, false));

        assertThat(service.callback("code-1", state, null, browser()))
                .contains("connexion=indisponible");
        assertThat(connections.findByOrgIdOrderByIdAsc(ORG)).isEmpty();
    }

    @Test
    void anEarlyAccessAppIsOfferedOnlyToRegisteredTesters() {
        IntegrationAppStatus status = new IntegrationAppStatus(NOTION, NOTES);
        status.setEarlyAccess(true, "atlas");
        appStatuses.save(status);
        signIn(ORG, "agent-1", "PRO");
        assertThatThrownBy(() -> service.start(NOTES, NOTION, ScopeLevel.USER))
                .hasMessageContaining("INTEGRATION_EARLY_ACCESS");

        testers.save(new IntegrationTester(NOTION, NOTES, " Agent-1@Agence.ma ", "atlas"));
        assertThat(service.start(NOTES, NOTION, ScopeLevel.USER)).contains("state=");
    }

    @Test
    void aSuspendedAppOrADisabledAddonCannotBeLinked() {
        IntegrationAppStatus status = new IntegrationAppStatus(NOTION, NOTES);
        status.suspend(true, "atlas", java.time.LocalDateTime.now());
        appStatuses.save(status);
        signIn(ORG, "agent-1", "PRO");
        assertThatThrownBy(() -> service.start(NOTES, NOTION, ScopeLevel.USER))
                .hasMessageContaining("409")
                .hasMessageContaining("INTEGRATION_SUSPENDED");

        status.suspend(false, "atlas", java.time.LocalDateTime.now());
        appStatuses.save(status);
        agencyStates.moduleOff(ORG, Feature.ADDON_INTEGRATIONS);
        assertThatThrownBy(() -> service.start(NOTES, NOTION, ScopeLevel.USER))
                .hasMessageContaining("FEATURE_DISABLED");
    }

    @Test
    void theCalendarStaysOpenWhenTheIntegrationsAddonIsOff() {
        agencyStates.moduleOff(ORG, Feature.ADDON_INTEGRATIONS);
        // L'agenda existait avant le module : il se relie toujours depuis Paramètres → Agenda.
        assertThatCode(
                        () ->
                                access.require(
                                        ORG,
                                        null,
                                        IntegrationProvider.GOOGLE,
                                        IntegrationProduct.CALENDAR))
                .doesNotThrowAnyException();
        assertThat(access.featureEnabled(ORG, IntegrationProduct.CALENDAR)).isTrue();
        assertThat(access.featureEnabled(ORG, NOTES)).isFalse();
    }

    @Test
    void anAppWithoutPlatformCredentialsIsNotOffered() {
        editor.configured = false;
        signIn(ORG, "agent-1", "PRO");
        assertThatThrownBy(() -> service.start(NOTES, NOTION, ScopeLevel.USER))
                .hasMessageContaining("PROVIDER_NOT_CONFIGURED");
    }

    @Test
    void disconnectingRevokesAndErasesTheTokens() {
        connect("agent-1", "code-1");
        IntegrationConnection c = only();

        signIn(ORG, "agent-1", "PRO");
        service.disconnect(c.getId(), true);

        IntegrationConnection after = only();
        assertThat(after.getStatus()).isEqualTo(ConnectionStatus.DECONNECTEE);
        assertThat(after.hasTokens()).isFalse();
        assertThat(editor.revoked).containsExactly("renouvellement-code-1");
        assertThat(journal(after))
                .containsExactly(
                        IntegrationEventType.CONNECTED,
                        IntegrationEventType.DISCONNECTED,
                        IntegrationEventType.PURGED);
    }

    @Test
    void tokensAreErasedEvenWhenTheEditorRefusesTheRevocation() {
        connect("agent-1", "code-1");
        editor.revokeFailure = new IntegrationTransientException("HTTP_503", "indisponible");

        signIn(ORG, "agent-1", "PRO");
        service.disconnect(only().getId(), false);

        IntegrationConnection after = only();
        assertThat(after.hasTokens()).isFalse();
        assertThat(journal(after))
                .containsExactly(
                        IntegrationEventType.CONNECTED,
                        IntegrationEventType.REVOKE_FAILED,
                        IntegrationEventType.DISCONNECTED);
    }

    @Test
    void anotherMembersConnectionIsInvisible_CA_INT_011() {
        connect("agent-1", "code-1");
        Long id = only().getId();

        signIn(ORG, "agent-2", "PRO");
        assertThatThrownBy(() -> service.disconnect(id, false)).hasMessageContaining("404");
        signIn("ORG-INT-B", "agent-9", "ADMIN");
        assertThatThrownBy(() -> service.disconnect(id, false)).hasMessageContaining("404");
        assertThat(only().hasTokens()).isTrue();
    }

    @Test
    void aMemberWhoLeavesLosesAllPersonalTokens_CA_INT_007() {
        connect("agent-1", "code-1");

        assertThat(service.closeMemberConnections(ORG, "agent-1")).isEqualTo(1);

        IntegrationConnection after = only();
        assertThat(after.hasTokens()).isFalse();
        assertThat(journal(after)).contains(IntegrationEventType.MEMBER_LEFT);
        assertThat(service.closeMemberConnections(ORG, "agent-1")).isZero();
    }

    @Test
    void forbiddingAnAppClosesItsConnectionsInTheAgency() {
        connect("agent-1", "code-1");

        assertThat(service.closeForbiddenApp(ORG, NOTION, NOTES)).isEqualTo(1);
        assertThat(only().getStatus()).isEqualTo(ConnectionStatus.DECONNECTEE);
        assertThat(journal(only())).contains(IntegrationEventType.APP_FORBIDDEN);
    }

    @Test
    void anAgencyAccountStaysLinkedWhenItsAdminLeavesAndTheAgencyIsToldOnce_R_INT_02() {
        signIn(ORG, "admin-1", "ADMIN");
        String state = stateOf(service.start(NOTES, NOTION, ScopeLevel.ORG));
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        service.callback("code-1", state, null, browser());
        assertThat(only().getLinkedBy()).isEqualTo("admin-1");

        assertThat(service.closeMemberConnections(ORG, "admin-1")).isZero();

        IntegrationConnection c = only();
        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.CONNECTEE);
        assertThat(c.hasTokens()).isTrue();
        assertThat(c.getOwnerLeftNotifiedAt()).isNotNull();
        assertThat(journal(c))
                .containsExactly(IntegrationEventType.CONNECTED, IntegrationEventType.LINKER_LEFT);

        // L'heure suivante ne prévient pas une deuxième fois.
        service.closeMemberConnections(ORG, "admin-1");
        assertThat(journal(only())).containsOnlyOnce(IntegrationEventType.LINKER_LEFT);

        // Un autre administrateur relie le compte : il en devient l'auteur.
        signIn(ORG, "admin-2", "ADMIN");
        state = stateOf(service.start(NOTES, NOTION, ScopeLevel.ORG));
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        service.callback("code-2", state, null, browser());
        assertThat(only().getLinkedBy()).isEqualTo("admin-2");
        assertThat(only().getOwnerLeftNotifiedAt()).isNull();
    }
}
