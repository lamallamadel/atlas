package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** SF-26, EX-PLT-003 : toute écriture réussie de la plateforme laisse une ligne au journal. */
@BackendE2ETest
class PlatformActionBackendE2ETest extends BaseBackendE2ETest {

    private static final String PLATFORM = "act-plateforme";
    private static final String ORG = "act-agence";
    private static final Set<RequestMethod> WRITES =
            Set.of(
                    RequestMethod.POST,
                    RequestMethod.PUT,
                    RequestMethod.PATCH,
                    RequestMethod.DELETE);

    @Autowired private PlatformJournal journal;
    @Autowired private OrganizationRepository organizations;
    @Autowired private JdbcTemplate jdbc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @BeforeEach
    void agency() {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(ORG);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence du Détroit");
        o.setVerificationStatus("PENDING");
        organizations.saveAndFlush(o);
    }

    private ResultActions send(
            MockHttpServletRequestBuilder b, String body, String orgId, String sub, String role)
            throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, sub, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions platform(MockHttpServletRequestBuilder b, String body) throws Exception {
        return send(b, body, PLATFORM, "super-1", "SUPER_ADMIN");
    }

    private List<PlatformJournalEntry> lines() {
        return journal.search(ORG, null, PageRequest.of(0, 50)).getContent();
    }

    private Long openInvoice() throws Exception {
        send(
                        post("/api/v1/billing/subscription"),
                        "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"method\":\"TRANSFER\"}",
                        ORG,
                        "admin-1",
                        "ADMIN")
                .andExpect(status().isOk());
        return jdbc.queryForObject(
                "select id from agency_invoice where org_id = ? and status = 'OPEN'",
                Long.class,
                ORG);
    }

    @Test
    void everyPlatformWriteRouteIsJournaled() {
        List<String> missing = new ArrayList<>();
        List<String> checked = new ArrayList<>();
        mappings.getHandlerMethods()
                .forEach(
                        (info, method) -> {
                            if (info.getMethodsCondition().getMethods().stream()
                                    .noneMatch(WRITES::contains)) {
                                return;
                            }
                            for (String path : info.getPatternValues()) {
                                boolean platformRoute =
                                        path.startsWith("/api/v1/system/config")
                                                || path.startsWith("/api/v1/admin/")
                                                        && !path.startsWith(
                                                                "/api/v1/admin/organization/settings");
                                if (!platformRoute) {
                                    continue;
                                }
                                checked.add(path);
                                if (!AnnotatedElementUtils.hasAnnotation(
                                        method.getMethod(), PlatformAction.class)) {
                                    missing.add(info + " → " + method.getShortLogMessage());
                                }
                            }
                        });
        assertThat(checked).hasSizeGreaterThanOrEqualTo(38);
        assertThat(missing).as("routes d'écriture sans @PlatformAction").isEmpty();
    }

    @Test
    void paidInvoiceIsJournaled() throws Exception {
        Long invoice = openInvoice();

        platform(
                        post("/api/v1/admin/billing/invoices/" + invoice + "/paid"),
                        "{\"reference\":\"VIR-1\"}")
                .andExpect(status().isOk());

        assertThat(lines())
                .singleElement()
                .satisfies(
                        l -> {
                            assertThat(l.getAction()).isEqualTo("INVOICE_PAID");
                            assertThat(l.getTarget()).isEqualTo(invoice.toString());
                            assertThat(l.getReason()).isEqualTo("VIR-1");
                            assertThat(l.getActorId()).isEqualTo("super-1");
                        });
    }

    @Test
    void refusedPaymentLeavesNoTrace() throws Exception {
        Long invoice = openInvoice();

        platform(
                        post("/api/v1/admin/billing/invoices/" + invoice + "/paid"),
                        "{\"reference\":\"\"}")
                .andExpect(status().isBadRequest());

        assertThat(lines()).isEmpty();
        assertThat(
                        jdbc.queryForObject(
                                "select status from agency_invoice where id = ?",
                                String.class,
                                invoice))
                .isEqualTo("OPEN");
    }

    @Test
    void forbiddenCallLeavesNoTrace() throws Exception {
        send(
                        put("/api/v1/admin/billing/agencies/" + ORG + "/complimentary"),
                        "{\"complimentary\":true}",
                        ORG,
                        "admin-1",
                        "ADMIN")
                .andExpect(status().isForbidden());

        assertThat(lines()).isEmpty();
    }

    @Test
    void refusalReasonIsKept() throws Exception {
        platform(
                        put("/api/v1/admin/agencies/" + ORG + "/verification"),
                        "{\"verified\":false,\"note\":\"RC illisible\"}")
                .andExpect(status().isOk());

        assertThat(lines())
                .singleElement()
                .satisfies(
                        l -> {
                            assertThat(l.getAction()).isEqualTo("AGENCY_VERIFICATION");
                            assertThat(l.getTarget()).isEqualTo("false");
                            assertThat(l.getReason()).isEqualTo("RC illisible");
                        });
    }

    @Test
    void moduleSwitchNamesTheModule() throws Exception {
        platform(
                        put(
                                "/api/v1/admin/white-label/"
                                        + ORG
                                        + "/features/module.neuf?enabled=false"),
                        "")
                .andExpect(status().isOk());

        assertThat(lines())
                .singleElement()
                .satisfies(
                        l -> {
                            assertThat(l.getAction()).isEqualTo("FEATURE_TOGGLED");
                            assertThat(l.getTarget()).isEqualTo("module.neuf:false");
                        });
    }

    /** Une faute de frappe ne crée ni agence ni réglage, et ne laisse rien au journal. */
    @Test
    void unknownAgency_isRefusedAndNothingIsWritten() throws Exception {
        String typo = "act-faute-de-frappe";
        String admin = "/api/v1/admin/";
        platform(put(admin + "agencies/" + typo + "/verification"), "{\"verified\":true}")
                .andExpect(status().isNotFound());
        platform(
                        put(admin + "billing/agencies/" + typo + "/complimentary"),
                        "{\"complimentary\":true}")
                .andExpect(status().isNotFound());
        platform(
                        put(admin + "white-label/" + typo + "/features/module.neuf")
                                .param("enabled", "false"),
                        "")
                .andExpect(status().isNotFound());
        platform(post(admin + "message-quota/" + typo + "/packs"), "{\"count\":1}")
                .andExpect(status().isNotFound());

        assertThat(organizations.findByOrgId(typo)).isEmpty();
        for (String table :
                List.of("agency_subscription", "feature_flag", "message_quota_usage")) {
            assertThat(
                            jdbc.queryForObject(
                                    "select count(*) from " + table + " where org_id = ?",
                                    Long.class,
                                    typo))
                    .as(table)
                    .isZero();
        }
        assertThat(journal.search(typo, null, PageRequest.of(0, 5)).getContent()).isEmpty();
    }
}
