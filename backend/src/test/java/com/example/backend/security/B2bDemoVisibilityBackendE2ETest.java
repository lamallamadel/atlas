package com.example.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.DossierCreateRequest;
import com.example.backend.dto.PortalLeadRequest;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Revue par rôle, SF-04 « Demandes de démo » : les demandes de démo (dossiers {@code
 * CRM_LEAD_B2B_DEMO}) sont les prospects de l'équipe Atlas. Elles vivent dans l'organisation de la
 * plateforme ({@code atlas.portal.platform-org-id}) et une agence cliente n'en crée ni n'en lit
 * jamais, quel que soit son rôle.
 *
 * <p>Ce test décrit la règle ; il a été écrit avant toute correction, pour échouer sur le code qui
 * laissait une agence créer et lire ses propres « demandes de démo » (et donc voir le menu).
 */
@BackendE2ETest
class B2bDemoVisibilityBackendE2ETest extends BaseBackendE2ETest {

    private static final String B2B = "CRM_LEAD_B2B_DEMO";

    /** Agence cliente (préfixe DEMO- : accès offert, pas de lecture seule pour abonnement). */
    private static final String AGENCY = "DEMO-AGENCE-B2B";

    @Value("${atlas.portal.platform-org-id:ORG-001}")
    private String platformOrg;

    @Autowired private JwtAuthenticationConverter jwtAuthenticationConverter;
    @Autowired private JdbcTemplate jdbcTemplate;

    /** Jeton comme en production : rôles du realm, rôles dérivés (PRO) par le convertisseur. */
    private RequestPostProcessor as(String org, String sub, String... realmRoles) {
        return request -> {
            Instant now = Instant.now();
            Jwt token =
                    Jwt.withTokenValue("token-" + sub)
                            .header("alg", "none")
                            .subject(sub)
                            .claim("org_id", org)
                            .claim("name", sub)
                            .claim("realm_access", Map.of("roles", List.of(realmRoles)))
                            .issuedAt(now)
                            .expiresAt(now.plusSeconds(3600))
                            .build();
            return jwt().jwt(token)
                    .authorities(j -> jwtAuthenticationConverter.convert(j).getAuthorities())
                    .postProcessRequest(request);
        };
    }

    private long demoDossiersIn(String org) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM dossier WHERE org_id = ? AND case_type = ?",
                Long.class,
                org,
                B2B);
    }

    private List<String> listedDemoNames(String org, RequestPostProcessor user) throws Exception {
        String body =
                mockMvc.perform(
                                get("/api/v1/dossiers")
                                        .param("caseType", B2B)
                                        .param("size", "200")
                                        .header(TENANT_HEADER, org)
                                        .with(user))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        List<String> names = new ArrayList<>();
        for (JsonNode d : objectMapper.readTree(body).get("content")) {
            names.add(d.get("leadName").asText());
        }
        return names;
    }

    /** Règle 1 : un membre d'agence ne peut pas créer de demande de démo dans son agence. */
    @ParameterizedTest(name = "agence, rôle {0} : création d''une demande de démo refusée")
    @ValueSource(strings = {"AGENT", "MANAGER", "ADMIN"})
    void agencyMemberCannotCreateDemoRequest(String role) throws Exception {
        DossierCreateRequest r = new DossierCreateRequest();
        r.setLeadName("Fausse démo " + role);
        r.setLeadPhone("+2126007100" + role.length());
        r.setCaseType(B2B);

        mockMvc.perform(
                        post("/api/v1/dossiers")
                                .header(TENANT_HEADER, AGENCY)
                                .with(as(AGENCY, "agence-" + role.toLowerCase(), role))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(r)))
                // Rôle non autorisé pour ce type de dossier : 403, rien d'écrit.
                .andExpect(status().isForbidden());

        assertThat(demoDossiersIn(AGENCY))
                .as("aucune demande de démo ne doit exister dans une agence cliente")
                .isZero();
    }

    /**
     * Règle 2 : la demande envoyée par la vitrine arrive chez l'équipe Atlas, qui la lit ; aucun
     * membre d'agence ne lit de demande de démo, même après avoir tenté d'en créer une.
     */
    @Test
    void vitrineDemoRequestReachesAtlasTeamOnly() throws Exception {
        PortalLeadRequest demande = new PortalLeadRequest();
        demande.setRequestType("DEMO");
        demande.setName("Agence Vitrine Revue");
        demande.setPhone("+212600710099");
        demande.setEmail("revue-demo@example.ma");
        demande.setMessage("Ville : Rabat");
        demande.setConsent(true);
        mockMvc.perform(
                        post("/api/v1/portal/leads")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(demande)))
                .andExpect(status().isCreated());

        // Une agence tente de se fabriquer une « demande de démo » (accepté par le code d'avant).
        DossierCreateRequest fausse = new DossierCreateRequest();
        fausse.setLeadName("Fausse démo agence");
        fausse.setLeadPhone("+212600710098");
        fausse.setCaseType(B2B);
        mockMvc.perform(
                post("/api/v1/dossiers")
                        .header(TENANT_HEADER, AGENCY)
                        .with(as(AGENCY, "agence-agent", "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(fausse)));

        // L'équipe Atlas (toute l'équipe, D-SF04 « Toute l'équipe ») voit la demande.
        assertThat(listedDemoNames(platformOrg, as(platformOrg, "atlas-commercial", "AGENT")))
                .contains("Agence Vitrine Revue");

        // Aucun membre d'agence ne lit de demande de démo, quel que soit son rôle.
        for (String role : List.of("AGENT", "MANAGER", "ADMIN", "ACCOUNTANT")) {
            MockHttpServletResponse response =
                    mockMvc.perform(
                                    get("/api/v1/dossiers")
                                            .param("caseType", B2B)
                                            .header(TENANT_HEADER, AGENCY)
                                            .with(as(AGENCY, "agence-lit-" + role, role)))
                            .andReturn()
                            .getResponse();
            int code = response.getStatus();
            String body = response.getContentAsString();
            // Refus (403) ou liste vide : les deux respectent la règle ; tout autre code est une
            // erreur, pas un succès.
            assertThat(code).as("rôle %s : code de la liste", role).isIn(200, 403);
            long visibles =
                    code == 200 ? objectMapper.readTree(body).get("totalElements").asLong() : 0;
            assertThat(visibles)
                    .as("rôle %s d'une agence : demandes de démo lisibles", role)
                    .isZero();
        }
    }
}
