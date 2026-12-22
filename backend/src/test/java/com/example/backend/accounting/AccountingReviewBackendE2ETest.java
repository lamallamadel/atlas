package com.example.backend.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.accounting.connector.AccountingUrlPolicy;
import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.DossierRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * SF-25, lot 2.4 : revue comptable (relancer, lier, marquer traité, annuler), contrôle quotidien
 * et échéance de la clé, contre un faux Odoo. Données réellement validées, agence effacée après.
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AccountingReviewBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "SF25-REVUE";
    private static final String REVIEW = "/api/v1/accounting/review";

    @Autowired private AccountingUrlPolicy urls;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DossierRepository dossiers;
    @Autowired private BillingPartyRepository parties;
    @Autowired private FeeInvoiceRequestRepository requests;
    @Autowired private AccountingOutboxWorker worker;
    @Autowired private AccountingReconciliationService reconciliation;

    private FakeOdooServer odoo;
    private long connection;

    @BeforeEach
    void startOdoo() throws Exception {
        odoo = new FakeOdooServer();
        urls.setAllowLocal(true);
        connection = connectOdoo();
    }

    @AfterEach
    void deleteTheTestAgency() {
        urls.setAllowLocal(false);
        odoo.close();
        AccountingTestAgency.delete(jdbc, ORG);
    }

    // ---- Outils ----

    private ResultActions as(String role, MockHttpServletRequestBuilder b) throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, ORG)
                        .with(asUser(ORG, role.toLowerCase() + "-revue", role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private long connectOdoo() throws Exception {
        as(
                        "ADMIN",
                        post("/api/v1/integrations/accounting/connection")
                                .content(
                                        "{\"baseUrl\":\""
                                                + odoo.url()
                                                + "\",\"database\":\"agence\",\"apiKey\":\""
                                                + odoo.apiKey
                                                + "\",\"keyExpiresOn\":\""
                                                + LocalDate.now().plusDays(60)
                                                + "\"}"))
                .andExpect(status().isOk());
        as(
                        "ADMIN",
                        put("/api/v1/integrations/accounting/mappings")
                                .content(
                                        "{\"taxes\":[{\"tvaRate\":20,\"remoteId\":11}],"
                                                + "\"journals\":[{\"usage\":\"SALES\","
                                                + "\"remoteId\":21},{\"usage\":\"TRANSFER\","
                                                + "\"remoteId\":22}],"
                                                + "\"fees\":[{\"feeKind\":\"SALE_COMMISSION\","
                                                + "\"remoteId\":31}]}"))
                .andExpect(status().isOk());
        return jdbc.queryForObject(
                "SELECT id FROM accounting_connection WHERE org_id = ?", Long.class, ORG);
    }

    /** Demande validée (10 000,00 MAD HT à 20 %), envoyée aussitôt au faux Odoo. */
    private long validatedRequest() throws Exception {
        Dossier d = new Dossier();
        d.setOrgId(ORG);
        d.setCaseType("CRM_LEAD_BUY");
        d.setLeadName("Revue comptable");
        d.setLeadPhone("+212677" + System.nanoTime() % 1_000_000);
        d.setStatus(DossierStatus.NEW);
        d.setStatusCode("CRM_NEW");
        d = dossiers.save(d);
        BillingParty p = new BillingParty();
        p.setOrgId(ORG);
        p.setKind(BillingPartyKind.COMPANY);
        p.setLegalName("Société Revue SARL");
        p.setIce("001234567000089");
        p = parties.save(p);
        FeeInvoiceRequest r = FeeInvoiceRequest.invoice(ORG, d.getId(), null);
        r.setBillingParty(p);
        r.replaceLines(
                List.of(
                        new FeeInvoiceLine(
                                "Honoraires de vente", FeeKind.SALE_COMMISSION, 1, 1_000_000, 20,
                                null)));
        long id = requests.save(r).getId();
        as("ACCOUNTANT", post("/api/v1/fee-requests/" + id + "/validate"))
                .andExpect(status().isOk());
        return id;
    }

    private String requestStatus(long requestId) throws Exception {
        return json(as("ACCOUNTANT", get("/api/v1/fee-requests/" + requestId)))
                .get("status")
                .asText();
    }

    private JsonNode reviewOf(long requestId) throws Exception {
        for (JsonNode op : json(as("ACCOUNTANT", get(REVIEW))).get("operations")) {
            if (op.path("requestId").asLong() == requestId) {
                return op;
            }
        }
        return null;
    }

    private ObjectNode onlyMove() {
        return odoo.moves.values().iterator().next();
    }

    // ---- Tests ----

    @Test
    void theReviewListsWhatWaits_onlyForAdminAndAccountant_andARetryResends() throws Exception {
        odoo.totalsOffByOneCent = true;
        long id = validatedRequest();
        assertThat(requestStatus(id)).isEqualTo("REVIEW");

        JsonNode op = reviewOf(id);
        assertThat(op).isNotNull();
        assertThat(op.get("errorCode").asText()).isEqualTo("ACCOUNTING_TOTALS_MISMATCH");
        assertThat(op.get("subject").asText()).startsWith("Demande n°");
        assertThat(op.get("actions").toString()).contains("RETRY", "LINK", "HANDLED", "CANCEL");
        as("ADMIN", get(REVIEW)).andExpect(status().isOk());
        as("MANAGER", get(REVIEW)).andExpect(status().isForbidden());
        as("AGENT", get(REVIEW)).andExpect(status().isForbidden());
        as("AGENT", post(REVIEW + "/" + op.get("id").asLong() + "/retry"))
                .andExpect(status().isForbidden());

        // L'agence corrige le brouillon dans Odoo, puis relance depuis Atlas.
        onlyMove().put("amount_tax", new BigDecimal("2000.00"));
        onlyMove().put("amount_total", new BigDecimal("12000.00"));
        onlyMove().put("amount_residual", new BigDecimal("12000.00"));
        as("ACCOUNTANT", post(REVIEW + "/" + op.get("id").asLong() + "/retry"))
                .andExpect(status().isOk());
        assertThat(requestStatus(id)).isEqualTo("ISSUED");
        assertThat(odoo.count("account.move", "create")).isEqualTo(1);
        assertThat(reviewOf(id)).isNull();
        assertThat(
                        jdbc.queryForList(
                                "SELECT outcome FROM accounting_sync_log WHERE org_id = ? ORDER"
                                        + " BY id",
                                String.class,
                                ORG))
                .contains("RETRIED");
    }

    @Test
    void linkingTakesTheNumberOfAPostedDocumentWithTheSameTotals() throws Exception {
        odoo.postError = "Le client n'a pas d'ICE valide.";
        long id = validatedRequest();
        long op = reviewOf(id).get("id").asLong();

        ObjectNode move = onlyMove();
        long otherId = 4242;
        ObjectNode wrong = move.deepCopy();
        wrong.put("id", otherId);
        wrong.put("state", "posted");
        wrong.put("name", "INV/2026/00098");
        wrong.put("amount_total", new BigDecimal("11999.99"));
        odoo.moves.put(otherId, wrong);
        as("ACCOUNTANT", post(REVIEW + "/" + op + "/link").content("{\"remoteId\":4242}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_TOTALS_MISMATCH")));

        // Validée à la main dans Odoo : Atlas reprend son numéro.
        move.put("state", "posted");
        move.put("name", "INV/2026/00099");
        long remote = move.get("id").asLong();
        as("ACCOUNTANT", post(REVIEW + "/" + op + "/link").content("{\"remoteId\":" + remote + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SYNCED"));
        JsonNode r = json(as("ACCOUNTANT", get("/api/v1/fee-requests/" + id)));
        assertThat(r.get("status").asText()).isEqualTo("ISSUED");
        assertThat(r.get("legalNumber").asText()).isEqualTo("INV/2026/00099");
        as("ACCOUNTANT", post(REVIEW + "/" + op + "/link").content("{\"remoteId\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("OPERATION_NOT_IN_REVIEW")));
    }

    @Test
    void handledNeedsTheLegalNumber_andCancelAbandonsANeverIssuedRequest() throws Exception {
        odoo.postError = "Période verrouillée pour la TVA.";
        long handled = validatedRequest();
        long op = reviewOf(handled).get("id").asLong();
        as("ACCOUNTANT", post(REVIEW + "/" + op + "/handled").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("LEGAL_NUMBER_REQUIRED")));
        as(
                        "ACCOUNTANT",
                        post(REVIEW + "/" + op + "/handled")
                                .content(
                                        "{\"legalNumber\":\"FA-MANUEL-1\","
                                                + "\"note\":\"Saisie à la main\"}"))
                .andExpect(status().isOk());
        assertThat(requestStatus(handled)).isEqualTo("ISSUED");

        long cancelled = validatedRequest();
        long op2 = reviewOf(cancelled).get("id").asLong();
        as("ACCOUNTANT", post(REVIEW + "/" + op2 + "/cancel").content("{}"))
                .andExpect(status().isBadRequest());
        as("ACCOUNTANT", post(REVIEW + "/" + op2 + "/cancel").content("{\"reason\":\"Doublon\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(requestStatus(cancelled)).isEqualTo("CANCELLED");
    }

    @Test
    void theDailyCheckFlagsGapsWithoutFixingThem_andAFindingIsResolvedByTheAgency()
            throws Exception {
        long id = validatedRequest();
        assertThat(requestStatus(id)).isEqualTo("ISSUED");
        assertThat(reconciliation.reconcile(connection)).isZero();
        // Liste de l'écran Comptabilité, onglet « À encaisser ».
        JsonNode toCollect =
                json(
                        as(
                                "ACCOUNTANT",
                                get("/api/v1/fee-requests")
                                        .param("status", "ISSUED", "PARTIALLY_PAID")));
        assertThat(toCollect).hasSize(1);
        assertThat(toCollect.get(0).get("id").asLong()).isEqualTo(id);
        as("AGENT", get(REVIEW)).andExpect(status().isForbidden());

        // Règlement saisi dans Odoo seul : le reste dû diffère.
        onlyMove().put("amount_residual", new BigDecimal("2000.00"));
        assertThat(reconciliation.reconcile(connection)).isEqualTo(1);
        assertThat(reconciliation.reconcile(connection)).isEqualTo(1);
        JsonNode review = json(as("ACCOUNTANT", get(REVIEW)));
        assertThat(review.get("findings")).hasSize(1);
        JsonNode finding = review.get("findings").get(0);
        assertThat(finding.get("kind").asText()).isEqualTo("RESIDUAL_MISMATCH");
        assertThat(finding.get("atlasValue").asText()).isEqualTo("12 000,00 MAD");
        assertThat(finding.get("remoteValue").asText()).isEqualTo("2 000,00 MAD");
        // Rien n'est corrigé dans Atlas.
        JsonNode r = json(as("ACCOUNTANT", get("/api/v1/fee-requests/" + id)));
        assertThat(r.get("status").asText()).isEqualTo("ISSUED");
        assertThat(r.get("paidCents").asLong()).isZero();

        as("ACCOUNTANT", post("/api/v1/accounting/findings/" + finding.get("id").asLong()
                                + "/resolve").content("{}"))
                .andExpect(status().isBadRequest());
        as(
                        "ACCOUNTANT",
                        post("/api/v1/accounting/findings/" + finding.get("id").asLong()
                                        + "/resolve")
                                .content("{\"reason\":\"Virement saisi dans Atlas\"}"))
                .andExpect(status().isNoContent());
        assertThat(json(as("ACCOUNTANT", get(REVIEW))).get("findings")).isEmpty();

        // Facture annulée dans Odoo : signalée elle aussi.
        onlyMove().put("state", "cancel");
        assertThat(reconciliation.reconcile(connection)).isEqualTo(1);
        assertThat(json(as("ACCOUNTANT", get(REVIEW))).get("findings").get(0).get("kind").asText())
                .isEqualTo("NOT_POSTED");
    }

    @Test
    void theKeyIsWarnedAt15Then3Days_andAnExpiredKeyHoldsTheQueue() throws Exception {
        LocalDate today = LocalDate.now();
        jdbc.update(
                "UPDATE accounting_connection SET key_expires_on = ? WHERE id = ?",
                today.plusDays(10),
                connection);
        reconciliation.warnKey(connection, today);
        assertThat(warned()).isEqualTo(15);
        reconciliation.warnKey(connection, today);
        assertThat(warned()).isEqualTo(15);
        reconciliation.warnKey(connection, today.plusDays(8));
        assertThat(warned()).isEqualTo(3);

        jdbc.update(
                "UPDATE accounting_connection SET key_expires_on = ? WHERE id = ?",
                today.minusDays(1),
                connection);
        long id = validatedRequest();
        assertThat(requestStatus(id)).isEqualTo("READY");
        assertThat(odoo.partners).isEmpty();
        assertThat(worker.drain(connection)).isZero();
    }

    @Test
    void anOverpaymentWaitsInTheReview() throws Exception {
        long id = validatedRequest();
        as(
                        "ACCOUNTANT",
                        post("/api/v1/fee-requests/" + id + "/payments")
                                .content(
                                        "{\"method\":\"TRANSFER\",\"amountCents\":1300000,"
                                                + "\"paidOn\":\""
                                                + LocalDate.now(ZoneOffset.UTC)
                                                + "\"}"))
                .andExpect(status().isCreated());
        JsonNode payments = json(as("ACCOUNTANT", get(REVIEW))).get("payments");
        assertThat(payments).hasSize(1);
        assertThat(payments.get(0).get("amountCents").asLong()).isEqualTo(1_300_000);
        assertThat(odoo.payments).isEmpty();
    }

    private int warned() {
        return jdbc.queryForObject(
                "SELECT key_warned_days FROM accounting_connection WHERE id = ?",
                Integer.class,
                connection);
    }
}
