package com.example.backend.coop;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : modifier et supprimer projets, membres, lots et versements d'un groupement ({@code
 * /api/v1/coop/…/{id}}). Manager ou administrateur ; module habitat coopératif.
 */
@BackendE2ETest
class CoopActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-COOPACT-A";
    private static final String B = "ORG-COOPACT-B";
    private static final String COOP = "/api/v1/coop/";

    @Autowired private AgencyStates agencies;
    @PersistenceContext private EntityManager entityManager;

    private long group;
    private long member;
    private long project;
    private long lot;
    private long contribution;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private long create(String what, Map<String, Object> body) throws Exception {
        JsonNode json =
                objectMapper.readTree(
                        send(as(post(COOP + what), A, "MANAGER"), body)
                                .andExpect(status().is2xxSuccessful())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        return json.get("id").asLong();
    }

    private Map<String, Object> memberBody(String lastName) {
        return new HashMap<>(
                Map.of(
                        "groupId", group,
                        "firstName", "Nadia",
                        "lastName", lastName,
                        "email", "nadia@example.com",
                        "status", "PENDING",
                        "memberNumber", "1"));
    }

    private Map<String, Object> projectBody(String name) {
        return new HashMap<>(
                Map.of(
                        "groupId",
                        group,
                        "name",
                        name,
                        "status",
                        "PLANNING",
                        "totalBudget",
                        12000000,
                        "currency",
                        "MAD"));
    }

    private Map<String, Object> lotBody(String number) {
        return new HashMap<>(
                Map.of(
                        "projectId", project,
                        "memberId", member,
                        "lotNumber", number,
                        "surfaceArea", 92,
                        "status", "RESERVED"));
    }

    private Map<String, Object> contributionBody(int amount) {
        return new HashMap<>(
                Map.of(
                        "memberId", member,
                        "projectId", project,
                        "type", "INITIAL",
                        "amount", amount,
                        "currency", "MAD",
                        "status", "PENDING",
                        "dueDate", "2027-01-15"));
    }

    @BeforeEach
    void groupWithAProjectAMemberALotAndAContribution() throws Exception {
        group = create("groups", Map.of("name", "Coop Les Oliviers", "city", "Tanger"));
        member = create("members", memberBody("Alami"));
        project = create("projects", projectBody("Résidence Oliviers"));
        lot = create("lots", lotBody("A1"));
        contribution = create("contributions", contributionBody(50000));
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void theManagerUpdatesEveryRecordAndRereadsIt() throws Exception {
        send(as(put(COOP + "projects/" + project), A, "MANAGER"), projectBody("Résidence Les Pins"))
                .andExpect(status().isOk());
        send(as(put(COOP + "members/" + member), A, "ADMIN"), memberBody("Bennani"))
                .andExpect(status().isOk());
        send(as(put(COOP + "lots/" + lot), A, "MANAGER"), lotBody("B2")).andExpect(status().isOk());
        send(as(put(COOP + "contributions/" + contribution), A, "MANAGER"), contributionBody(60000))
                .andExpect(status().isOk());

        mockMvc.perform(as(get(COOP + "projects/" + project), A, "AGENT"))
                .andExpect(jsonPath("$.name").value("Résidence Les Pins"));
        mockMvc.perform(as(get(COOP + "members/" + member), A, "AGENT"))
                .andExpect(jsonPath("$.lastName").value("Bennani"));
        mockMvc.perform(as(get(COOP + "lots/" + lot), A, "AGENT"))
                .andExpect(jsonPath("$.lotNumber").value("B2"));
        mockMvc.perform(as(get(COOP + "contributions/" + contribution), A, "AGENT"))
                .andExpect(jsonPath("$.amount").value(60000));
    }

    @Test
    void recordsAreDeletedChildrenFirstAndAParentInUseIsAConflict() throws Exception {
        mockMvc.perform(as(delete(COOP + "projects/" + project), A, "MANAGER"))
                .andExpect(status().isConflict());
        mockMvc.perform(as(delete(COOP + "members/" + member), A, "MANAGER"))
                .andExpect(status().isConflict());
        mockMvc.perform(as(get(COOP + "projects/" + project), A, "AGENT"))
                .andExpect(status().isOk());

        mockMvc.perform(as(delete(COOP + "contributions/" + contribution), A, "MANAGER"))
                .andExpect(status().isNoContent());
        mockMvc.perform(as(delete(COOP + "lots/" + lot), A, "MANAGER"))
                .andExpect(status().isNoContent());
        mockMvc.perform(as(delete(COOP + "members/" + member), A, "MANAGER"))
                .andExpect(status().isNoContent());
        mockMvc.perform(as(delete(COOP + "projects/" + project), A, "ADMIN"))
                .andExpect(status().isNoContent());
        mockMvc.perform(as(get(COOP + "projects/" + project), A, "AGENT"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(get(COOP + "lots/" + lot), A, "AGENT")).andExpect(status().isNotFound());
    }

    @Test
    void invalidUpdatesAreRefused() throws Exception {
        Map<String, Object> noName = projectBody("x");
        noName.remove("name");
        send(as(put(COOP + "projects/" + project), A, "MANAGER"), noName)
                .andExpect(status().isBadRequest());
        Map<String, Object> negative = contributionBody(-5);
        send(as(put(COOP + "contributions/" + contribution), A, "MANAGER"), negative)
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(get(COOP + "contributions/" + contribution), A, "AGENT"))
                .andExpect(jsonPath("$.amount").value(50000));
    }

    @Test
    void anAgentOnlyReads() throws Exception {
        Map<String, Map<String, Object>> bodies =
                Map.of(
                        "projects/" + project, projectBody("Par l'agent"),
                        "members/" + member, memberBody("Agent"),
                        "lots/" + lot, lotBody("Z9"),
                        "contributions/" + contribution, contributionBody(1));
        for (Map.Entry<String, Map<String, Object>> e : bodies.entrySet()) {
            send(as(put(COOP + e.getKey()), A, "AGENT"), e.getValue())
                    .andExpect(status().isForbidden());
            mockMvc.perform(as(delete(COOP + e.getKey()), A, "AGENT"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void anotherAgencyCannotTouchTheGroup() throws Exception {
        send(as(put(COOP + "projects/" + project), B, "MANAGER"), projectBody("Pris"))
                .andExpect(status().isNotFound());
        send(as(put(COOP + "lots/" + lot), B, "MANAGER"), lotBody("Pris"))
                .andExpect(status().isNotFound());
        for (String path :
                List.of(
                        "projects/" + project,
                        "members/" + member,
                        "lots/" + lot,
                        "contributions/" + contribution)) {
            mockMvc.perform(as(delete(COOP + path), B, "ADMIN")).andExpect(status().isNotFound());
        }
        mockMvc.perform(as(get(COOP + "lots/" + lot), A, "AGENT"))
                .andExpect(jsonPath("$.lotNumber").value("A1"));
    }

    @Test
    void aReadOnlyAgencyOrTheModuleOffChangesNothing() throws Exception {
        agencies.readOnly(A);
        send(as(put(COOP + "projects/" + project), A, "MANAGER"), projectBody("Lecture"))
                .andExpect(status().isPaymentRequired());
        mockMvc.perform(as(delete(COOP + "lots/" + lot), A, "MANAGER"))
                .andExpect(status().isPaymentRequired());

        agencies.active(A);
        agencies.moduleOff(A, Feature.MODULE_COOP_HABITAT);
        try {
            send(as(put(COOP + "projects/" + project), A, "MANAGER"), projectBody("Coupé"))
                    .andExpect(status().isForbidden())
                    .andExpect(
                            jsonPath("$.detail")
                                    .value(
                                            org.hamcrest.Matchers.containsString(
                                                    "FEATURE_DISABLED")));
            mockMvc.perform(as(delete(COOP + "contributions/" + contribution), A, "MANAGER"))
                    .andExpect(status().isForbidden());
        } finally {
            // l'état du module est mis en cache : le rétablir pour les tests suivants
            agencies.moduleOn(A, Feature.MODULE_COOP_HABITAT);
        }
    }
}
