package com.example.backend.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Consentement tenu par la personne, honoraires de gestion tenus par le compte (ADR 0015). */
@BackendE2ETest
class WithoutDossierBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-SANS-DOSSIER";

    @Autowired private jakarta.persistence.EntityManager em;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void refusalNotedOnTheContact_isReadInHisDossier_andSurvivesIt() throws Exception {
        long dossier = create("CRM_LEAD_BUY", "0633000001");
        move(dossier, "CRM_QUALIFIED");
        long contact = json(call(get(deal(dossier)), "ADMIN")).at("/contact/id").asLong();

        call(consent(Map.of("contactId", contact), "DENIED"), "ADMIN")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dossierId").doesNotExist())
                .andExpect(jsonPath("$.meta.source").value("AGENT"));
        call(consent(Map.of("dossierId", dossier), "GRANTED"), "ADMIN")
                .andExpect(status().isCreated());
        sync();
        call(get("/api/v1/consentements").param("dossierId", "" + dossier), "ADMIN")
                .andExpect(jsonPath("$.length()").value(2));

        sync();
        call(delete("/api/v1/dossiers/" + dossier), "ADMIN").andExpect(status().isNoContent());
        sync();
        call(get("/api/v1/consentements").param("contactId", "" + contact), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM consentement_event WHERE org_id = ? AND"
                                        + " dossier_id IS NULL",
                                Integer.class,
                                A))
                .as("le journal reste avec les consentements")
                .isEqualTo(2);
    }

    @Test
    void consentNeedsAPersonOfTheAgency() throws Exception {
        call(consent(Map.of(), "GRANTED"), "ADMIN").andExpect(status().isBadRequest());
        call(get("/api/v1/consentements"), "ADMIN").andExpect(status().isBadRequest());
        long dossier = create("CRM_LEAD_BUY", "0633000002");
        move(dossier, "CRM_QUALIFIED");
        long contact = json(call(get(deal(dossier)), "ADMIN")).at("/contact/id").asLong();
        String other = "ORG-SANS-DOSSIER-B";
        mockMvc.perform(
                        consent(Map.of("contactId", contact), "GRANTED")
                                .header("X-Org-Id", other)
                                .with(asUser(other, "admin-b", "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void managementFees_areBilledOncePerMonth_withoutDossier() throws Exception {
        long account = account("CRM_MANDATE_RENT", "0633000003");
        long id =
                json(call(fees(account, "2027-01", 150_000), "ADMIN")
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.dossierId").doesNotExist())
                                .andExpect(jsonPath("$.accountId").value((int) account))
                                .andExpect(jsonPath("$.period").value("2027-01"))
                                .andExpect(jsonPath("$.totalTtcCents").value(180_000))
                                .andExpect(jsonPath("$.lines[0].feeKind").value("MANAGEMENT_FEE"))
                                .andExpect(
                                        jsonPath("$.lines[0].label")
                                                .value("Honoraires de gestion : janvier 2027")))
                        .get("id")
                        .asLong();
        call(fees(account, "2027-01", 150_000), "ADMIN").andExpect(status().isConflict());
        call(fees(account, "2027-02", 150_000), "ADMIN").andExpect(status().isCreated());
        call(
                        post("/api/v1/fee-requests/" + id + "/cancel")
                                .content("{\"reason\":\"Erreur de montant\"}"),
                        "ADMIN")
                .andExpect(status().isOk());
        call(fees(account, "2027-01", 140_000), "ADMIN").andExpect(status().isCreated());

        call(fees(account, "janvier", 1), "ADMIN").andExpect(status().isBadRequest());
        call(fees(account, "2027-03", 0), "ADMIN").andExpect(status().isBadRequest());
        call(get(url(account)), "ADMIN").andExpect(jsonPath("$.length()").value(3));
        call(get("/api/v1/fee-requests").param("status", "DRAFT"), "ADMIN")
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void saleAccount_andClosedAccount_areNotBilledByMonth() throws Exception {
        call(fees(account("CRM_MANDATE_SALE", "0633000004"), "2027-01", 100), "ADMIN")
                .andExpect(status().isConflict());
        long account = account("CRM_MANDATE_RENT", "0633000005");
        call(
                        post("/api/v1/accounts/" + account + "/status")
                                .content("{\"status\":\"CLOSED\",\"reason\":\"Fin de gestion\"}"),
                        "ADMIN")
                .andExpect(status().isOk());
        call(fees(account, "2027-01", 100), "ADMIN").andExpect(status().isConflict());
    }

    @Test
    void restrictedAgent_doesNotSeeTheFeesOfAColleague() throws Exception {
        long account = account("CRM_MANDATE_RENT", "0633000006");
        long fee = json(call(fees(account, "2027-01", 100), "ADMIN")).get("id").asLong();
        jdbc.update("UPDATE dossier SET assigned_to = 'agent-salma' WHERE org_id = ?", A);
        sync();
        call(
                        put("/api/v1/team/settings")
                                .content("{\"restrictAgentsToOwnDossiers\":true}"),
                        "ADMIN")
                .andExpect(status().isOk());
        sync();
        call(get(url(account)), "AGENT").andExpect(status().isNotFound());
        call(get("/api/v1/fee-requests/" + fee), "AGENT").andExpect(status().isNotFound());
        call(get("/api/v1/fee-requests").param("status", "DRAFT"), "AGENT")
                .andExpect(jsonPath("$.length()").value(0));
    }

    private static String url(long account) {
        return "/api/v1/accounts/" + account + "/fee-requests";
    }

    private static String deal(long dossier) {
        return "/api/v1/dossiers/" + dossier + "/deal";
    }

    private MockHttpServletRequestBuilder fees(long account, String period, long cents) {
        return post("/api/v1/accounts/" + account + "/fee-requests")
                .content("{\"period\":\"" + period + "\",\"amountHtCents\":" + cents + "}");
    }

    private MockHttpServletRequestBuilder consent(Map<String, Object> owner, String state)
            throws Exception {
        Map<String, Object> body = new HashMap<>(owner);
        body.put("channel", "WHATSAPP");
        body.put("consentType", "TRANSACTIONNEL");
        body.put("status", state);
        return post("/api/v1/consentements")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    private long account(String mandate, String phone) throws Exception {
        long id = create(mandate, phone);
        move(id, "CRM_MANDATE_SIGNED");
        sync();
        return json(call(get(deal(id)), "ADMIN")).at("/accounts/0/id").asLong();
    }

    private long create(String caseType, String phone) throws Exception {
        String body =
                objectMapper.writeValueAsString(
                        Map.of("leadName", "Samira", "leadPhone", phone, "caseType", caseType));
        return json(call(post("/api/v1/dossiers").content(body), "ADMIN")).get("id").asLong();
    }

    private void move(long id, String code) throws Exception {
        call(
                        patch("/api/v1/dossiers/" + id + "/status")
                                .content("{\"statusCode\":\"" + code + "\"}"),
                        "ADMIN")
                .andExpect(status().isOk());
    }

    private void sync() {
        em.flush();
        em.clear();
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(MockHttpServletRequestBuilder r, String role) throws Exception {
        return mockMvc.perform(
                r.contentType(MediaType.APPLICATION_JSON)
                        .header("X-Org-Id", A)
                        .with(asUser(A, role.toLowerCase() + "-1", role)));
    }
}
