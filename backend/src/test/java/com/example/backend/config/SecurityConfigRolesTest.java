package com.example.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

/** Lecture des rôles Keycloak : PRO et AGENT équivalents, MANAGER membre de l'agence. */
class SecurityConfigRolesTest {

    private static java.util.List<String> names(String role) {
        return SecurityConfig.toAuthorities(role).stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
    }

    @Test
    void agentAndPro_areEquivalent() {
        assertThat(names("AGENT")).containsExactlyInAnyOrder("ROLE_AGENT", "ROLE_PRO");
        assertThat(names("PRO")).containsExactlyInAnyOrder("ROLE_AGENT", "ROLE_PRO");
    }

    @Test
    void manager_isAlsoAgencyMember() {
        assertThat(names("MANAGER")).containsExactlyInAnyOrder("ROLE_MANAGER", "ROLE_PRO");
    }

    @Test
    void accountant_isNotAFieldMember() {
        // SF-25 : pas de ROLE_PRO, donc aucun « hasAnyRole('ADMIN','PRO') » ne lui est ouvert.
        assertThat(names("ACCOUNTANT")).containsExactly("ROLE_ACCOUNTANT");
    }

    @Test
    void otherRoles_unchanged() {
        assertThat(names("ADMIN")).containsExactly("ROLE_ADMIN");
        assertThat(names("super_admin")).containsExactly("ROLE_SUPER_ADMIN");
        assertThat(names("")).containsExactly("ROLE_USER");
    }

    @Test
    void keycloakSpellings_areTheSameRole() {
        // « admin », « ROLE_ADMIN » et « ADMIN » : même autorité, comme côté interface.
        assertThat(names("admin")).containsExactly("ROLE_ADMIN");
        assertThat(names("ROLE_ADMIN")).containsExactly("ROLE_ADMIN");
        assertThat(names(" role_manager ")).containsExactlyInAnyOrder("ROLE_MANAGER", "ROLE_PRO");
        assertThat(names("ROLE_")).containsExactly("ROLE_USER");
    }

    @Test
    void rolesAreReadFromRealmRolesClaimAndRequestingClient() {
        org.springframework.security.oauth2.jwt.Jwt jwt =
                org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .claim(
                                "realm_access",
                                java.util.Map.of("roles", java.util.List.of("AGENT")))
                        .claim("roles", java.util.List.of("MANAGER"))
                        .claim("azp", "atlas-frontend")
                        .claim(
                                "resource_access",
                                java.util.Map.of(
                                        "atlas-frontend",
                                        java.util.Map.of("roles", java.util.List.of("ADMIN")),
                                        "other-client",
                                        java.util.Map.of(
                                                "roles", java.util.List.of("SUPER_ADMIN"))))
                        .build();
        assertThat(SecurityConfig.extractRoles(jwt))
                .containsExactlyInAnyOrder("AGENT", "MANAGER", "ADMIN");
    }
}
