package com.example.backend.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
 * SF-25, lot 2.3 : file comptable contre un faux Odoo. Chaque requête est réellement validée
 * (l'envoi part après le commit), puis l'agence de test est effacée.
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AccountingOutboxBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "SF25-FILE";
    private static final String ICE = "001234567000089";

    @Autowired private AccountingUrlPolicy urls;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DossierRepository dossiers;
    @Autowired private BillingPartyRepository parties;
    @Autowired private FeeInvoiceRequestRepository requests;
    @Autowired private AccountingOutboxWorker worker;

    private FakeOdooServer odoo;

    @BeforeEach
    void startOdoo() throws Exception {
        odoo = new FakeOdooServer();
        urls.setAllowLocal(true);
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
                        .with(asUser(ORG, role.toLowerCase() + "-file", role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    /** Odoo relié, avec journal des ventes, journaux de règlement, TVA 20 % et article. */
    private long connectOdoo() throws Exception {
        return connectOdoo(odoo.url());
    }

    private long connectOdoo(String url) throws Exception {
        as(
                        "ADMIN",
                        post("/api/v1/integrations/accounting/connection")
                                .content(
                                        "{\"baseUrl\":\""
                                                + url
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
                                                + "\"remoteId\":21},{\"usage\":\"CHECK\","
                                                + "\"remoteId\":22},{\"usage\":\"TRANSFER\","
                                                + "\"remoteId\":22}],"
                                                + "\"fees\":[{\"feeKind\":\"SALE_COMMISSION\","
                                                + "\"remoteId\":31}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.missing.length()").value(0));
        return jdbc.queryForObject(
                "SELECT id FROM accounting_connection WHERE active_org_id = ?", Long.class, ORG);
    }

    /** Demande en préparation : 10 000,00 MAD HT à 20 %, pour une entreprise. */
    private long draftRequest() {
        Dossier d = new Dossier();
        d.setOrgId(ORG);
        d.setCaseType("CRM_LEAD_BUY");
        d.setLeadName("File comptable");
        d.setLeadPhone("+212688" + System.nanoTime() % 1_000_000);
        d.setStatus(DossierStatus.NEW);
        d.setStatusCode("CRM_NEW");
        d = dossiers.save(d);
        BillingParty p = new BillingParty();
        p.setOrgId(ORG);
        p.setKind(BillingPartyKind.COMPANY);
        p.setLegalName("Société Acheteuse SARL");
        p.setIce(ICE);
        p.setCity("Casablanca");
        p = parties.save(p);
        FeeInvoiceRequest r = FeeInvoiceRequest.invoice(ORG, d.getId(), null);
        r.setBillingParty(p);
        r.replaceLines(
                List.of(
                        new FeeInvoiceLine(
                                "Honoraires de vente", FeeKind.SALE_COMMISSION, 1, 1_000_000, 20,
                                null)));
        return requests.save(r).getId();
    }

    private ResultActions validate(long id) throws Exception {
        return as("ACCOUNTANT", post("/api/v1/fee-requests/" + id + "/validate"))
                .andDo(r -> {
                    if (r.getResponse().getStatus() != 200) {
                        System.out.println("VALIDATE " + r.getResponse().getContentAsString());
                    }
                });
    }

    private JsonNode request(long id) throws Exception {
        return json(as("ACCOUNTANT", get("/api/v1/fee-requests/" + id)).andExpect(status().isOk()));
    }

    private String op(String operation, long subject, String column) {
        return jdbc.queryForObject(
                "SELECT " + column + " FROM accounting_outbox WHERE org_id = ? AND operation = ?"
                        + " AND subject_id = ?",
                String.class,
                ORG,
                operation,
                subject);
    }

    /** Fait comme si le délai avant le prochain essai était écoulé. */
    private void dueNow() {
        jdbc.update(
                "UPDATE accounting_outbox SET next_attempt_at = ? WHERE org_id = ?",
                LocalDateTime.now().minusSeconds(1),
                ORG);
    }

    // ---- Tests ----

    @Test
    void validatedRequestIsIssuedByOdoo_thenPaid_paymentCancelled_andCredited() throws Exception {
        connectOdoo();
        long id = draftRequest();

        validate(id).andExpect(status().isOk());
        JsonNode issued = request(id);
        assertThat(issued.get("status").asText()).isEqualTo("ISSUED");
        assertThat(issued.get("legalNumber").asText()).isEqualTo("INV/2026/00001");
        assertThat(odoo.partners).hasSize(1);
        JsonNode partner = odoo.partners.values().iterator().next();
        assertThat(partner.get("ref").asText()).startsWith("AT-" + ORG + "-P");
        assertThat(partner.get("vat").asText()).isEqualTo(ICE);
        JsonNode move = odoo.moves.values().iterator().next();
        assertThat(move.get("ref").asText()).isEqualTo("AT-" + ORG + "-" + id);
        assertThat(move.get("amount_total").decimalValue()).isEqualByComparingTo("12000.00");
        assertThat(op("INVOICE", id, "status")).isEqualTo("SYNCED");

        // Chèque encaissé : envoyé et lettré dans Odoo.
        as(
                        "ACCOUNTANT",
                        post("/api/v1/fee-requests/" + id + "/payments")
                                .content(
                                        "{\"method\":\"CHECK\",\"amountCents\":1200000,"
                                                + "\"paidOn\":\""
                                                + LocalDate.now()
                                                + "\",\"reference\":\"0012345\","
                                                + "\"bank\":\"Attijariwafa\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PAID"));
        long paymentId =
                jdbc.queryForObject(
                        "SELECT id FROM fee_payment WHERE org_id = ?", Long.class, ORG);
        assertThat(op("PAYMENT", paymentId, "status")).isEqualTo("SYNCED");
        assertThat(odoo.payments).hasSize(1);
        JsonNode payment = odoo.payments.values().iterator().next();
        assertThat(payment.get("memo").asText()).isEqualTo("AT-" + ORG + "-R" + paymentId);
        assertThat(move.get("amount_residual").decimalValue()).isEqualByComparingTo("0");

        // Chèque rejeté : l'annulation part dans Odoo.
        as(
                        "ACCOUNTANT",
                        post("/api/v1/fee-payments/" + paymentId + "/cancel")
                                .content("{\"reason\":\"Chèque rejeté\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ISSUED"));
        assertThat(op("PAYMENT_CANCEL", paymentId, "status")).isEqualTo("SYNCED");
        assertThat(payment.get("state").asText()).isEqualTo("canceled");

        // Avoir total : émis par Odoo, lié à la facture, qui passe à « annulée par avoir ».
        as(
                        "ACCOUNTANT",
                        post("/api/v1/fee-requests/" + id + "/credit-notes")
                                .content("{\"reason\":\"Vente annulée\"}"))
                .andExpect(status().isCreated());
        long noteId =
                jdbc.queryForObject(
                        "SELECT id FROM fee_invoice_request WHERE org_id = ? AND kind ="
                                + " 'CREDIT_NOTE'",
                        Long.class,
                        ORG);
        JsonNode note = request(noteId);
        assertThat(note.get("status").asText()).isEqualTo("ISSUED");
        assertThat(note.get("legalNumber").asText()).isEqualTo("RINV/2026/00001");
        JsonNode refund =
                odoo.moves.values().stream()
                        .filter(m -> m.get("move_type").asText().equals("out_refund"))
                        .findFirst()
                        .orElseThrow();
        assertThat(refund.get("reversed_entry_id").asLong()).isEqualTo(move.get("id").asLong());
        assertThat(request(id).get("status").asText()).isEqualTo("CREDITED");

        // Le journal des échanges ne garde ni clé ni trace technique.
        List<String> messages =
                jdbc.queryForList(
                        "SELECT COALESCE(message, '') FROM accounting_sync_log WHERE org_id = ?",
                        String.class,
                        ORG);
        assertThat(messages).isNotEmpty().noneMatch(m -> m.contains(odoo.apiKey));
        assertThat(messages).noneMatch(m -> m.contains("Traceback"));
    }

    @Test
    void aLostReplyIsFoundAgain_neverCreatedTwice() throws Exception {
        long connection = connectOdoo();
        long id = draftRequest();
        odoo.loseNextMoveReply = true;

        validate(id).andExpect(status().isOk());
        assertThat(request(id).get("status").asText()).isEqualTo("ISSUING");
        assertThat(op("INVOICE", id, "attempts")).isEqualTo("1");
        assertThat(odoo.moves).hasSize(1);

        dueNow();
        worker.drain(connection);
        JsonNode r = request(id);
        assertThat(r.get("status").asText()).isEqualTo("ISSUED");
        assertThat(r.get("legalNumber").asText()).isEqualTo("INV/2026/00001");
        assertThat(odoo.moves).hasSize(1);
        assertThat(odoo.count("account.move", "create")).isEqualTo(1);
    }

    @Test
    void totalsThatDifferByOneCentStayDraftAndGoToReview() throws Exception {
        connectOdoo();
        long id = draftRequest();
        odoo.totalsOffByOneCent = true;

        validate(id).andExpect(status().isOk());
        JsonNode r = request(id);
        assertThat(r.get("status").asText()).isEqualTo("REVIEW");
        assertThat(r.get("legalNumber").isNull()).isTrue();
        assertThat(op("INVOICE", id, "status")).isEqualTo("MANUAL_REVIEW");
        assertThat(op("INVOICE", id, "last_error_code")).isEqualTo("ACCOUNTING_TOTALS_MISMATCH");
        assertThat(odoo.moves.values().iterator().next().get("state").asText()).isEqualTo("draft");
        assertThat(odoo.count("account.move", "action_post")).isZero();
    }

    @Test
    void aClosedPeriodOrABusinessRefusalGoesToReviewWithoutRetry() throws Exception {
        connectOdoo();
        odoo.lockDate = LocalDate.now().plusMonths(1).toString();
        as("ADMIN", post("/api/v1/integrations/accounting/connection/refresh-setup"))
                .andExpect(status().isOk());
        long closed = draftRequest();
        validate(closed).andExpect(status().isOk());
        assertThat(request(closed).get("status").asText()).isEqualTo("REVIEW");
        assertThat(op("INVOICE", closed, "last_error_code")).isEqualTo("ACCOUNTING_PERIOD_CLOSED");
        assertThat(odoo.moves).isEmpty();

        odoo.lockDate = "2026-06-30";
        as("ADMIN", post("/api/v1/integrations/accounting/connection/refresh-setup"))
                .andExpect(status().isOk());
        odoo.postError = "The partner's ICE is not valid.";
        long refused = draftRequest();
        validate(refused).andExpect(status().isOk());
        assertThat(op("INVOICE", refused, "status")).isEqualTo("MANUAL_REVIEW");
        assertThat(op("INVOICE", refused, "last_error_message")).contains("ICE is not valid");
        assertThat(op("INVOICE", refused, "attempts")).isEqualTo("0");
    }

    @Test
    void anOutageIsRetriedLater_thenFailsAfterEightAttempts() throws Exception {
        long connection = connectOdoo();
        long id = draftRequest();
        odoo.failWith = 503;

        validate(id).andExpect(status().isOk());
        long party = requests.findById(id).orElseThrow().getBillingParty().getId();
        // Le client n'a pas pu être créé : la facture n'est pas encore partie.
        assertThat(request(id).get("status").asText()).isEqualTo("READY");
        assertThat(request(id).get("legalNumber").isNull()).isTrue();
        assertThat(op("PARTNER", party, "attempts")).isEqualTo("1");
        LocalDateTime next =
                jdbc.queryForObject(
                                "SELECT next_attempt_at FROM accounting_outbox WHERE org_id = ? AND"
                                        + " operation = 'PARTNER'",
                                java.sql.Timestamp.class,
                                ORG)
                        .toLocalDateTime();
        // Odoo a demandé 120 s : plus que les 30 s du premier délai.
        assertThat(next).isAfter(LocalDateTime.now().plusSeconds(100));
        assertThat(worker.drain(connection)).isZero();

        for (int i = 0; i < 7; i++) {
            dueNow();
            worker.drain(connection);
        }
        assertThat(op("PARTNER", party, "status")).isEqualTo("FAILED");
        assertThat(op("PARTNER", party, "attempts")).isEqualTo("8");
        assertThat(op("INVOICE", id, "status")).isEqualTo("PENDING");
    }

    @Test
    void twoWorkersAtOnceSendTheInvoiceOnce() throws Exception {
        long connection = connectOdoo();
        long id = draftRequest();
        odoo.failWith = 503;
        validate(id).andExpect(status().isOk());
        odoo.failWith = 0;
        odoo.slowMoveCreateMs = 400;
        dueNow();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> runs =
                    List.of(
                            pool.submit(
                                    () -> {
                                        start.await();
                                        return worker.drain(connection);
                                    }),
                            pool.submit(
                                    () -> {
                                        start.await();
                                        return worker.drain(connection);
                                    }));
            start.countDown();
            for (Future<Integer> run : runs) {
                run.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(odoo.count("account.move", "create")).isEqualTo(1);
        assertThat(odoo.count("res.partner", "create")).isEqualTo(1);
        assertThat(request(id).get("status").asText()).isEqualTo("ISSUED");
    }

    @Test
    void aRefusedKeyPausesTheQueueWithoutLosingAnAttempt() throws Exception {
        long connection = connectOdoo();
        long id = draftRequest();
        odoo.apiKey = "cle-revoquee";

        validate(id).andExpect(status().isOk());
        long party = requests.findById(id).orElseThrow().getBillingParty().getId();
        assertThat(op("PARTNER", party, "status")).isEqualTo("PENDING");
        assertThat(op("PARTNER", party, "attempts")).isEqualTo("0");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM integration_connection WHERE org_id = ?",
                                String.class,
                                ORG))
                .isEqualTo("A_RECONNECTER");
        assertThat(worker.drain(connection)).isZero();
    }

    @Test
    void messagesOlderThan24MonthsAreErased_theRowStays() throws Exception {
        connectOdoo();
        long id = draftRequest();
        validate(id).andExpect(status().isOk());
        jdbc.update(
                "UPDATE accounting_sync_log SET created_at = ? WHERE org_id = ?",
                LocalDateTime.now().minusMonths(25),
                ORG);
        assertThat(worker.purgeOldMessages()).isPositive();
        assertThat(
                        jdbc.queryForList(
                                "SELECT message FROM accounting_sync_log WHERE org_id = ?",
                                String.class,
                                ORG))
                .isNotEmpty()
                .containsOnlyNulls();
    }

    private void unlink() throws Exception {
        as("ADMIN", delete("/api/v1/integrations/accounting/connection"))
                .andExpect(status().isOk());
    }

    private JsonNode review() throws Exception {
        return json(as("ACCOUNTANT", get("/api/v1/accounting/review")).andExpect(status().isOk()))
                .get("operations");
    }

    private ResultActions pay(long id) throws Exception {
        return as(
                "ACCOUNTANT",
                post("/api/v1/fee-requests/" + id + "/payments")
                        .content(
                                "{\"method\":\"TRANSFER\",\"amountCents\":1200000,\"paidOn\":\""
                                        + LocalDate.now()
                                        + "\",\"reference\":\"V1\"}"));
    }

    /** Les factures émises restent dans l'ancien logiciel ; les nouvelles vont au nouveau. */
    @Test
    void anotherSoftwareTakesOver_theOldInvoicesStayReadOnly_untilTheAgencyComesBack()
            throws Exception {
        long first = connectOdoo();
        long issued = draftRequest();
        validate(issued).andExpect(status().isOk());
        unlink();
        try (FakeOdooServer other = new FakeOdooServer()) {
            long second = connectOdoo(other.url());
            assertThat(second).isNotEqualTo(first);

            assertThat(request(issued).get("legalNumber").asText()).isEqualTo("INV/2026/00001");
            assertThat(request(issued).get("replacedSoftware").asText()).contains(odoo.url());
            pay(issued)
                    .andExpect(status().isConflict())
                    .andExpect(
                            jsonPath("$.detail", containsString("ACCOUNTING_SOFTWARE_REPLACED")));
            as(
                            "ACCOUNTANT",
                            post("/api/v1/fee-requests/" + issued + "/credit-notes")
                                    .content("{\"reason\":\"Erreur\"}"))
                    .andExpect(status().isConflict());

            long next = draftRequest();
            validate(next).andExpect(status().isOk());
            assertThat(request(next).get("status").asText()).isEqualTo("ISSUED");
            assertThat(request(next).get("replacedSoftware").isNull()).isTrue();
            assertThat(other.moves).hasSize(1);
            assertThat(odoo.moves).hasSize(1);
            pay(next).andExpect(status().isCreated());

            // Retour au premier logiciel : il reprend ses factures et ses correspondances.
            unlink();
            assertThat(connectOdoo()).isEqualTo(first);
            pay(issued).andExpect(status().isCreated());
            assertThat(odoo.payments).hasSize(1);
            assertThat(request(next).get("replacedSoftware").asText()).contains(other.url());
        }
    }

    /** Une facture jamais partie attend une décision, puis part une seule fois au nouveau. */
    @Test
    void whatWasNotSentGoesToReview_thenToTheNewSoftwareOnRequest() throws Exception {
        connectOdoo();
        long id = draftRequest();
        odoo.failWith = 503;
        validate(id).andExpect(status().isOk());
        unlink();
        try (FakeOdooServer other = new FakeOdooServer()) {
            connectOdoo(other.url());
            assertThat(other.moves).isEmpty();
            JsonNode ops = review();
            assertThat(ops).hasSize(1);
            assertThat(ops.get(0).get("errorCode").asText())
                    .isEqualTo("ACCOUNTING_SOFTWARE_REPLACED");
            assertThat(ops.get(0).get("message").asText()).contains("avant l'envoi");
            assertThat(ops.get(0).get("actions").toString())
                    .isEqualTo("[\"RETRY\",\"HANDLED\",\"CANCEL\"]");
            String op = "/api/v1/accounting/review/" + ops.get(0).get("id").asLong();
            as("ACCOUNTANT", post(op + "/link").content("{\"remoteId\":1001}"))
                    .andExpect(status().isConflict());

            as("ACCOUNTANT", post(op + "/retry")).andExpect(status().isOk());
            assertThat(request(id).get("status").asText()).isEqualTo("ISSUED");
            assertThat(request(id).get("replacedSoftware").isNull()).isTrue();
            assertThat(other.moves).hasSize(1);
            assertThat(review()).isEmpty();
            as("ACCOUNTANT", post(op + "/retry")).andExpect(status().isConflict());
        }
    }

    /** Retour à l'ancien logiciel : la facture relancée y part avec son client. */
    @Test
    void comingBackToTheOldSoftwareSendsTheClientAgainWithTheInvoice() throws Exception {
        long first = connectOdoo();
        long id = draftRequest();
        odoo.failWith = 503;
        validate(id).andExpect(status().isOk());
        odoo.failWith = 0;
        unlink();
        try (FakeOdooServer other = new FakeOdooServer()) {
            connectOdoo(other.url());
            unlink();
            assertThat(connectOdoo()).isEqualTo(first);
            long op = review().get(0).get("id").asLong();
            as("ACCOUNTANT", post("/api/v1/accounting/review/" + op + "/retry"))
                    .andExpect(status().isOk());
            assertThat(request(id).get("status").asText()).isEqualTo("ISSUED");
            assertThat(odoo.partners).hasSize(1);
            assertThat(odoo.moves).hasSize(1);
            assertThat(other.moves).isEmpty();
        }
    }

    /** La réponse s'est perdue : Atlas prévient que l'ancien logiciel a peut-être la facture. */
    @Test
    void anInvoiceMaybeReceivedIsAnnouncedAsSuch_andCanBeMarkedHandled() throws Exception {
        connectOdoo();
        long id = draftRequest();
        odoo.loseNextMoveReply = true;
        validate(id).andExpect(status().isOk());
        assertThat(odoo.moves).hasSize(1);
        unlink();
        try (FakeOdooServer other = new FakeOdooServer()) {
            connectOdoo(other.url());
            JsonNode op = review().get(0);
            assertThat(op.get("message").asText()).contains("vérifiez que l'ancien");
            as(
                            "ACCOUNTANT",
                            post("/api/v1/accounting/review/" + op.get("id").asLong() + "/handled")
                                    .content("{\"legalNumber\":\"INV/2026/00077\"}"))
                    .andExpect(status().isOk());
            assertThat(request(id).get("legalNumber").asText()).isEqualTo("INV/2026/00077");
            assertThat(request(id).get("replacedSoftware").asText()).contains(odoo.url());
            assertThat(other.moves).isEmpty();
        }
    }

    /** Même logiciel à une autre adresse : la dernière facture s'y retrouve, rien n'est figé. */
    @Test
    void theSameSoftwareAtANewAddressKeepsItsInvoices() throws Exception {
        long connection = connectOdoo();
        long id = draftRequest();
        validate(id).andExpect(status().isOk());
        unlink();
        assertThat(connectOdoo(odoo.url().replace("127.0.0.1", "localhost")))
                .isEqualTo(connection);
        assertThat(request(id).get("replacedSoftware").isNull()).isTrue();
        pay(id).andExpect(status().isCreated());
        assertThat(odoo.payments).hasSize(1);
    }
}
