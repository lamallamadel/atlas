package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** SF-26, EX-PLT-002 : le modérateur vérifie et modère, et n'ouvre rien d'autre. */
@BackendE2ETest
class ModeratorRightsBackendE2ETest extends BaseBackendE2ETest {

    private static final String PLATFORM = "mod-plateforme";
    private static final String ORG = "mod-agence";
    private static final List<String> OPEN =
            List.of(
                    "/api/v1/admin/verifications/agencies",
                    "/api/v1/admin/verifications/properties",
                    "/api/v1/admin/moderation/owner-annonces",
                    "/api/v1/admin/reported-listings",
                    "/api/v1/admin/todo",
                    "/api/v1/admin/mcp");

    @Autowired private OrganizationRepository organizations;
    @Autowired private PlatformJournal journal;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    private ResultActions moderator(MockHttpServletRequestBuilder b, String orgHeader)
            throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, orgHeader).with(asUser(PLATFORM, "mod-1", "MODERATOR")));
    }

    @Test
    void moderatorOpensVerificationAndModerationOnly() throws Exception {
        for (String path : OPEN) {
            moderator(get(path), PLATFORM).andExpect(status().isOk());
        }

        Set<String> closed = new TreeSet<>();
        mappings.getHandlerMethods()
                .forEach(
                        (info, method) -> {
                            var verbs = info.getMethodsCondition().getMethods();
                            if (!verbs.isEmpty() && !verbs.contains(RequestMethod.GET)) {
                                return;
                            }
                            for (String path : info.getPatternValues()) {
                                if ((path.startsWith("/api/v1/admin/")
                                                && !path.startsWith(
                                                        "/api/v1/admin/organization/settings")
                                                && !path.startsWith(OPEN.get(2))
                                                && !OPEN.contains(path))
                                        || path.startsWith("/api/v1/system/config")) {
                                    closed.add(path.replaceAll("\\{[^}]+}", "1"));
                                }
                            }
                        });
        assertThat(closed).hasSizeGreaterThan(10);
        List<String> open = new ArrayList<>();
        for (String path : closed) {
            int code = moderator(get(path), PLATFORM).andReturn().getResponse().getStatus();
            if (code != 403 && code != 400) {
                open.add(path + " → " + code);
            }
        }
        assertThat(open).as("lectures de la plateforme ouvertes au modérateur").isEmpty();
    }

    @Test
    void moderatorVerifiesAnAgency() throws Exception {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(ORG);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence à vérifier");
        organizations.saveAndFlush(o);

        moderator(
                        put("/api/v1/admin/agencies/" + ORG + "/verification")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"verified\":true}"),
                        PLATFORM)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true));

        assertThat(journal.search(ORG, "AGENCY_VERIFICATION", PageRequest.of(0, 5)).getContent())
                .singleElement()
                .satisfies(l -> assertThat(l.getActorId()).isEqualTo("mod-1"));
    }

    @Test
    void moderatorActsOnlyInItsOwnOrganization() throws Exception {
        moderator(get("/api/v1/dossiers"), ORG)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORG_MISMATCH"));
    }
}
