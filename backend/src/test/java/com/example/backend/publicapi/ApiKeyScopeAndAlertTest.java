package com.example.backend.publicapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.service.NotificationService;
import com.example.backend.service.TeamDirectoryService;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

/** SF-20, lot 3.1 : portée lue d'une clé, contrôle de portée et avis à 80 % de la limite. */
class ApiKeyScopeAndAlertTest {

    static class Routes {
        @RequiresApiScope(ApiScope.WRITE)
        public void create() {}

        public void read() {}
    }

    private static HandlerMethod handler(String name) throws Exception {
        Method m = Routes.class.getMethod(name);
        return new HandlerMethod(new Routes(), m);
    }

    @Test
    void storedScopes_oldOrEmptyKeysReadOnly() {
        assertThat(ApiScope.of(null)).containsExactly(ApiScope.READ);
        assertThat(ApiScope.of("dossiers:read webhooks")).containsExactly(ApiScope.READ);
        assertThat(ApiScope.of("READ,WRITE")).containsExactly(ApiScope.READ, ApiScope.WRITE);
        assertThat(ApiScope.format(ApiScope.parse("write"))).isEqualTo("READ,WRITE");
        assertThat(ApiScope.format(ApiScope.parse(""))).isEqualTo("READ");
        assertThatThrownBy(() -> ApiScope.parse("READ,ADMIN"))
                .hasMessageStartingWith("API_SCOPE_INVALID");
    }

    @Test
    void aReadKeyIsRefusedOnAWriteRoute_withA403() throws Exception {
        ApiScopeInterceptor interceptor = new ApiScopeInterceptor();

        MockHttpServletRequest read = new MockHttpServletRequest();
        read.setAttribute(ApiScopeInterceptor.SCOPES_ATTRIBUTE, EnumSet.of(ApiScope.READ));
        MockHttpServletResponse refused = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(read, refused, handler("create"))).isFalse();
        assertThat(refused.getStatus()).isEqualTo(403);
        assertThat(refused.getContentAsString()).contains("API_SCOPE_REQUIRED");

        assertThat(interceptor.preHandle(read, new MockHttpServletResponse(), handler("read")))
                .isTrue();

        MockHttpServletRequest write = new MockHttpServletRequest();
        write.setAttribute(
                ApiScopeInterceptor.SCOPES_ATTRIBUTE, EnumSet.of(ApiScope.READ, ApiScope.WRITE));
        assertThat(interceptor.preHandle(write, new MockHttpServletResponse(), handler("create")))
                .isTrue();

        // Sans clé lue (aucune portée posée), une route d'écriture est refusée.
        assertThat(
                        interceptor.preHandle(
                                new MockHttpServletRequest(),
                                new MockHttpServletResponse(),
                                handler("create")))
                .isFalse();
    }

    @Test
    void theWarningFallsOnTheCallThatUses80PercentOfTheMinute() {
        // 60 par minute : le 48e appel laisse 12 jetons.
        assertThat(ApiKeyLimitAlerts.crossesWarning(12, 60)).isTrue();
        assertThat(ApiKeyLimitAlerts.crossesWarning(13, 60)).isFalse();
        assertThat(ApiKeyLimitAlerts.crossesWarning(11, 60)).isFalse();
        // 3 par minute : 80 % arrondi au-dessus = 3 appels, donc au dernier.
        assertThat(ApiKeyLimitAlerts.crossesWarning(0, 3)).isTrue();
        assertThat(ApiKeyLimitAlerts.crossesWarning(1, 3)).isFalse();
    }

    @Test
    void onlyActiveAdminsAreWarned_onceADayPerKey() {
        TeamDirectoryService team = mock(TeamDirectoryService.class);
        NotificationService notifications = mock(NotificationService.class);
        when(team.team("ORG-1"))
                .thenReturn(
                        new TeamDirectoryService.Team(
                                List.of(
                                        new TeamMemberResponse(
                                                "admin-1", "A", "a@x.ma", "ADMIN", true),
                                        new TeamMemberResponse(
                                                "admin-off", "B", "b@x.ma", "ADMIN", false),
                                        new TeamMemberResponse(
                                                "manager-1", "C", "c@x.ma", "MANAGER", true)),
                                true));
        ApiKeyLimitAlerts alerts = new ApiKeyLimitAlerts(team, notifications);
        alerts.setClock(Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC));

        assertThat(alerts.warn("ORG-1", 7L, "Zapier", 60)).isEqualTo(1);
        assertThat(alerts.warn("ORG-1", 7L, "Zapier", 60)).isZero();
        verify(notifications, times(1))
                .createInAppNotification(
                        eq("ORG-1"),
                        isNull(),
                        eq("admin-1"),
                        any(),
                        any(),
                        eq(ApiKeyLimitAlerts.PATH));
        verify(notifications, never())
                .createInAppNotification(any(), any(), eq("manager-1"), any(), any(), any());

        // Le lendemain, un nouvel avis.
        alerts.setClock(Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneOffset.UTC));
        assertThat(alerts.warn("ORG-1", 7L, "Zapier", 60)).isEqualTo(1);
    }
}
