package com.example.backend.accounting;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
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
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) IN"
                                + " ('public')",
                        String.class);
        // Sur PostgreSQL, les triggers de V211 refusent d'effacer un document émis : suspendus
        // le temps du nettoyage de l'agence de test, puis rétablis.
        boolean postgres = isPostgres();
        if (postgres) {
            jdbc.execute("ALTER TABLE fee_invoice_request DISABLE TRIGGER USER");
            jdbc.execute("ALTER TABLE fee_invoice_line DISABLE TRIGGER USER");
        }
        try {
            deleteRows(tables);
        } finally {
            if (postgres) {
                jdbc.execute("ALTER TABLE fee_invoice_request ENABLE TRIGGER USER");
                jdbc.execute("ALTER TABLE fee_invoice_line ENABLE TRIGGER USER");
            }
        }
    }

    private boolean isPostgres() {
        String product =
                jdbc.execute(
                        (java.sql.Connection c) -> c.getMetaData().getDatabaseProductName());
        return product != null && product.toLowerCase(java.util.Locale.ROOT).contains("postgres");
    }

    private void deleteRows(List<String> tables) {
        // Des lignes d'une même table se citent (dépendance, avoir) : H2 contrôle ligne par ligne.
        jdbc.update("UPDATE accounting_outbox SET depends_on_id = NULL WHERE org_id = ?", ORG);
        jdbc.update(
                "UPDATE fee_invoice_request SET credited_request_id = NULL WHERE org_id = ?", ORG);
        Map<String, String> blocked = new TreeMap<>();
        for (int pass = 0; pass < 8; pass++) {
            blocked.clear();
            for (String table : tables) {
                try {
                    jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", ORG);
                } catch (DataAccessException stillReferenced) {
                    blocked.put(table, stillReferenced.getMostSpecificCause().getMessage());
                }
            }
            if (blocked.isEmpty()) {
                return;
            }
        }
        throw new IllegalStateException("Agence de test non effacée : " + blocked);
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
                                                + "\"remoteId\":21},{\"usage\":\"CHECK\","
                                                + "\"remoteId\":22},{\"usage\":\"TRANSFER\","
                                                + "\"remoteId\":22}],"
                                                + "\"fees\":[{\"feeKind\":\"SALE_COMMISSION\","
                                                + "\"remoteId\":31}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.missing.length()").value(0));
        return jdbc.queryForObject(
                "SELECT id FROM accounting_connection WHERE org_id = ?", Long.class, ORG);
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

    /** Fait comme si le délai avant le prochain essai était écoulé (dates en UTC en base). */
    private void dueNow() {
        jdbc.update(
                "UPDATE accounting_outbox SET next_attempt_at = ? WHERE org_id = ?",
                LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1),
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
                        LocalDateTime.class,
                        ORG);
        // Odoo a demandé 120 s : plus que les 30 s du premier délai.
        assertThat(next).isAfter(LocalDateTime.now(ZoneOffset.UTC).plusSeconds(100));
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
                LocalDateTime.now(ZoneOffset.UTC).minusMonths(25),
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
}
