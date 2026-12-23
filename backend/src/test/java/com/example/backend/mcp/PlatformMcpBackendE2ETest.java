package com.example.backend.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceReport;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.platform.PlatformJournal;
import com.example.backend.platform.PlatformJournalEntry;
import com.example.backend.repository.AnnonceReportRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.oauth2.jwt.Jwt;

/** SF-29, lot 4 : la console Atlas en consultation (EX-MCP-009 à 011, CA-MCP-004). */
@BackendE2ETest
class PlatformMcpBackendE2ETest extends McpTestSupport {

    private static final String PLATFORM = MCP + "/platform";
    private static final String ORG = "ORG-MCP-PLATEFORME";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private OrganizationRepository organizations;
    @Autowired private AnnonceReportRepository reports;
    @Autowired private PlatformJournal journal;

    private Jwt.Builder staff(String role) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("mcp-platform")
                .header("alg", "none")
                .claim("azp", PlatformMcpController.CLIENT_ID)
                .audience(List.of(addresses.resource(true)))
                .claim("scope", "openid offline_access")
                .claim("sub", "atlas-" + role)
                .claim("name", "Équipe " + role)
                .claim("realm_access", Map.of("roles", List.of(role)))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300));
    }

    private List<String> tools(String role) throws Exception {
        List<String> names = new ArrayList<>();
        body(send(rpc(PLATFORM, "tools/list", "{}"), staff(role).build()))
                .path("result")
                .path("tools")
                .forEach(
                        t -> {
                            assertThat(t.path("annotations").path("readOnlyHint").asBoolean())
                                    .isTrue();
                            names.add(t.path("name").asText());
                        });
        return names;
    }

    private JsonNode read(String role, String tool, String arguments) throws Exception {
        return body(
                send(
                        rpc(
                                PLATFORM,
                                "tools/call",
                                "{\"name\":\"" + tool + "\",\"arguments\":" + arguments + "}"),
                        staff(role).build()));
    }

    private List<PlatformJournalEntry> journalled() {
        return journal.search(null, "MCP_PLATFORM_READ", PageRequest.of(0, 50)).getContent();
    }

    @Test
    void moderatorSeesOnlyHisThreeTools() throws Exception {
        assertThat(tools("MODERATOR"))
                .containsExactly("a_traiter", "verifications", "annonces_signalees");
        assertThat(tools("SUPER_ADMIN"))
                .containsExactly(
                        "a_traiter", "verifications", "annonces_signalees", "agences", "journal");
        assertThat(read("MODERATOR", "journal", "{}").path("error").path("code").asInt())
                .isEqualTo(-32602);
        assertThat(journalled()).isEmpty();
    }

    @Test
    void agencyAdminIsRefused() throws Exception {
        for (String role : List.of("ADMIN", "AGENT", "OWNER", "ACCOUNTANT")) {
            send(rpc(PLATFORM, "tools/list", "{}"), staff(role).build())
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("OAUTH_ROLE_REFUSED"));
        }
        mockMvc.perform(rpc(PLATFORM, "tools/list", "{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        org.hamcrest.Matchers.containsString(
                                                addresses.metadata(true))));
        mockMvc.perform(get(PLATFORM + "/.well-known/oauth-protected-resource"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resource").value(addresses.resource(true)));
    }

    /** Même un membre de l'équipe : une connexion d'agence n'ouvre pas la console. */
    @Test
    void agencyConnectionTokenIsRefused() throws Exception {
        Jwt agency = token(claude(ORG), "x", ALL, "SUPER_ADMIN").build();
        send(rpc(PLATFORM, "tools/list", "{}"), agency).andExpect(status().isUnauthorized());
        send(
                        rpc(PLATFORM, "tools/list", "{}"),
                        staff("SUPER_ADMIN").audience(List.of(addresses.resource(false))).build())
                .andExpect(status().isUnauthorized());
        send(
                        rpc(PLATFORM, "tools/list", "{}"),
                        staff("SUPER_ADMIN").claim("azp", "atlas-frontend").build())
                .andExpect(status().isUnauthorized());
    }

    @Test
    void platformTokenOpensNothingElse() throws Exception {
        Jwt token = staff("SUPER_ADMIN").build();
        send(rpc(MCP, "tools/list", "{}"), token).andExpect(status().isUnauthorized());
        for (String path :
                List.of("/api/v1/admin/todo", "/api/v1/admin/journal", "/api/v1/dossiers")) {
            send(get(path).header(TENANT_HEADER, ORG), token).andExpect(status().isForbidden());
        }
    }

    /** CA-MCP-004. */
    @Test
    void everyCallIsInTheJournalWithoutItsContent() throws Exception {
        read("SUPER_ADMIN", "agences", "{\"recherche\":\"SECRET-RECHERCHE\"}");
        read("MODERATOR", "a_traiter", "{}");
        read("MODERATOR", "annonces_signalees", "{\"vue\":\"INCONNUE\"}");
        assertThat(journalled())
                .extracting(PlatformJournalEntry::getTarget)
                .containsExactlyInAnyOrder("agences", "a_traiter", "annonces_signalees");
        assertThat(journalled())
                .allSatisfy(
                        e -> {
                            assertThat(e.getReason()).isNull();
                            assertThat(e.getOrgId()).isNull();
                            assertThat(e.getActorId()).startsWith("atlas-");
                        });
        assertThat(read("SUPER_ADMIN", "journal", "{}").toString())
                .doesNotContain("SECRET-RECHERCHE");
    }

    @Test
    void noToolReadsAgencyBusinessData() throws Exception {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(ORG);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence Visible");
        organizations.saveAndFlush(o);
        data.dossierBuilder()
                .withOrgId(ORG)
                .withLeadName("SECRET-CLIENT")
                .withLeadPhone("+212661999888")
                .persist();
        Annonce listing = data.annonceBuilder().withOrgId(ORG).withTitle("Bien signalé").persist();
        AnnonceReport report = new AnnonceReport();
        report.setAnnonceId(listing.getId());
        report.setOrgId(ORG);
        report.setReasonCode("FRAUD");
        report.setComment("Appelez-moi au 0661999888");
        report.setReporterEmail("temoin@example.com");
        report.setStatus(AnnonceReport.STATUS_OPEN);
        report.setCreatedAt(java.time.LocalDateTime.now());
        reports.saveAndFlush(report);

        assertThat(read("SUPER_ADMIN", "annonces_signalees", "{}").toString())
                .contains("Bien signalé", "[téléphone masqué]");
        assertThat(read("SUPER_ADMIN", "verifications", "{}").toString())
                .contains("/plateforme/moderation");
        assertThat(read("SUPER_ADMIN", "agences", "{\"recherche\":\"Agence Vis\"}").toString())
                .contains("Agence Visible");
        for (String tool :
                List.of("a_traiter", "verifications", "annonces_signalees", "agences", "journal")) {
            JsonNode answer = read("SUPER_ADMIN", tool, "{}");
            assertThat(answer.path("result").path("isError").asBoolean()).as(tool).isFalse();
            assertThat(answer.toString())
                    .as(tool)
                    .doesNotContain("SECRET-CLIENT")
                    .doesNotContain("661999888")
                    .doesNotContain("temoin@example.com");
        }
    }

    @Test
    void theTeamReadsWhatToPasteInTheConsole() throws Exception {
        for (String role : List.of("SUPER_ADMIN", "MODERATOR")) {
            mockMvc.perform(
                            get("/api/v1/admin/mcp")
                                    .header(TENANT_HEADER, "ORG-001")
                                    .with(asUser("ORG-001", "u", role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.serverUrl").value(addresses.resource(true)))
                    .andExpect(jsonPath("$.clientId").value("atlas-mcp-platform"));
        }
        mockMvc.perform(
                        get("/api/v1/admin/mcp")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "u", "ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Autowired private PlatformToolset toolset;

    /** Le jeu d'outils vérifie lui-même le rôle, en plus du filtre. */
    @Test
    void withoutATeamRoleTheToolsetGivesNothing() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        assertThat(toolset.list()).isEmpty();
        assertThat(toolset.call("verifications", Map.of()).isError()).isTrue();
    }
}
