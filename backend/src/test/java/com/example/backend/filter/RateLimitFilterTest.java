package com.example.backend.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.example.backend.config.RateLimitConfig;
import com.example.backend.service.RateLimitService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@ExtendWith(MockitoExtension.class)
class RateLimitFilterTest {

    @Mock private RateLimitService rateLimitService;

    @Mock private HttpServletRequest request;

    @Mock private HttpServletResponse response;

    @Mock private FilterChain filterChain;

    private RateLimitConfig rateLimitConfig;
    private RateLimitFilter rateLimitFilter;

    @BeforeEach
    void setUp() {
        rateLimitConfig = new RateLimitConfig();
        rateLimitConfig.setEnabled(true);
        rateLimitFilter =
                new RateLimitFilter(rateLimitService, new ObjectMapper(), rateLimitConfig);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private static void authenticateWithOrg(String orgId) {
        Jwt.Builder jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject("user-1")
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(60));
        if (orgId != null) {
            jwt.claim("org_id", orgId);
        }
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(jwt.build()));
    }

    private void expectRejected(String limitType) throws Exception {
        verify(response).setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        verify(response).setHeader("Retry-After", "60");
        verify(response).setHeader("X-RateLimit-Limit-Type", limitType);
        verify(filterChain, never()).doFilter(request, response);
    }

    @Test
    void shouldAllowRequestWhenRateLimitingDisabled() throws Exception {
        rateLimitConfig.setEnabled(false);

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(rateLimitService);
    }

    @Test
    void shouldAllowRequestForExemptEndpoint() throws Exception {
        when(request.getRequestURI()).thenReturn("/actuator/health");

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(rateLimitService);
    }

    @Test
    void shouldCountAgencyFromTokenNotFromHeader() throws Exception {
        authenticateWithOrg("ORG-TOKEN");
        when(request.getRequestURI()).thenReturn("/api/v1/dossiers");
        when(rateLimitService.tryConsumeForMember("ORG-TOKEN", "user-1")).thenReturn(true);

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(rateLimitService).tryConsumeForMember("ORG-TOKEN", "user-1");
        verify(request, never()).getHeader("X-Org-Id");
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void shouldRejectRequestWhenOrgRateLimitExceeded() throws Exception {
        authenticateWithOrg("test-org");
        when(request.getRequestURI()).thenReturn("/api/v1/test");
        when(rateLimitService.tryConsumeForMember("test-org", "user-1")).thenReturn(false);
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        expectRejected("member");
    }

    /** Toutes les agences passent par l'adresse du serveur de visio : sa limite est à part. */
    @Test
    void videoServerHasItsOwnLimit() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/v1/webhooks/livekit");
        when(request.getRemoteAddr()).thenReturn("192.168.1.100");
        when(rateLimitService.tryConsumeForPortal("livekit", "192.168.1.100", 6000, 0, 0))
                .thenReturn(true);

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(rateLimitService, never()).tryConsumeForIp("192.168.1.100");
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void anonymousCallerIsCountedByIpNeverByOrg() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/v1/webhooks/test");
        when(request.getRemoteAddr()).thenReturn("192.168.1.100");
        when(rateLimitService.tryConsumeForIp("192.168.1.100")).thenReturn(true);

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(rateLimitService).tryConsumeForIp("192.168.1.100");
        verify(rateLimitService, never()).tryConsumeForMember(anyString(), anyString());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void shouldRejectRequestWhenIpRateLimitExceeded() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/v1/webhooks/test");
        when(request.getRemoteAddr()).thenReturn("192.168.1.100");
        when(rateLimitService.tryConsumeForIp("192.168.1.100")).thenReturn(false);
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        expectRejected("IP address");
    }

    @Test
    void forwardedForHeaderIsIgnoredBecauseTheClientWritesIt() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/v1/webhooks/test");
        when(request.getRemoteAddr()).thenReturn("10.0.0.5");
        when(rateLimitService.tryConsumeForIp("10.0.0.5")).thenReturn(true);

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(rateLimitService).tryConsumeForIp("10.0.0.5");
        verify(request, never()).getHeader("X-Forwarded-For");
    }

    @Test
    void shouldExtractIpFromXRealIpHeader() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/v1/webhooks/test");
        when(request.getHeader("X-Real-IP")).thenReturn("203.0.113.1");
        when(rateLimitService.tryConsumeForIp("203.0.113.1")).thenReturn(true);

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(rateLimitService).tryConsumeForIp("203.0.113.1");
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void portalReadIsLimitedPerIp() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/v1/portal/annonces");
        when(request.getMethod()).thenReturn("GET");
        when(request.getHeader("X-Real-IP")).thenReturn("203.0.113.9");
        when(rateLimitService.tryConsumeForPortal("all", "203.0.113.9", 300, 0, 0))
                .thenReturn(true);

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(rateLimitService, never())
                .tryConsumeForPortal(eq("forms"), anyString(), anyInt(), anyInt(), anyInt());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void portalLeadFormHasItsOwnStricterLimit() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/v1/portal/leads");
        when(request.getMethod()).thenReturn("POST");
        when(request.getHeader("X-Real-IP")).thenReturn("203.0.113.9");
        when(rateLimitService.tryConsumeForPortal("all", "203.0.113.9", 300, 0, 0))
                .thenReturn(true);
        when(rateLimitService.tryConsumeForPortal("forms", "203.0.113.9", 5, 30, 0))
                .thenReturn(false);
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        expectRejected("IP address");
    }

    @Test
    void onlineLotReservationHasItsOwnLimit() throws Exception {
        when(request.getRequestURI())
                .thenReturn("/api/v1/portal/programmes/12/lots/34/reservations");
        when(request.getMethod()).thenReturn("POST");
        when(request.getHeader("X-Real-IP")).thenReturn("203.0.113.9");
        when(rateLimitService.tryConsumeForPortal("all", "203.0.113.9", 300, 0, 0))
                .thenReturn(true);
        when(rateLimitService.tryConsumeForPortal("lot-reservation", "203.0.113.9", 0, 3, 10))
                .thenReturn(true);

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(rateLimitService, never())
                .tryConsumeForPortal(eq("forms"), anyString(), anyInt(), anyInt(), anyInt());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void formsListCoversThePublicWriteEndpoints() {
        assertThat(RateLimitFilter.isPortalForm("POST", "/api/v1/portal/leads")).isTrue();
        assertThat(RateLimitFilter.isPortalForm("POST", "/api/v1/portal/assistant/handoff"))
                .isTrue();
        assertThat(RateLimitFilter.isPortalForm("GET", "/api/v1/portal/assistant/config"))
                .isFalse();
        // L'ouverture de la fenêtre a son compteur : elle ne prend rien sur les formulaires.
        assertThat(RateLimitFilter.isPortalForm("POST", "/api/v1/portal/assistant/conversations"))
                .isFalse();
        assertThat(
                        RateLimitFilter.isAssistantOpening(
                                "POST", "/api/v1/portal/assistant/conversations"))
                .isTrue();
        assertThat(
                        RateLimitFilter.isAssistantOpening(
                                "GET", "/api/v1/portal/assistant/conversations"))
                .isFalse();
        assertThat(RateLimitFilter.isPortalForm("POST", "/api/v1/portal/annonces/5/reports"))
                .isTrue();
        assertThat(RateLimitFilter.isPortalForm("POST", "/api/v1/portal/annonces/5/visits"))
                .isTrue();
        assertThat(RateLimitFilter.isPortalForm("POST", "/api/v1/portal/alerts")).isTrue();
        assertThat(RateLimitFilter.isPortalForm("POST", "/api/v1/portal/agency-requests")).isTrue();
        assertThat(
                        RateLimitFilter.isPortalForm(
                                "POST", "/api/v1/portal/referral/partner-applications"))
                .isTrue();
        assertThat(RateLimitFilter.isPortalForm("POST", "/api/v1/portal/owner/signup/start"))
                .isTrue();
        assertThat(RateLimitFilter.isPortalForm("GET", "/api/v1/portal/leads")).isFalse();
        assertThat(RateLimitFilter.isPortalForm("POST", "/api/v1/portal/espace-client/messages"))
                .isFalse();
    }

    @Test
    void publicApiKeyRoutesAreLeftToTheirOwnLimiter() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/public/v1/dossiers");

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(rateLimitService);
    }

    @Test
    void shouldSkipRateLimitingForNonApiEndpoints() throws Exception {
        when(request.getRequestURI()).thenReturn("/public-page");

        rateLimitFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(rateLimitService);
    }
}
