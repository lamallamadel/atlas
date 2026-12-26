package com.example.backend.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Contrat de gestion : la demande de chaque mois commencé se prépare sans saisie (ADR 0015). */
@BackendE2ETest
class ManagementContractBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-GESTION";
    private static final String B = "ORG-GESTION-B";

    /** Mois en cours : le contrat commence le mois suivant, dates sans effet de fin de mois. */
    private final YearMonth first = YearMonth.now(ManagementContractService.MOROCCO).plusMonths(1);

    @Autowired private jakarta.persistence.EntityManager em;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ManagementContractService contracts;
    @Autowired private AgencyStates states;

    @Test
    void eachStartedMonth_isPreparedOnce_withTheTermsOfTheContract() throws Exception {
        long account = account("0634000001");
        long id =
                id(
                        call(create(account, percent(first.atDay(15), null)), "ADMIN")
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.monthlyFeeCents").value(55_250))
                                .andExpect(jsonPath("$.nextPeriod").value(first.toString())));
        assertThat(run(first.minusMonths(1).atEndOfMonth())).as("pas encore commencé").isZero();
        assertThat(run(first.atDay(1))).isEqualTo(1);
        assertThat(run(first.atDay(2))).as("une seule fois").isZero();
        JsonNode fee = fees(account).get(0);
        assertThat(fee.get("period").asText()).isEqualTo(first.toString());
        assertThat(fee.get("status").asText()).isEqualTo("DRAFT");
        assertThat(fee.get("totalHtCents").asLong()).isEqualTo(55_250);
        assertThat(fee.at("/lines/0/label").asText()).contains("8,5 % du loyer de 6");

        // Nouveau montant : les demandes déjà préparées ne bougent pas ; deux mois rattrapés.
        call(update(id, flat(40_000, first.atDay(15), null)), "ADMIN").andExpect(status().isOk());
        assertThat(run(first.plusMonths(2).atDay(3))).isEqualTo(2);
        JsonNode all = fees(account);
        assertThat(all).hasSize(3);
        assertThat(all.get(0).get("totalHtCents").asLong()).isEqualTo(40_000);
        assertThat(all.get(2).get("totalHtCents").asLong()).isEqualTo(55_250);
    }

    @Test
    void cancelledMonth_isNotPreparedAgain_andTheEndStopsThePreparation() throws Exception {
        long account = account("0634000002");
        call(create(account, flat(50_000, first.atDay(1), first.plusMonths(1).atDay(5))), "ADMIN")
                .andExpect(status().isCreated());
        run(first.atDay(1));
        long fee = fees(account).get(0).get("id").asLong();
        call(
                        post("/api/v1/fee-requests/" + fee + "/cancel")
                                .content("{\"reason\":\"Mois offert\"}"),
                        "ADMIN")
                .andExpect(status().isOk());
        assertThat(run(first.plusMonths(6).atDay(1)))
                .as("le dernier mois du contrat, puis plus rien")
                .isEqualTo(1);
        call(get(url(account)), "ADMIN").andExpect(jsonPath("$[0].nextPeriod").doesNotExist());
    }

    @Test
    void suspendedAccount_skipsItsMonths_closedAccountStops() throws Exception {
        long account = account("0634000003");
        call(create(account, flat(50_000, first.atDay(1), null)), "ADMIN")
                .andExpect(status().isCreated());
        accountStatus(account, "ACTIVE");
        accountStatus(account, "SUSPENDED");
        assertThat(run(first.atDay(1))).isZero();
        accountStatus(account, "ACTIVE");
        assertThat(run(first.plusMonths(1).atDay(1))).isEqualTo(1);
        accountStatus(account, "CLOSED");
        assertThat(run(first.plusMonths(2).atDay(1))).isZero();
        call(create(account, flat(1_000, first.atDay(1), null)), "ADMIN")
                .andExpect(status().isConflict());
    }

    @Test
    void agencyWithoutAccess_waits_thenCatchesUp() throws Exception {
        long account = account("0634000004");
        call(create(account, flat(50_000, first.atDay(1), null)), "ADMIN")
                .andExpect(status().isCreated());
        states.readOnly(A);
        assertThat(run(first.atDay(1))).isZero();
        states.active(A);
        states.moduleOff(A, Feature.ADDON_INTEGRATIONS);
        assertThat(run(first.atDay(1))).isZero();
        call(get(url(account)), "ADMIN").andExpect(status().isForbidden());
        states.moduleOn(A, Feature.ADDON_INTEGRATIONS);
        assertThat(run(first.plusMonths(1).atDay(1))).isEqualTo(2);
    }

    @Test
    void pastStart_doesNotBillPastMonths_andContractsDoNotOverlap() throws Exception {
        long account = account("0634000005");
        YearMonth now = first.minusMonths(1);
        long id =
                id(
                        call(create(account, flat(50_000, LocalDate.of(2020, 1, 1), null)), "ADMIN")
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.nextPeriod").value(now.toString())));
        call(create(account, flat(1_000, first.atDay(1), null)), "ADMIN")
                .andExpect(status().isConflict());
        call(update(id, flat(50_000, LocalDate.of(2020, 1, 1), LocalDate.of(2020, 6, 30))), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ended").value(true));
        call(update(id, flat(1, LocalDate.of(2020, 1, 1), null)), "ADMIN")
                .andExpect(status().isConflict());
        call(create(account, flat(1_000, first.atDay(1), null)), "ADMIN")
                .andExpect(status().isCreated());
    }

    @Test
    void termsAreChecked() throws Exception {
        long account = account("0634000006");
        String start = "\"startsOn\":\"" + first.atDay(1) + "\"";
        for (String body :
                new String[] {
                    "{" + start + "}",
                    "{\"feeMode\":\"FLAT\"," + start + "}",
                    "{\"feeMode\":\"FLAT\",\"flatFeeCents\":100}",
                    "{\"feeMode\":\"FLAT\",\"flatFeeCents\":100,\"tvaRate\":19," + start + "}",
                    "{\"feeMode\":\"PERCENT\",\"monthlyRentCents\":100000,\"feePercent\":101,"
                            + start
                            + "}",
                    "{\"feeMode\":\"PERCENT\",\"feePercent\":8," + start + "}",
                    flat(100, first.atDay(2), first.atDay(1))
                }) {
            call(create(account, body), "ADMIN").andExpect(status().isBadRequest());
        }
    }

    @Test
    void contractStaysInItsAgency_andWithItsAgent() throws Exception {
        long account = account("0634000007");
        long id =
                id(
                        call(create(account, flat(50_000, first.atDay(1), null)), "ADMIN")
                                .andExpect(status().isCreated()));
        as(get(url(account)), B, "ADMIN").andExpect(status().isNotFound());
        as(create(account, flat(1, first.atDay(1), null)), B, "ADMIN")
                .andExpect(status().isNotFound());
        as(update(id, flat(1, first.atDay(1), null)), B, "ADMIN").andExpect(status().isNotFound());
        call(get(url(account)), "ACCOUNTANT").andExpect(status().isForbidden());

        jdbc.update("UPDATE dossier SET assigned_to = 'agent-salma' WHERE org_id = ?", A);
        call(
                        put("/api/v1/team/settings")
                                .content("{\"restrictAgentsToOwnDossiers\":true}"),
                        "ADMIN")
                .andExpect(status().isOk());
        sync();
        call(get(url(account)), "AGENT").andExpect(status().isNotFound());
        call(update(id, flat(1, first.atDay(1), null)), "AGENT").andExpect(status().isNotFound());
    }

    private int run(LocalDate day) {
        sync();
        int n = contracts.prepareDue(day);
        sync();
        return n;
    }

    private void accountStatus(long account, String target) throws Exception {
        call(
                        post("/api/v1/accounts/" + account + "/status")
                                .content("{\"status\":\"" + target + "\",\"reason\":\"Essai\"}"),
                        "ADMIN")
                .andExpect(status().isOk());
    }

    private static String percent(LocalDate from, LocalDate to) {
        return "{\"feeMode\":\"PERCENT\",\"monthlyRentCents\":650000,\"feePercent\":8.5,"
                + dates(from, to);
    }

    private static String flat(long cents, LocalDate from, LocalDate to) {
        return "{\"feeMode\":\"FLAT\",\"flatFeeCents\":" + cents + "," + dates(from, to);
    }

    private static String dates(LocalDate from, LocalDate to) {
        return "\"startsOn\":\""
                + from
                + "\""
                + (to == null ? "" : ",\"endsOn\":\"" + to + "\"")
                + "}";
    }

    private static String url(long account) {
        return "/api/v1/accounts/" + account + "/management-contracts";
    }

    private static MockHttpServletRequestBuilder create(long account, String body) {
        return post("/api/v1/accounts/" + account + "/management-contracts").content(body);
    }

    private static MockHttpServletRequestBuilder update(long id, String body) {
        return put("/api/v1/management-contracts/" + id).content(body);
    }

    private JsonNode fees(long account) throws Exception {
        return json(call(get("/api/v1/accounts/" + account + "/fee-requests"), "ADMIN"));
    }

    private long account(String phone) throws Exception {
        String body =
                objectMapper.writeValueAsString(
                        Map.of(
                                "leadName", "Samira",
                                "leadPhone", phone,
                                "caseType", "CRM_MANDATE_RENT"));
        long dossier = id(call(post("/api/v1/dossiers").content(body), "ADMIN"));
        call(
                        patch("/api/v1/dossiers/" + dossier + "/status")
                                .content("{\"statusCode\":\"CRM_MANDATE_SIGNED\"}"),
                        "ADMIN")
                .andExpect(status().isOk());
        sync();
        return json(call(get("/api/v1/dossiers/" + dossier + "/deal"), "ADMIN"))
                .at("/accounts/0/id")
                .asLong();
    }

    private void sync() {
        em.flush();
        em.clear();
    }

    private long id(ResultActions r) throws Exception {
        return json(r).get("id").asLong();
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(MockHttpServletRequestBuilder r, String role) throws Exception {
        return as(r, A, role);
    }

    private ResultActions as(MockHttpServletRequestBuilder r, String org, String role)
            throws Exception {
        return mockMvc.perform(
                r.contentType(MediaType.APPLICATION_JSON)
                        .header("X-Org-Id", org)
                        .with(asUser(org, role.toLowerCase() + "-1", role)));
    }
}
