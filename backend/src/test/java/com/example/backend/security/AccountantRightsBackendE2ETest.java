package com.example.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * SF-25 § 7, D-CPT-12 : le comptable d'une agence n'ouvre que son compte et la comptabilité. Le
 * balayage passe sur toutes les routes de l'application, avec le vrai convertisseur de jeton : une
 * nouvelle route lui est fermée sans rien écrire, sauf si {@link AccountantScope} l'ouvre.
 */
@BackendE2ETest
class AccountantRightsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-001";

    /** Ouvertes à tous ou à un autre espace : le balayage ne les concerne pas. */
    private static final List<String> NOT_AGENCY =
            List.of(
                    "/api/public/",
                    "/api/v1/portal/",
                    "/api/v1/public/consent/",
                    "/api/v1/webhooks/",
                    "/api/v1/owner/",
                    "/api/v1/observability/health");

    @Autowired private com.example.backend.service.NotificationService notifications;
    @Autowired private JwtAuthenticationConverter jwtAuthenticationConverter;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    /** Jeton avec ces rôles de realm, converti comme en production. */
    private RequestPostProcessor as(String sub, String... realmRoles) {
        Instant now = Instant.now();
        var token =
                org.springframework.security.oauth2.jwt.Jwt.withTokenValue("token-" + sub)
                        .header("alg", "none")
                        .subject(sub)
                        .claim("org_id", ORG)
                        .claim("name", sub)
                        .claim("realm_access", Map.of("roles", List.of(realmRoles)))
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(3600))
                        .build();
        return jwt().jwt(token)
                .authorities(j -> jwtAuthenticationConverter.convert(j).getAuthorities());
    }

    private MockHttpServletRequestBuilder org(MockHttpServletRequestBuilder b) {
        return b.header("X-Org-Id", ORG);
    }

    @Test
    void accountantOpensItsAccountAndTheSubscriptionState() throws Exception {
        RequestPostProcessor accountant = as("compta-1", "ACCOUNTANT");

        mockMvc.perform(org(get("/api/v1/me")).with(accountant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboarding.pending").isEmpty());
        mockMvc.perform(org(get("/api/v1/billing/status")).with(accountant))
                .andExpect(status().isOk());
        mockMvc.perform(org(get("/api/v1/features")).with(accountant)).andExpect(status().isOk());
        mockMvc.perform(org(get("/api/v1/user/preferences")).with(accountant))
                .andExpect(status().isOk());
        // Les préférences d'un autre membre restent fermées.
        mockMvc.perform(org(get("/api/v1/user/preferences/by-user/agent-1")).with(accountant))
                .andExpect(status().isForbidden());
    }

    @Test
    void accountantIsRefusedEverywhereElse() throws Exception {
        RequestPostProcessor accountant = as("compta-1", "ACCOUNTANT");
        // Témoin : la même route est ouverte à un agent, le refus vient donc bien du rôle.
        mockMvc.perform(org(get("/api/v1/dossiers")).with(as("agent-1", "AGENT")))
                .andExpect(status().isOk());

        Set<String> routes = new TreeSet<>();
        mappings.getHandlerMethods()
                .forEach(
                        (info, method) -> {
                            Set<RequestMethod> verbs = info.getMethodsCondition().getMethods();
                            String verb =
                                    verbs.isEmpty() ? "GET" : verbs.iterator().next().name();
                            for (String path : info.getPatternValues()) {
                                String concrete = path.replaceAll("\\{[^}]+}", "1");
                                if (concrete.startsWith("/api/")
                                        && NOT_AGENCY.stream().noneMatch(concrete::startsWith)
                                        && !AccountantScope.allows(concrete)) {
                                    routes.add(verb + " " + concrete);
                                }
                            }
                        });
        assertThat(routes).hasSizeGreaterThan(300);

        Set<String> open = new TreeSet<>();
        for (String route : routes) {
            String[] parts = route.split(" ", 2);
            int code =
                    mockMvc.perform(
                                    org(request(HttpMethod.valueOf(parts[0]), parts[1]))
                                            .with(accountant)
                                            .with(csrf())
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content("{}"))
                            .andReturn()
                            .getResponse()
                            .getStatus();
            if (code != 403) {
                open.add(route + " → " + code);
            }
        }
        assertThat(open).as("routes ouvertes au comptable").isEmpty();
    }

    /** Ses alertes comptables, jamais celles de l'équipe ni d'un collègue. */
    @Test
    void accountantReadsItsOwnAlertsOnly() throws Exception {
        RequestPostProcessor accountant = as("compta-1", "ACCOUNTANT");
        com.example.backend.entity.NotificationEntity mine =
                notifications.createInAppNotification(
                        ORG, null, "compta-1", "Envoi à traiter", "m", "/pro/comptabilite");
        com.example.backend.entity.NotificationEntity team =
                notifications.createInAppNotification(
                        ORG,
                        null,
                        com.example.backend.service.NotificationService.TEAM,
                        "Nouveau client",
                        "m",
                        null);

        mockMvc.perform(org(get("/api/v1/ping")).with(accountant)).andExpect(status().isOk());
        mockMvc.perform(org(get("/api/v1/notifications")).with(accountant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(mine.getId()));
        mockMvc.perform(org(get("/api/v1/notifications?type=EMAIL")).with(accountant))
                .andExpect(jsonPath("$.content").isEmpty());
        mockMvc.perform(org(get("/api/v1/notifications/unread-count")).with(accountant))
                .andExpect(jsonPath("$").value(1));
        mockMvc.perform(org(get("/api/v1/notifications/" + team.getId())).with(accountant))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        org(request(
                                        HttpMethod.PATCH,
                                        "/api/v1/notifications/" + mine.getId() + "/read"))
                                .with(accountant))
                .andExpect(status().isOk());
        for (String path : List.of("/api/v1/notifications", "/api/v1/notifications/in-app")) {
            mockMvc.perform(
                            org(post(path))
                                    .with(accountant)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            "{\"type\":\"EMAIL\",\"recipient\":\"x@y.ma\","
                                                    + "\"templateId\":\"t\",\"variables\":{},"
                                                    + "\"subject\":\"s\",\"message\":\"m\"}"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void onlyTheAdminInvitesAnAccountant() throws Exception {
        String accountant =
                "{\"email\":\"compta@example.com\",\"firstName\":\"C\",\"lastName\":\"D\","
                        + "\"role\":\"ACCOUNTANT\"}";
        mockMvc.perform(
                        org(post("/api/v1/users/invite"))
                                .with(as("manager-1", "MANAGER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(accountant))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        org(post("/api/v1/users/invite"))
                                .with(as("admin-1", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(accountant.replace("ACCOUNTANT", "CAISSIER")))
                .andExpect(status().isBadRequest());
    }
}
