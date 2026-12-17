package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * SF-26, EX-PLT-010 : l'équipe Atlas ne lit une agence que par un accès ouvert, motivé, limité dans
 * le temps et en lecture seule.
 */
@BackendE2ETest
class SupportAccessBackendE2ETest extends BaseBackendE2ETest {

    private static final String SUPPORT = "/api/v1/admin/support-access";
    private static final String PLATFORM = "supp-plateforme";
    private static final String A = "supp-agence-a";
    private static final String B = "supp-agence-b";

    @Autowired private OrganizationRepository organizations;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private PlatformJournal journal;
    @Autowired private JdbcTemplate jdbc;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager em;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @BeforeEach
    void agencies() {
        for (String orgId : List.of(A, B)) {
            OrganizationEntity o = new OrganizationEntity();
            o.setOrgId(orgId);
            o.setOrgType(OrganizationEntity.TYPE_AGENCY);
            o.setDisplayName("Agence " + orgId);
            organizations.saveAndFlush(o);
        }
        data.dossierBuilder().withOrgId(A).withLeadName("Client de A").persist();
    }

    private ResultActions call(HttpMethod method, String path, String orgId, String body)
            throws Exception {
        return mockMvc.perform(
                request(method, path)
                        .header(TENANT_HEADER, orgId)
                        // Comme le compte de l'équipe Atlas : administrateur de sa propre
                        // organisation.
                        .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions read(String path, String orgId) throws Exception {
        return call(HttpMethod.GET, path, orgId, "");
    }

    private ResultActions open(String orgId, String reason) throws Exception {
        return mockMvc.perform(
                post("/api/v1/admin/support-access")
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                objectMapper.writeValueAsString(
                                        Map.of("orgId", orgId, "reason", reason))));
    }

    private ResultActions close() throws Exception {
        return mockMvc.perform(
                post("/api/v1/admin/support-access/close")
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN")));
    }

    private static void refused(ResultActions r, String code) throws Exception {
        r.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void withoutAnAccessNoAgencyIsReadable() throws Exception {
        refused(read("/api/v1/dossiers", A), "SUPPORT_ACCESS_REQUIRED");
        read("/api/v1/dossiers", PLATFORM).andExpect(status().isOk());
    }

    @Test
    void noAgencyRouteEscapesTheRule() throws Exception {
        Set<String> routes = new TreeSet<>();
        mappings.getHandlerMethods()
                .forEach(
                        (info, method) -> {
                            var verbs = info.getMethodsCondition().getMethods();
                            for (String path : info.getPatternValues()) {
                                if (path.startsWith("/api/")
                                        && (verbs.isEmpty() || verbs.contains(RequestMethod.GET))) {
                                    routes.add(path.replaceAll("\\{[^}]+}", "1"));
                                }
                            }
                        });
        List<String> open = new ArrayList<>();
        for (String path : routes) {
            boolean elsewhere =
                    path.startsWith("/api/v1/portal/")
                            || path.startsWith("/api/v1/public/")
                            || path.startsWith("/api/public/")
                            || path.startsWith("/api/v1/webhooks/")
                            || path.startsWith("/api/v1/auth/")
                            || path.startsWith("/api/v1/owner/")
                            || path.startsWith("/api/v1/admin/")
                                    && !path.startsWith("/api/v1/admin/organization/settings")
                            || path.startsWith("/api/v1/system/config");
            if (elsewhere) {
                continue;
            }
            var response = read(path, A).andReturn().getResponse();
            if (!response.getContentAsString().contains("SUPPORT_ACCESS_REQUIRED")) {
                open.add(path + " → " + response.getStatus());
            }
        }
        assertThat(routes).hasSizeGreaterThan(150);
        assertThat(open).as("lectures d'une agence sans accès support").isEmpty();
    }

    @Test
    void anOpenAccessReadsThisAgencyOnlyAndWritesNothing() throws Exception {
        open(A, "Ticket 42 : dossier introuvable")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orgId").value(A))
                .andExpect(jsonPath("$.agencyName").value("Agence " + A))
                .andExpect(jsonPath("$.expiresAt").exists())
                // Durée, pas heure : l'écran n'a pas à connaître le fuseau du serveur.
                .andExpect(jsonPath("$.remainingSeconds").value(lessThanOrEqualTo(3600)))
                .andExpect(jsonPath("$.remainingSeconds").value(greaterThan(3500)));

        read("/api/v1/dossiers", A)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].leadName").value("Client de A"));
        refused(read("/api/v1/dossiers", B), "SUPPORT_ACCESS_REQUIRED");
        refused(
                call(HttpMethod.POST, "/api/v1/dossiers", A, "{\"leadName\":\"X\"}"),
                "SUPPORT_READ_ONLY");
        refused(
                call(HttpMethod.PUT, "/api/v1/admin/organization/settings", A, "{}"),
                "SUPPORT_READ_ONLY");
        read("/api/v1/reports/kpi?orgId=" + B, A).andExpect(status().isForbidden());
    }

    @Test
    void theAccessBelongsToThePersonWhoOpenedIt() throws Exception {
        open(A, "Ticket 42").andExpect(status().isCreated());

        refused(
                mockMvc.perform(
                        get("/api/v1/dossiers")
                                .header(TENANT_HEADER, A)
                                .with(asUser(PLATFORM, "super-2", "SUPER_ADMIN", "ADMIN"))),
                "SUPPORT_ACCESS_REQUIRED");
    }

    @Test
    void anExpiredAccessIsOver() throws Exception {
        open(A, "Ticket 42").andExpect(status().isCreated());
        em.flush();
        jdbc.update(
                "update platform_support_access set expires_at = ? where org_id = ?",
                Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1)),
                A);
        em.clear();

        refused(read("/api/v1/dossiers", A), "SUPPORT_ACCESS_REQUIRED");
        read(SUPPORT + "/current", PLATFORM).andExpect(status().isNoContent());
    }

