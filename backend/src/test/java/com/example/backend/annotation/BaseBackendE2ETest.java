package com.example.backend.annotation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.exception.ProblemDetail;
import com.example.backend.invariants.DataInvariants;
import com.example.backend.invariants.SkipDataInvariants;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.TestInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

public abstract class BaseBackendE2ETest {

    protected static final String TENANT_HEADER = "X-Org-Id";
    protected static final String CORRELATION_ID_HEADER = "X-Correlation-Id";

    @Autowired(required = false)
    protected TestRestTemplate restTemplate;

    @Autowired protected MockMvc mockMvc;

    @Autowired protected ObjectMapper objectMapper;

    @Autowired(required = false)
    private JdbcTemplate invariantsJdbc;

    @Autowired(required = false)
    private JwtAuthenticationConverter jwtAuthenticationConverter;

    @PersistenceContext private EntityManager invariantsEntityManager;

    /**
     * Après chaque test, les règles de cohérence des données ({@link DataInvariants}) doivent
     * toutes tenir sur ce que le test a écrit (avant le rollback). Un test qui fabrique une donnée
     * incohérente exprès le dit avec {@link SkipDataInvariants}.
     */
    @AfterEach
    void checkDataInvariants(TestInfo info) {
        if (invariantsJdbc == null || skipsInvariants(info)) {
            return;
        }
        try {
            invariantsEntityManager.flush();
        } catch (RuntimeException notFlushable) {
            // Transaction déjà en échec (exception attendue par le test) : rien de fiable à lire.
            return;
        }
        List<DataInvariants.Violation> violations = new DataInvariants(invariantsJdbc).check();
        assertThat(violations)
                .as("Données incohérentes laissées par %s", info.getDisplayName())
                .isEmpty();
    }

    private static boolean skipsInvariants(TestInfo info) {
        boolean onClass =
                info.getTestClass()
                        .map(c -> c.isAnnotationPresent(SkipDataInvariants.class))
                        .orElse(false);
        boolean onMethod =
                info.getTestMethod()
                        .map((Method m) -> m.isAnnotationPresent(SkipDataInvariants.class))
                        .orElse(false);
        return onClass || onMethod;
    }

    /**
     * Utilisateur authentifié comme en production : les droits sont calculés par le convertisseur
     * de l'application ({@code SecurityConfig}), qui donne par exemple {@code ROLE_PRO} aux agents
     * et aux managers. À préférer à {@link #jwtAs} pour tester des droits.
     */
    protected RequestPostProcessor asUser(String orgId, String subject, String... realmRoles) {
        Jwt token = createMockJwt(orgId, subject, realmRoles);
        if (jwtAuthenticationConverter == null) {
            return jwtAs(orgId, subject, realmRoles);
        }
        return jwt().jwt(token)
                .authorities(j -> jwtAuthenticationConverter.convert(j).getAuthorities());
    }

    protected HttpHeaders buildHeaders(String tenantId, String correlationId) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(TENANT_HEADER, tenantId);
        headers.set(CORRELATION_ID_HEADER, correlationId);
        return headers;
    }

    protected HttpHeaders buildHeaders(String tenantId) {
        return buildHeaders(tenantId, "test-correlation-id");
    }

    protected HttpHeaders buildHeadersWithAuth(
            String tenantId, String correlationId, String bearerToken) {
        HttpHeaders headers = buildHeaders(tenantId, correlationId);
        headers.setBearerAuth(bearerToken);
        return headers;
    }

    protected HttpHeaders buildHeadersWithAuth(String tenantId, String bearerToken) {
        return buildHeadersWithAuth(tenantId, "test-correlation-id", bearerToken);
    }

    /**
     * Roles used by {@link #withTenantHeaders} for OAuth2 Resource Server / MockMvc. Override in a
     * test class when {@code @WithMockUser} listed multiple roles (e.g. PRO + ADMIN).
     */
    protected String[] e2eJwtRoles() {
        return new String[] {"PRO"};
    }

    protected <T extends MockHttpServletRequestBuilder> T withTenantHeaders(
            T builder, String tenantId, String correlationId) {
        builder.header(TENANT_HEADER, tenantId);
        builder.header(CORRELATION_ID_HEADER, correlationId);
        builder.with(jwtWithRoles(tenantId, e2eJwtRoles()));
        return builder;
    }

    protected <T extends MockHttpServletRequestBuilder> T withTenantHeaders(
            T builder, String tenantId) {
        return withTenantHeaders(builder, tenantId, "test-correlation-id");
    }

    protected void assertProblemDetail(
            ResultActions resultActions, int expectedStatus, String expectedDetail)
            throws Exception {
        resultActions
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.detail").value(expectedDetail));
    }

    protected void assertProblemDetailContains(
            ResultActions resultActions, int expectedStatus, String detailSubstring)
            throws Exception {
        resultActions
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.detail").exists());

        String responseContent = resultActions.andReturn().getResponse().getContentAsString();
        ProblemDetail problemDetail = objectMapper.readValue(responseContent, ProblemDetail.class);
        assertThat(problemDetail.getDetail()).contains(detailSubstring);
    }

    protected void assertProblemDetail(ResultActions resultActions, int expectedStatus)
            throws Exception {
        resultActions
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.detail").exists());
    }

    /**
     * Creates a mock JWT token for testing with the specified organization ID. The JWT includes
     * necessary claims for authentication and authorization.
     *
     * @param orgId The organization ID to include in the JWT claims
     * @return A mock JWT token
     */
    protected Jwt createMockJwt(String orgId) {
        return createMockJwt(orgId, "test-user", "ADMIN");
    }

    /**
     * Creates a mock JWT token for testing with specified organization ID, subject, and roles. The
     * JWT includes necessary claims for authentication and authorization.
     *
     * @param orgId The organization ID to include in the JWT claims
     * @param subject The subject (user ID) to include in the JWT
     * @param roles The roles to assign to the user
     * @return A mock JWT token
     */
    protected Jwt createMockJwt(String orgId, String subject, String... roles) {
        List<String> rolesList = Arrays.asList(roles);
        return Jwt.withTokenValue("mock-token-" + orgId)
                .header("alg", "none")
                .claim("sub", subject)
                .claim("org_id", orgId)
                .claim("roles", rolesList)
                .claim("realm_access", Map.of("roles", rolesList))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
    }

    protected RequestPostProcessor jwtWithRoles(String orgId, String... roles) {
        return jwtAs(orgId, "test-user", roles);
    }

    /** Comme {@link #jwtWithRoles} pour un utilisateur précis ({@code sub}). */
    protected RequestPostProcessor jwtAs(String orgId, String subject, String... roles) {
        String[] effectiveRoles =
                (roles == null || roles.length == 0) ? new String[] {"ADMIN"} : roles;
        List<GrantedAuthority> authorities =
                Arrays.stream(effectiveRoles)
                        .filter(role -> role != null && !role.isBlank())
                        .map(role -> role.startsWith("ROLE_") ? role : "ROLE_" + role)
                        .map(SimpleGrantedAuthority::new)
                        .map(authority -> (GrantedAuthority) authority)
                        .toList();

        return jwt().jwt(createMockJwt(orgId, subject, effectiveRoles)).authorities(authorities);
    }
}
