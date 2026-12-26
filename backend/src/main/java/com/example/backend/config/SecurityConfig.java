package com.example.backend.config;

import com.example.backend.filter.ApiKeyAuthenticationFilter;
import com.example.backend.filter.CorrelationIdFilter;
import com.example.backend.filter.CsrfCookieFilter;
import com.example.backend.filter.PublicApiRateLimitFilter;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}")
    private String issuerUri;

    @Value("${app.security.jwt.jwk-set-uri:}")
    private String jwkSetUri;

    /**
     * Autorise le décodeur de jetons fictifs (tests, développement, démonstration). Désactivé par
     * défaut : sans émetteur réel et sans ce réglage, l'application refuse de démarrer.
     */
    @Value("${atlas.security.mock-auth-enabled:false}")
    private boolean mockAuthEnabled;

    @Value("${cors.allowed-origins:}")
    private String corsAllowedOrigins;

    @Value("${spring.profiles.active:}")
    private String activeProfiles;

    @Value("${app.security.csrf.enabled:true}")
    private boolean csrfEnabled;

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            CorrelationIdFilter correlationIdFilter,
            CsrfCookieFilter csrfCookieFilter,
            ApiKeyAuthenticationFilter apiKeyAuthenticationFilter,
            com.example.backend.mcp.McpAuthenticationFilter mcpAuthenticationFilter,
            ObjectProvider<com.example.backend.mcp.McpAuthenticationEntryPoint> mcpEntryPoint,
            PublicApiRateLimitFilter publicApiRateLimitFilter)
            throws Exception {

        http.cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .anonymous(Customizer.withDefaults());

        if (csrfEnabled) {
            CookieCsrfTokenRepository tokenRepository =
                    CookieCsrfTokenRepository.withHttpOnlyFalse();
            tokenRepository.setCookieName("XSRF-TOKEN");
            tokenRepository.setHeaderName("X-XSRF-TOKEN");

            CsrfTokenRequestAttributeHandler requestHandler =
                    new CsrfTokenRequestAttributeHandler();
            requestHandler.setCsrfRequestAttributeName("_csrf");

            http.csrf(
                            csrf ->
                                    csrf.csrfTokenRepository(tokenRepository)
                                            .csrfTokenRequestHandler(requestHandler)
                                            .ignoringRequestMatchers(
                                                    "/api/v1/webhooks/**",
                                                    "/api/public/v1/**",
                                                    "/api/public/mcp/**",
                                                    "/api/v1/portal/**",
                                                    "/api/v1/public/consent/**",
                                                    "/actuator/**",
                                                    "/swagger-ui/**",
                                                    "/api-docs/**",
                                                    "/v3/api-docs/**"))
                    .addFilterAfter(csrfCookieFilter, BasicAuthenticationFilter.class);
        } else {
            http.csrf(AbstractHttpConfigurer::disable);
        }

        http.headers(
                        headers ->
                                headers.contentSecurityPolicy(
                                                csp ->
                                                        csp.policyDirectives(
                                                                "default-src 'self'; "
                                                                        + "script-src 'self' 'nonce-{nonce}'; "
                                                                        + "style-src 'self' 'unsafe-inline'; "
                                                                        + "img-src 'self' data: https:; "
                                                                        + "font-src 'self' data:; "
                                                                        + "connect-src 'self'; "
                                                                        + "frame-ancestors 'none'; "
                                                                        + "base-uri 'self'; "
                                                                        + "form-action 'self'"))
                                        .frameOptions(frame -> frame.deny())
                                        .xssProtection(
                                                xss ->
                                                        xss.headerValue(
                                                                org.springframework.security.web
                                                                        .header.writers
                                                                        .XXssProtectionHeaderWriter
                                                                        .HeaderValue
                                                                        .ENABLED_MODE_BLOCK))
                                        .contentTypeOptions(Customizer.withDefaults())
                                        .httpStrictTransportSecurity(
                                                hsts ->
                                                        hsts.includeSubDomains(true)
                                                                .maxAgeInSeconds(31536000))
                                        .referrerPolicy(
                                                referrer ->
                                                        referrer.policy(
                                                                org.springframework.security.web
                                                                        .header.writers
                                                                        .ReferrerPolicyHeaderWriter
                                                                        .ReferrerPolicy
                                                                        .STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                                        .permissionsPolicy(
                                                permissions ->
                                                        permissions.policy(
                                                                "geolocation=(), microphone=(), camera=()")))
                .authorizeHttpRequests(
                        auth ->
                                auth.requestMatchers(HttpMethod.OPTIONS, "/**")
                                        .permitAll()
                                        .requestMatchers(
                                                "/actuator/health/**",
                                                "/actuator/info",
                                                "/actuator/prometheus")
                                        .permitAll()
                                        .requestMatchers("/actuator/**")
                                        .denyAll()
                                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html")
                                        .permitAll()
                                        .requestMatchers("/api-docs/**", "/v3/api-docs/**")
                                        .permitAll()
                                        .requestMatchers("/api/v1/webhooks/**")
                                        .permitAll()
                                        .requestMatchers("/api/v1/observability/health")
                                        .permitAll()
                                        .requestMatchers(
                                                "/api/public/v1/**",
                                                "/api/public/mcp/**",
                                                "/api/v1/portal/**",
                                                "/api/v1/public/consent/**")
                                        .permitAll()
                                        // Cas d'usage n°1 (ADR 0005) : un propriétaire n'a accès
                                        // qu'à son espace, et seul un propriétaire y a accès.
                                        .requestMatchers("/api/v1/owner/**")
                                        .access(SecurityConfig::ownerAccess)
                                        .requestMatchers("/api/**")
                                        .access(SecurityConfig::agencyApiAccess)
                                        .anyRequest()
                                        .permitAll())
                .oauth2ResourceServer(
                        oauth2 ->
                                oauth2.bearerTokenResolver(webhookAwareBearerTokenResolver())
                                        .authenticationEntryPoint(entryPoint(mcpEntryPoint))
                                        .jwt(
                                                jwt ->
                                                        jwt.decoder(jwtDecoder())
                                                                .jwtAuthenticationConverter(
                                                                        jwtAuthenticationConverter())))
                .addFilterBefore(apiKeyAuthenticationFilter, BasicAuthenticationFilter.class)
                .addFilterBefore(mcpAuthenticationFilter, ApiKeyAuthenticationFilter.class)
                .addFilterAfter(publicApiRateLimitFilter, ApiKeyAuthenticationFilter.class);

        return http.build();
    }

    /** Absent des tests en tranche web : l'entrée habituelle suffit alors. */
    private static org.springframework.security.web.AuthenticationEntryPoint entryPoint(
            ObjectProvider<com.example.backend.mcp.McpAuthenticationEntryPoint> mcp) {
        com.example.backend.mcp.McpAuthenticationEntryPoint found = mcp.getIfAvailable();
        return found != null ? found : new BearerTokenAuthenticationEntryPoint();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        List<String> origins = parseAllowedOrigins(corsAllowedOrigins, activeProfiles);

        boolean wildcard = origins.stream().anyMatch(o -> "*".equals(o));
        if (wildcard) {
            // Wildcard is incompatible with allowCredentials=true.
            // We keep it only for local experimentation and disable credentials.
            configuration.setAllowedOriginPatterns(List.of("*"));
            configuration.setAllowCredentials(false);
        } else {
            configuration.setAllowedOrigins(origins);
            configuration.setAllowCredentials(true);
        }

        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(
                List.of(
                        "Authorization",
                        "Content-Type",
                        "X-Org-Id",
                        "X-Correlation-Id",
                        "X-Conversation-Token",
                        "X-Client-Token",
                        "X-Client-Dossier",
                        "X-XSRF-TOKEN"));
        configuration.setExposedHeaders(
                List.of(
                        "Authorization",
                        "X-Org-Id",
                        "X-Correlation-Id",
                        "Retry-After",
                        "X-RateLimit-Limit-Type",
                        "X-RateLimit-Retry-After",
                        "X-XSRF-TOKEN"));

        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }

    /**
     * Ignore Bearer token extraction for webhook routes so permitAll() can apply. This avoids 401
     * on webhook callbacks without Authorization header.
     */
    private BearerTokenResolver webhookAwareBearerTokenResolver() {
        DefaultBearerTokenResolver delegate = new DefaultBearerTokenResolver();
        return request -> {
            String path = request.getRequestURI();
            if (path != null
                    && (path.startsWith("/api/v1/webhooks/")
                            || path.startsWith("/api/v1/public/consent/"))) {
                return null;
            }
            String token = delegate.resolve(request);
            // API publique : « Bearer » porte une clé d'API ou un jeton d'application (SF-28).
            // Seul un jeton (trois parties) passe par la validation des jetons ; une clé va au
            // filtre des clés.
            if (token != null
                    && path != null
                    && path.startsWith("/api/public/v1/")
                    && token.chars().filter(c -> c == '.').count() != 2) {
                return null;
            }
            return token;
        };
    }

    private static List<String> parseAllowedOrigins(String raw, String activeProfiles) {
        boolean isProd =
                activeProfiles != null
                        && Arrays.stream(activeProfiles.split(","))
                                .map(String::trim)
                                .anyMatch(p -> p.equalsIgnoreCase("prod"));

        if (raw == null || raw.isBlank()) {
            // In prod we do NOT assume defaults.
            if (isProd) {
                return List.of();
            }
            // Default dev origins.
            return List.of(
                    "http://localhost:4200",
                    "http://127.0.0.1:4200",
                    "http://localhost:3000",
                    "http://127.0.0.1:3000");
        }

        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .distinct()
                .toList();
    }

    /**
     * JWT decoder bean that supports both mock mode (for tests) and real OAuth2 JWT validation.
     *
     * <p><strong>Mock Mode:</strong> Activated when issuer-uri is null, blank, or "mock" AND {@code
     * atlas.security.mock-auth-enabled=true} (set by the dev, local, test and e2e mock profiles, or
     * explicitly through {@code ATLAS_SECURITY_MOCK_AUTH_ENABLED}). Without a real issuer and
     * without that flag the application refuses to start, so a production server can never fall
     * back silently to accepting forged tokens.
     *
     * <p>In mock mode, the decoder:
     *
     * <ul>
     *   <li>Accepts most token strings and returns a valid JWT with test claims
     *   <li>Rejects tokens starting with "eyJ" (real JWT format) to simulate signature validation
     *       failures
     *   <li>Rejects tokens containing "invalid" to allow testing of error handling
     *   <li>Always accepts tokens starting with "mock-" regardless of other patterns
     *   <li>Extracts org_id from token format "mock-token-{orgId}" and includes it in JWT claims
     * </ul>
     *
     * <p><strong>Real Mode:</strong> When issuer-uri is set to a real IdP URL.
     *
     * <p>Uses NimbusJwtDecoder with full JWT signature validation and issuer/timestamp checks.
     */
    @Bean
    public JwtDecoder jwtDecoder() {
        // For tests/local runs without a real IdP:
        if (isMockIssuer(issuerUri)) {
            if (!mockAuthEnabled) {
                throw new IllegalStateException(
                        "Aucun émetteur JWT configuré (spring.security.oauth2.resourceserver.jwt"
                                + ".issuer-uri) et jetons fictifs non autorisés. Renseignez"
                                + " OAUTH2_ISSUER_URI (Keycloak) ou, pour une démonstration"
                                + " uniquement, ATLAS_SECURITY_MOCK_AUTH_ENABLED=true.");
            }
            return token -> {
                // Reject tokens that look like malformed JWTs or explicitly invalid patterns
                if (token == null || token.isBlank()) {
                    throw new org.springframework.security.oauth2.jwt.BadJwtException(
                            "Token cannot be blank");
                }

                // Comptes de démonstration (page de connexion, seed db/demo) :
                // "mock-demo-<en-tête>.<charge utile>.<signature>" — la charge utile donne sub,
                // rôles, org_id et nom. Mode mock uniquement (issuer vide ou "mock").
                if (token.startsWith(MOCK_DEMO_PREFIX)) {
                    return demoJwt(token);
                }

                // Handle expired tokens by returning a JWT with past expiration time
                // This allows Spring Security's JwtTimestampValidator to reject with 401
                if (token.contains("expired")) {
                    throw new org.springframework.security.oauth2.jwt.BadJwtException(
                            "JWT expired");
                }

                // Reject tokens that start with "eyJ" (base64 encoded JWT header) but are not
                // from
                // our mock
                // This simulates rejection of real JWT tokens with invalid signatures
                try {
                    if (token.startsWith("eyJ") && !token.startsWith("mock-")) {
                        throw new org.springframework.security.oauth2.jwt.JwtException(
                                "Invalid JWT signature");
                    }
                } catch (Exception e) {
                    throw new org.springframework.security.oauth2.jwt.BadJwtException(
                            "Invalid JWT: " + e.getMessage(), e);
                }

                // Reject tokens explicitly marked as invalid
                try {
                    if (token.contains("invalid") && !token.startsWith("mock-")) {
                        throw new org.springframework.security.oauth2.jwt.BadJwtException(
                                "Invalid JWT token");
                    }
                } catch (Exception e) {
                    throw new org.springframework.security.oauth2.jwt.BadJwtException(
                            "Invalid JWT: " + e.getMessage(), e);
                }

                // Extract org_id from token if present (format: "mock-token-ORG-XXX")
                String orgId = null;
                if (token.startsWith("mock-token-")) {
                    String[] parts = token.split("-", 3);
                    if (parts.length >= 3) {
                        orgId = parts[2];
                    }
                }
                // Boutons « Mock admin » et « Connexion simulée » de la page de connexion :
                // « mock-<en-tête>.<charge utile>.<signature> », agence et compte dans la charge
                // utile. Sans agence, chaque écran serait refusé (403 ORG_CLAIM_MISSING).
                Map<String, Object> loginPagePayload = loginPageMockPayload(token);
                if (orgId == null
                        && loginPagePayload.get("org_id") instanceof String payloadOrg
                        && !payloadOrg.isBlank()) {
                    orgId = payloadOrg;
                }
                String subject =
                        loginPagePayload.get("sub") instanceof String payloadSub
                                        && !payloadSub.isBlank()
                                ? payloadSub
                                : "test-user";

                // Parse role from token: mock-role-pro-token → PRO, role-agent → AGENT,
                // role-manager → MANAGER, mock-role-user-token → USER,
                // default → ADMIN
                List<String> roles;
                if (token.contains("role-pro")) {
                    roles = List.of("PRO");
                } else if (token.contains("role-agent")) {
                    roles = List.of("AGENT");
                } else if (token.contains("role-manager")) {
                    roles = List.of("MANAGER");
                } else if (token.contains("role-user")) {
                    roles = List.of("USER");
                } else {
                    roles = List.of("ADMIN");
                }

                // Accept valid mock tokens
                var jwtBuilder =
                        Jwt.withTokenValue(token)
                                .header("alg", "none")
                                .claim("sub", subject)
                                .claim("roles", roles)
                                .claim("realm_access", Map.of("roles", roles))
                                .issuedAt(Instant.now())
                                .expiresAt(Instant.now().plusSeconds(3600));

                // Add org_id claim if extracted from token
                if (orgId != null) {
                    jwtBuilder.claim("org_id", orgId);
                }

                return jwtBuilder.build();
            };
        }

        final String effectiveJwkSetUri =
                (jwkSetUri == null || jwkSetUri.isBlank())
                        ? issuerUri.replaceAll("/+$", "") + "/protocol/openid-connect/certs"
                        : jwkSetUri;

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(effectiveJwkSetUri).build();

        // Validate issuer even if we use a custom JWK Set URI (useful in Docker where
        // localhost is
        // not reachable).
        OAuth2TokenValidator<Jwt> withIssuer = JwtValidators.createDefaultWithIssuer(issuerUri);
        OAuth2TokenValidator<Jwt> withTimestamp = new JwtTimestampValidator();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(withIssuer, withTimestamp));

        return decoder;
    }

    static boolean isMockIssuer(String issuer) {
        return issuer == null || issuer.isBlank() || issuer.equalsIgnoreCase("mock");
    }

    static final String MOCK_DEMO_PREFIX = "mock-demo-";

    /**
     * Charge utile JSON d'un jeton « mock-&lt;en-tête&gt;.&lt;charge utile&gt;.&lt;signature&gt; »
     * (page de connexion, mode mock). Vide si le jeton n'a pas cette forme ou ne se lit pas : les
     * autres jetons fictifs (« mock-token-ORG1 », « mock-role-pro-token »…) restent acceptés tels
     * quels.
     */
    static Map<String, Object> loginPageMockPayload(String token) {
        if (token == null || !token.startsWith("mock-") || token.startsWith(MOCK_DEMO_PREFIX)) {
            return Map.of();
        }
        String[] parts = token.substring("mock-".length()).split("\\.");
        if (parts.length != 3) {
            return Map.of();
        }
        try {
            byte[] json =
                    java.util.Base64.getUrlDecoder()
                            .decode(parts[1].replace('+', '-').replace('/', '_'));
            Map<String, Object> payload = DEMO_PAYLOAD_READER.readValue(json, DEMO_PAYLOAD_TYPE);
            return payload == null ? Map.of() : payload;
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static final java.util.Set<String> DEMO_CLAIMS =
            java.util.Set.of(
                    "sub",
                    "org_id",
                    "name",
                    "given_name",
                    "family_name",
                    "preferred_username",
                    "email",
                    "phone_number");

    private static final com.fasterxml.jackson.databind.ObjectMapper DEMO_PAYLOAD_READER =
            new com.fasterxml.jackson.databind.ObjectMapper();
    private static final com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>
            DEMO_PAYLOAD_TYPE = new com.fasterxml.jackson.core.type.TypeReference<>() {};

    /** Jeton de démonstration : claims lus dans la charge utile JSON (base64url). */
    static Jwt demoJwt(String token) {
        String[] parts = token.substring(MOCK_DEMO_PREFIX.length()).split("\\.");
        if (parts.length != 3) {
            throw new org.springframework.security.oauth2.jwt.BadJwtException("Invalid demo token");
        }
        Map<String, Object> payload;
        try {
            byte[] json =
                    java.util.Base64.getUrlDecoder()
                            .decode(parts[1].replace('+', '-').replace('/', '_'));
            payload = DEMO_PAYLOAD_READER.readValue(json, DEMO_PAYLOAD_TYPE);
        } catch (Exception e) {
            throw new org.springframework.security.oauth2.jwt.BadJwtException(
                    "Invalid demo token payload", e);
        }
        Object sub = payload.get("sub");
        if (!(sub instanceof String s) || s.isBlank()) {
            throw new org.springframework.security.oauth2.jwt.BadJwtException(
                    "Demo token without sub");
        }
        List<String> roles =
                payload.get("roles") instanceof List<?> list
                        ? list.stream().map(String::valueOf).toList()
                        : List.of();
        var builder =
                Jwt.withTokenValue(token)
                        .header("alg", "none")
                        .claim("roles", roles)
                        .claim("realm_access", Map.of("roles", roles))
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(8 * 3600));
        for (String claim : DEMO_CLAIMS) {
            if (payload.get(claim) instanceof String v && !v.isBlank()) {
                builder.claim(claim, v);
            }
        }
        return builder.build();
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();

        // IMPORTANT: this must NOT be a @Bean, otherwise MVC may try to register it
        converter.setJwtGrantedAuthoritiesConverter(jwtGrantedAuthoritiesConverter());

        return converter;
    }

    /**
     * Not a Spring bean on purpose. If it is a bean, Spring MVC may try to register it as a web
     * Converter and crash at startup.
     */
    private Converter<Jwt, Collection<GrantedAuthority>> jwtGrantedAuthoritiesConverter() {
        return jwt ->
                extractRoles(jwt).stream()
                        .flatMap(role -> toAuthorities(role).stream())
                        .distinct()
                        .collect(Collectors.toList());
    }

    /**
     * Rôles d'agence (ADR étape 6) : {@code AGENT} et l'ancien {@code PRO} sont équivalents, et un
     * {@code MANAGER} est aussi membre de l'agence. Les deux reçoivent donc {@code ROLE_PRO}, ce
     * qui garde valables les {@code hasAnyRole('ADMIN','PRO')} existants ; les droits fins sont
     * décidés par {@link com.example.backend.security.AccessPolicy}.
     */
    static List<GrantedAuthority> toAuthorities(String role) {
        if (role == null || role.isBlank()) {
            return List.of(new SimpleGrantedAuthority("ROLE_USER"));
        }
        // Keycloak peut nommer un rôle « admin » ou « ROLE_ADMIN » : même autorité que « ADMIN ».
        String name = role.trim().toUpperCase(java.util.Locale.ROOT);
        if (name.startsWith("ROLE_")) {
            name = name.substring("ROLE_".length());
        }
        if (name.isEmpty()) {
            return List.of(new SimpleGrantedAuthority("ROLE_USER"));
        }
        return switch (name) {
            case "PRO", "AGENT" ->
                    List.of(
                            new SimpleGrantedAuthority("ROLE_AGENT"),
                            new SimpleGrantedAuthority("ROLE_PRO"));
            case "MANAGER" ->
                    List.of(
                            new SimpleGrantedAuthority("ROLE_MANAGER"),
                            new SimpleGrantedAuthority("ROLE_PRO"));
            default -> List.of(new SimpleGrantedAuthority("ROLE_" + name));
        };
    }

    /** {@code /api/**} : connecté, pas propriétaire, et dans sa liste s'il est comptable seul. */
    static org.springframework.security.authorization.AuthorizationDecision agencyApiAccess(
            java.util.function.Supplier<
                            ? extends org.springframework.security.core.Authentication>
                    authentication,
            org.springframework.security.web.access.intercept.RequestAuthorizationContext
                    context) {
        org.springframework.security.core.Authentication auth = authentication.get();
        return new org.springframework.security.authorization.AuthorizationDecision(
                isAuthenticatedNonOwner(auth)
                        && !isApplicationToken(auth)
                        && accountantMayOpen(auth, context.getRequest()));
    }

    /** {@code /api/v1/owner/**} : le propriétaire lui-même, jamais une application en son nom. */
    static org.springframework.security.authorization.AuthorizationDecision ownerAccess(
            java.util.function.Supplier<
                            ? extends org.springframework.security.core.Authentication>
                    authentication,
            org.springframework.security.web.access.intercept.RequestAuthorizationContext
                    context) {
        org.springframework.security.core.Authentication auth = authentication.get();
        return new org.springframework.security.authorization.AuthorizationDecision(
                auth != null
                        && auth.isAuthenticated()
                        && !isApplicationToken(auth)
                        && auth.getAuthorities().stream()
                                .anyMatch(a -> "ROLE_OWNER".equals(a.getAuthority())));
    }

    /**
     * Jeton délivré à une application tierce (SF-28) : ses portées ne sont contrôlées que sur
     * l'API publique. Ailleurs, il aurait tous les droits du membre.
     */
    static boolean isApplicationToken(
            org.springframework.security.core.Authentication authentication) {
        return authentication
                        instanceof
                        org.springframework.security.oauth2.server.resource.authentication
                                        .JwtAuthenticationToken
                                jwt
                && (com.example.backend.oauthapps.OAuthCallerResolver.appClientId(jwt).isPresent()
                        || com.example.backend.oauthapps.OAuthCallerResolver.assistantClientId(jwt)
                                .isPresent());
    }

    /**
     * Le comptable seul (SF-25) n'ouvre que la comptabilité et son compte ; les autres comptes ne
     * sont pas concernés.
     */
    static boolean accountantMayOpen(
            org.springframework.security.core.Authentication authentication,
            jakarta.servlet.http.HttpServletRequest request) {
        if (!com.example.backend.security.AccountantScope.isAccountantOnly(authentication)) {
            return true;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return com.example.backend.security.AccountantScope.allows(path);
    }

    /** Authentifié, et pas un compte propriétaire (qui n'a accès qu'à /api/v1/owner/**). */
    static boolean isAuthenticatedNonOwner(
            org.springframework.security.core.Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication
                        instanceof
                        org.springframework.security.authentication.AnonymousAuthenticationToken) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .noneMatch(a -> "ROLE_OWNER".equals(a.getAuthority()));
    }

    /**
     * Rôles du jeton, lus aux mêmes endroits que l'interface ({@code AuthService.getUserRoles}) :
     * rôles du realm ({@code realm_access.roles}), claim {@code roles}, et rôles du client qui a
     * demandé le jeton ({@code resource_access[azp].roles}). Sans cet alignement, un rôle donné au
     * client dans Keycloak ouvrait l'écran côté interface et le backend répondait 403.
     */
    static Collection<String> extractRoles(Jwt jwt) {
        java.util.LinkedHashSet<String> roles = new java.util.LinkedHashSet<>();
        Object realmAccess = jwt.getClaim("realm_access");
        if (realmAccess instanceof Map<?, ?> realm) {
            addRoles(roles, realm.get("roles"));
        }
        addRoles(roles, jwt.getClaim("roles"));
        String clientId = jwt.getClaimAsString("azp");
        Object resourceAccess = jwt.getClaim("resource_access");
        if (clientId != null && resourceAccess instanceof Map<?, ?> resources) {
            Object client = resources.get(clientId);
            if (client instanceof Map<?, ?> clientAccess) {
                addRoles(roles, clientAccess.get("roles"));
            }
        }
        return roles;
    }

    private static void addRoles(Collection<String> into, Object claim) {
        if (claim instanceof Collection<?> c) {
            for (Object role : c) {
                if (role instanceof String s && !s.isBlank()) {
                    into.add(s);
                }
            }
        } else if (claim instanceof String s && !s.isBlank()) {
            into.add(s);
        }
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