    @Test
    void openingAnotherAccessClosesTheFirst() throws Exception {
        open(A, "Ticket 42").andExpect(status().isCreated());
        open(B, "Ticket 43").andExpect(status().isCreated());

        refused(read("/api/v1/dossiers", A), "SUPPORT_ACCESS_REQUIRED");
        read("/api/v1/dossiers", B).andExpect(status().isOk());
        read(SUPPORT + "/current", PLATFORM).andExpect(jsonPath("$.orgId").value(B));
    }

    @Test
    void closingEndsItAndTheJournalKeepsBoth() throws Exception {
        open(A, "Ticket 42").andExpect(status().isCreated());
        close().andExpect(status().isOk());

        refused(read("/api/v1/dossiers", A), "SUPPORT_ACCESS_REQUIRED");
        close().andExpect(status().isConflict());
        assertThat(journal.search(A, null, PageRequest.of(0, 5)).getContent())
                .extracting(PlatformJournalEntry::getAction)
                .containsExactly("SUPPORT_CLOSED", "SUPPORT_OPENED");
        assertThat(journal.search(A, "SUPPORT_OPENED", PageRequest.of(0, 5)).getContent())
                .extracting(PlatformJournalEntry::getReason)
                .containsExactly("Ticket 42");
    }

    @Test
    void onlyASuperAdminOpensAnAccessToAnAgencyWithAReason() throws Exception {
        open(A, " ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("REASON_REQUIRED")));
        open("inconnue", "Ticket 42").andExpect(status().isNotFound());
        for (String role : List.of("MODERATOR", "ADMIN")) {
            mockMvc.perform(
                            post("/api/v1/admin/support-access")
                                    .header(TENANT_HEADER, PLATFORM)
                                    .with(asUser(PLATFORM, "u", role))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"orgId\":\"" + A + "\",\"reason\":\"Ticket\"}"))
                    .andExpect(status().isForbidden());
        }
    }
}
