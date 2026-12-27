package com.example.backend.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.accounting.connector.AccountingEndpoint.Transport;
import com.example.backend.accounting.connector.AccountingProbe;
import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-25, lot 2.1 : demandes de facture d'honoraires depuis un dossier gagné, calculs au centime,
 * droits, validation, verrou d'une facture émise, avoirs et règlements.
 */
@BackendE2ETest
class FeeRequestBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-FEE-A";
    private static final String OTHER = "ORG-FEE-B";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FeeInvoiceRequestRepository requests;
    @Autowired private IntegrationConnectionRepository connections;
    @Autowired private AgencyStates agencies;
    @Autowired private AccountingConnectionRepository accountingConnections;
    @Autowired private AccountingTaxMappingRepository taxMappings;
    @Autowired private AccountingJournalMappingRepository journalMappings;
    @Autowired private AccountingFeeMappingRepository feeMappings;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    private ResultActions call(MockHttpServletRequestBuilder b, String org, String sub, String role)
            throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, org)
                        .with(asUser(org, sub, role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private ResultActions as(String role, MockHttpServletRequestBuilder b) throws Exception {
        return call(b, ORG, role.toLowerCase() + "-1", role);
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private Long dossier(DossierStatus status) {
        Dossier d =
                data.dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Client honoraires")
                        .withLeadPhone("+212600009" + (int) (Math.random() * 900 + 100))
                        .withStatus(status)
                        .persist();
        return d.getId();
    }

    /** Mandat de l'agence sur ce dossier : honoraire en pourcentage ou forfait, et payeur. */
    private void mandate(Long dossierId, String kind, String value, String payer) {
        LocalDateTime now = LocalDateTime.now();
        long key = System.nanoTime();
        // Le mandat cite un bien qui existe (clé fk_mandate_property, V246).
        jdbc.update(
                "INSERT INTO property (owner_org_id, title, transaction_type, city,"
                        + " verification_status, created_at, updated_at) VALUES ('OWN-FEE', ?,"
                        + " 'SALE', 'Casablanca', 'NONE', ?, ?)",
                "Bien " + key,
                now,
                now);
        Long property =
                jdbc.queryForObject(
                        "SELECT MAX(id) FROM property WHERE title = ?", Long.class, "Bien " + key);
        jdbc.update(
                "INSERT INTO mandate (owner_org_id, agency_org_id, property_id, request_id,"
                        + " proposal_id, mandate_type, duration_months, commission_kind,"
                        + " commission_value, commission_payer, status, starts_at, ends_at,"
                        + " dossier_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, 'SIMPLE', 3,"
                        + " ?, ?, ?, 'MANDATE_COMPLETED', ?, ?, ?, ?, ?)",
                "OWN-FEE",
                ORG,
                property,
                key,
                key,
                kind,
                new java.math.BigDecimal(value),
                payer,
                now.minusMonths(2),
                now.plusMonths(1),
                dossierId,
                now,
                now);
    }

    private long party(String body) throws Exception {
        return json(as("ADMIN", post("/api/v1/accounting/billing-parties").content(body))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private long company() throws Exception {
        return party(
                "{\"kind\":\"COMPANY\",\"legalName\":\"Société Acheteuse SARL\","
                        + "\"ice\":\"001234567000089\",\"taxId\":\"12345678\","
                        + "\"rcNumber\":\"45678\",\"rcCourt\":\"Casablanca\"}");
    }

    /** Logiciel relié, sans correspondance encore. */
    private AccountingConnection connectAccounting() {
        IntegrationConnection c =
                IntegrationConnection.forOrg(
                        ORG, IntegrationProvider.ODOO, IntegrationProduct.ACCOUNTING, "odoo-fee");
        c.storeTokens("cle", null, null);
        c.moveTo(ConnectionStatus.CONNECTEE, LocalDateTime.now());
        c = connections.saveAndFlush(c);
        AccountingConnection a = new AccountingConnection(ORG, c.getId(), IntegrationProvider.ODOO);
        a.applyProbe(
                "https://agence.odoo.com",
                "agence",
                null,
                null,
                new AccountingProbe(
                        "19.0", Transport.ODOO_JSON2, null, 1L, "Agence", null, null, null, null));
        return accountingConnections.saveAndFlush(a);
    }

    /** Journal des ventes, TVA à 20 % et article des honoraires de vente. */
    private void mapAccounting(AccountingConnection a) {
        taxMappings.saveAndFlush(
                new AccountingTaxMapping(ORG, a.getId(), 20, null, 11, "TVA 20 %", "4455"));
        journalMappings.saveAndFlush(
                new AccountingJournalMapping(
                        ORG, a.getId(), JournalUsage.SALES, 21, "Ventes", null));
        feeMappings.saveAndFlush(
                new AccountingFeeMapping(
                        ORG, a.getId(), FeeKind.SALE_COMMISSION, 31, "Honoraires", "7124"));
    }

    /** Le logiciel a émis la demande sous ce numéro (ce que fera le lot 2.3). */
    private void issue(long id, String number) {
        FeeInvoiceRequest r = requests.findById(id).orElseThrow();
        r.markIssued(number, LocalDateTime.now());
        requests.saveAndFlush(r);
    }

    /** Dossier gagné, mandat de 3 % payé par le vendeur, prix final 1 000 000 MAD. */
    private long preparedInvoice() throws Exception {
        Long d = dossier(DossierStatus.WON);
        mandate(d, "PERCENT", "3.00", "SELLER");
        return json(as(
                                "AGENT",
                                post("/api/v1/dossiers/" + d + "/fee-requests")
                                        .content("{\"salePriceCents\":100000000}"))
                        .andExpect(status().isCreated()))
                .get(0)
                .get("id")
                .asLong();
    }

    /** Facture émise par le logiciel relié, avec ses correspondances (avoirs, règlements). */
    private long issuedInvoice() throws Exception {
        if (accountingConnections.findByOrgId(ORG).isEmpty()) {
            mapAccounting(connectAccounting());
        }
        long id = preparedInvoice();
        String body = "{\"billingPartyId\":" + company() + "}";
        as("AGENT", put("/api/v1/fee-requests/" + id).content(body))
                .andExpect(status().isOk());
        issue(id, "FA2026-0042");
        return id;
    }

    @Test
    void preparesFromTheMandateOfAWonDossier_withoutEverNumberingIt() throws Exception {
        Long open = dossier(DossierStatus.NEW);
        as("AGENT", post("/api/v1/dossiers/" + open + "/fee-requests").content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("DOSSIER_NOT_WON")));

        Long d = dossier(DossierStatus.WON);
        mandate(d, "PERCENT", "3.00", "SELLER");
        as("AGENT", post("/api/v1/dossiers/" + d + "/fee-requests").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("SALE_PRICE_REQUIRED")));

        JsonNode r =
                json(as(
                                        "AGENT",
                                        post("/api/v1/dossiers/" + d + "/fee-requests")
                                                .content("{\"salePriceCents\":100000000}"))
                                .andExpect(status().isCreated()))
                        .get(0);
        assertThat(r.get("status").asText()).isEqualTo("DRAFT");
        assertThat(r.get("payer").asText()).isEqualTo("SELLER");
        assertThat(r.get("title").asText()).isEqualTo("Demande n° " + r.get("id").asLong());
        assertThat(r.get("notice").asText()).isEqualTo("Demande de facture, ne vaut pas facture");
        assertThat(r.get("legalNumber").isNull()).isTrue();
        assertThat(r.get("atlasRef").asText()).isEqualTo("AT-" + ORG + "-" + r.get("id").asLong());
        JsonNode line = r.get("lines").get(0);
        assertThat(line.get("label").asText())
                .isEqualTo("Honoraires d'agence : 3 % du prix de vente");
        assertThat(line.get("totalHtCents").asLong()).isEqualTo(3_000_000);
        assertThat(line.get("tvaRate").asInt()).isEqualTo(20);
        assertThat(r.get("totalTvaCents").asLong()).isEqualTo(600_000);
        assertThat(r.get("totalTtcCents").asLong()).isEqualTo(3_600_000);

        // Une seule demande par payeur tant qu'elle n'est pas annulée.
        as(
                        "AGENT",
                        post("/api/v1/dossiers/" + d + "/fee-requests")
                                .content("{\"salePriceCents\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("FEE_REQUEST_EXISTS")));
        as("AGENT", get("/api/v1/dossiers/" + d + "/fee-requests"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    /** Vente côté acheteur : pas de mandat Atlas, la demande se prépare et se complète à la main. */
    @Test
    void aWonDossierWithoutMandateIsInvoicedToItsClient() throws Exception {
        for (String body : List.of("{}", "{\"salePriceCents\":100000000}")) {
            Long d = dossier(DossierStatus.WON);
            JsonNode r =
                    json(as("AGENT", post("/api/v1/dossiers/" + d + "/fee-requests").content(body))
                                    .andExpect(status().isCreated()))
                            .get(0);
            assertThat(r.get("payer").asText()).isEqualTo("BUYER");
            assertThat(r.get("lines")).isEmpty();
            as("AGENT", post("/api/v1/dossiers/" + d + "/fee-requests").content(body))
                    .andExpect(status().isConflict());
        }
        Long d = dossier(DossierStatus.WON);
        as(
                        "AGENT",
                        post("/api/v1/dossiers/" + d + "/fee-requests")
                                .content("{\"shares\":[{\"percent\":100}]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void sharedFeesGiveOneRequestPerPayer_summingToTheCent() throws Exception {
        Long d = dossier(DossierStatus.WON);
        mandate(d, "FLAT", "10000.01", "SHARED");

        JsonNode both =
                json(as("MANAGER", post("/api/v1/dossiers/" + d + "/fee-requests").content("{}"))
                        .andExpect(status().isCreated()));
        assertThat(both).hasSize(2);
        assertThat(both.get(0).get("payer").asText()).isEqualTo("SELLER");
        assertThat(both.get(1).get("payer").asText()).isEqualTo("BUYER");
        assertThat(both.get(0).get("sharePercent").asInt()).isEqualTo(50);
        long seller = both.get(0).get("totalHtCents").asLong();
        long buyer = both.get(1).get("totalHtCents").asLong();
        assertThat(seller + buyer).isEqualTo(1_000_001);
        assertThat(both.get(0).get("lines").get(0).get("feeKind").asText()).isEqualTo("FLAT_FEE");

        Long d2 = dossier(DossierStatus.WON);
        mandate(d2, "PERCENT", "2.5", "SHARED");
        as(
                        "MANAGER",
                        post("/api/v1/dossiers/" + d2 + "/fee-requests")
                                .content(
                                        "{\"salePriceCents\":100000000,\"shares\":["
                                                + "{\"payer\":\"SELLER\",\"percent\":70},"
                                                + "{\"payer\":\"BUYER\",\"percent\":20}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("SHARES_NOT_100")));
    }

    @Test
    void linesAreComputedLineByLine_andOnlyMoroccanRatesAreAccepted() throws Exception {
        long id = preparedInvoice();
        as(
                        "AGENT",
                        put("/api/v1/fee-requests/" + id)
                                .content(
                                        "{\"lines\":[{\"label\":\"Frais\",\"unitHtCents\":100,"
                                                + "\"tvaRate\":13}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("TVA_RATE_INVALID")));

        JsonNode r =
                json(as(
                                        "AGENT",
                                        put("/api/v1/fee-requests/" + id)
                                                .content(
                                                        "{\"lines\":["
                                                                + "{\"label\":\"Honoraires\","
                                                                + "\"feeKind\":\"SALE_COMMISSION\","
                                                                + "\"unitHtCents\":333,"
                                                                + "\"tvaRate\":7},"
                                                                + "{\"label\":\"Frais de dossier\","
                                                                + "\"quantity\":3,"
                                                                + "\"unitHtCents\":1005,"
                                                                + "\"tvaRate\":20}]}"))
                                .andExpect(status().isOk()));
        // 333 × 7 % = 23,31 → 23 ; 3015 × 20 % = 603.
        assertThat(r.get("lines").get(0).get("totalTvaCents").asLong()).isEqualTo(23);
        assertThat(r.get("lines").get(1).get("totalHtCents").asLong()).isEqualTo(3015);
        assertThat(r.get("totalHtCents").asLong()).isEqualTo(3348);
        assertThat(r.get("totalTvaCents").asLong()).isEqualTo(626);
        assertThat(r.get("totalTtcCents").asLong()).isEqualTo(3974);
    }

    @Test
    void onlyTheAdminAndTheAccountantValidate_andNothingLeavesWithoutTheSoftware()
            throws Exception {
        long id = preparedInvoice();
        as("AGENT", post("/api/v1/fee-requests/" + id + "/validate"))
                .andExpect(status().isForbidden());
        as("MANAGER", post("/api/v1/fee-requests/" + id + "/validate"))
                .andExpect(status().isForbidden());
        as("ACCOUNTANT", post("/api/v1/fee-requests/" + id + "/validate"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("BILLING_PARTY_REQUIRED")));

        as(
                        "ADMIN",
                        post("/api/v1/accounting/billing-parties")
                                .content("{\"kind\":\"COMPANY\",\"legalName\":\"Sans ICE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("ICE_REQUIRED")));
        long person = party("{\"kind\":\"PERSON\",\"legalName\":\"Mme Alami\"}");
        String chosen = "{\"billingPartyId\":" + person + "}";
        as("AGENT", put("/api/v1/fee-requests/" + id).content(chosen))
                .andExpect(status().isOk());

        as("ACCOUNTANT", post("/api/v1/fee-requests/" + id + "/validate"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_NOT_CONNECTED")));
        assertThat(requests.findById(id).orElseThrow().getStatus())
                .isEqualTo(FeeRequestStatus.DRAFT);

        AccountingConnection software = connectAccounting();
        as("ACCOUNTANT", post("/api/v1/fee-requests/" + id + "/validate"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_MAPPING_MISSING")))
                .andExpect(jsonPath("$.detail", containsString("le journal des ventes")))
                .andExpect(jsonPath("$.detail", containsString("la TVA à 20 %")))
                .andExpect(
                        jsonPath("$.detail", containsString("l'article « Honoraires de vente »")));

        mapAccounting(software);
        as("ACCOUNTANT", post("/api/v1/fee-requests/" + id + "/validate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.legalNumber").doesNotExist());
        as("AGENT", put("/api/v1/fee-requests/" + id).content("{\"lines\":[]}"))
                .andExpect(status().isConflict());
    }

    @Test
    void anIssuedInvoiceIsFrozen_andCorrectedOnlyByACreditNote() throws Exception {
        long id = issuedInvoice();
        as("ADMIN", put("/api/v1/fee-requests/" + id).content("{\"lines\":[]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("FEE_INVOICE_ISSUED")));
        as("ADMIN", post("/api/v1/fee-requests/" + id + "/cancel").content("{\"reason\":\"x\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("FEE_INVOICE_ISSUED")));
        as("ADMIN", get("/api/v1/fee-requests/" + id))
                .andExpect(jsonPath("$.title").value("Facture n° FA2026-0042"))
                .andExpect(jsonPath("$.notice").doesNotExist());
        FeeInvoiceRequest issued = requests.findById(id).orElseThrow();
        assertThatThrownBy(
                        () -> {
                            requests.delete(issued);
                            entityManager.flush();
                        })
                .hasMessageContaining("FEE_INVOICE_ISSUED");

        String why = "{\"reason\":\"x\"}";
        as("AGENT", post("/api/v1/fee-requests/" + id + "/credit-notes").content(why))
                .andExpect(status().isForbidden());
        as("ACCOUNTANT", post("/api/v1/fee-requests/" + id + "/credit-notes").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("REASON_REQUIRED")));
        long lineId = issued.getLines().get(0).getId();
        as(
                        "ACCOUNTANT",
                        post("/api/v1/fee-requests/" + id + "/credit-notes")
                                .content(
                                        "{\"reason\":\"Remise accordée\",\"lines\":[{\"lineId\":"
                                                + lineId
                                                + ",\"unitHtCents\":5000000}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("CREDIT_AMOUNT_INVALID")));
        JsonNode note =
                json(as(
                                        "ACCOUNTANT",
                                        post("/api/v1/fee-requests/" + id + "/credit-notes")
                                                .content(
                                                        "{\"reason\":\"Remise accordée\","
                                                                + "\"lines\":[{\"lineId\":"
                                                                + lineId
                                                                + ",\"unitHtCents\":500000}]}"))
                                .andExpect(status().isCreated()));
        assertThat(note.get("kind").asText()).isEqualTo("CREDIT_NOTE");
        assertThat(note.get("creditedRequestId").asLong()).isEqualTo(id);
        assertThat(note.get("title").asText()).startsWith("Demande d'avoir n° ");
        assertThat(note.get("totalTtcCents").asLong()).isEqualTo(600_000);
        assertThat(note.get("lines").get(0).get("creditedLineId").asLong()).isEqualTo(lineId);

        // L'avoir en cours compte : le reste (2 500 000 HT) seulement peut encore être crédité.
        JsonNode rest =
                json(as(
                                        "ADMIN",
                                        post("/api/v1/fee-requests/" + id + "/credit-notes")
                                                .content("{\"reason\":\"Erreur de client\"}"))
                                .andExpect(status().isCreated()));
        assertThat(rest.get("totalHtCents").asLong()).isEqualTo(2_500_000);
        as("ADMIN", post("/api/v1/fee-requests/" + id + "/credit-notes").content(why))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("NOTHING_TO_CREDIT")));
    }

    @Test
    void paymentsSettleTheInvoice_andAnOverpaymentWaitsInReview() throws Exception {
        long id = issuedInvoice();
        String today = LocalDate.now().toString();
        as(
                        "AGENT",
                        post("/api/v1/fee-requests/" + id + "/payments")
                                .content(
                                        "{\"method\":\"TRANSFER\",\"amountCents\":100,"
                                                + "\"paidOn\":\""
                                                + today
                                                + "\"}"))
                .andExpect(status().isForbidden());
        as(
                        "ACCOUNTANT",
                        post("/api/v1/fee-requests/" + id + "/payments")
                                .content(
                                        "{\"method\":\"CHECK\",\"amountCents\":100,"
                                                + "\"paidOn\":\""
                                                + today
                                                + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("CHECK_DETAILS_REQUIRED")));

        JsonNode partly =
                json(as(
                                        "ACCOUNTANT",
                                        post("/api/v1/fee-requests/" + id + "/payments")
                                                .content(
                                                        "{\"method\":\"CHECK\","
                                                                + "\"amountCents\":1000000,"
                                                                + "\"paidOn\":\""
                                                                + today
                                                                + "\",\"reference\":\"0012345\","
                                                                + "\"bank\":\"Attijariwafa\"}"))
                                .andExpect(status().isCreated()));
        assertThat(partly.get("status").asText()).isEqualTo("PARTIALLY_PAID");
        assertThat(partly.get("remainingCents").asLong()).isEqualTo(2_600_000);

        JsonNode over =
                json(as(
                                        "ACCOUNTANT",
                                        post("/api/v1/fee-requests/" + id + "/payments")
                                                .content(
                                                        "{\"method\":\"TRANSFER\","
                                                                + "\"amountCents\":2600001,"
                                                                + "\"paidOn\":\""
                                                                + today
                                                                + "\"}"))
                                .andExpect(status().isCreated()));
        assertThat(over.get("status").asText()).isEqualTo("PARTIALLY_PAID");
        assertThat(over.get("paidCents").asLong()).isEqualTo(1_000_000);
        assertThat(over.get("payments").get(1).get("status").asText()).isEqualTo("REVIEW");

        JsonNode full =
                json(as(
                                        "ADMIN",
                                        post("/api/v1/fee-requests/" + id + "/payments")
                                                .content(
                                                        "{\"method\":\"TRANSFER\","
                                                                + "\"amountCents\":2600000,"
                                                                + "\"paidOn\":\""
                                                                + today
                                                                + "\"}"))
                                .andExpect(status().isCreated()));
        assertThat(full.get("status").asText()).isEqualTo("PAID");
        assertThat(full.get("remainingCents").asLong()).isZero();

        // Chèque rejeté : annulé avec un motif, la facture redevient partiellement réglée.
        long check = full.get("payments").get(0).get("id").asLong();
        as("ACCOUNTANT", post("/api/v1/fee-payments/" + check + "/cancel").content("{}"))
                .andExpect(status().isBadRequest());
        as(
                        "ACCOUNTANT",
                        post("/api/v1/fee-payments/" + check + "/cancel")
                                .content("{\"reason\":\"Chèque rejeté\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIALLY_PAID"))
                .andExpect(jsonPath("$.paidCents").value(2_600_000))
                .andExpect(jsonPath("$.payments[0].status").value("CANCELLED"));
    }

    @Test
    void billingPartiesAreTheAgencysOwn_andACompanyKeepsAValidIce() throws Exception {
        long id = party("{\"kind\":\"PERSON\",\"legalName\":\"M. Bennani\"}");
        as(
                        "ACCOUNTANT",
                        put("/api/v1/accounting/billing-parties/" + id)
                                .content(
                                        "{\"kind\":\"COMPANY\",\"legalName\":\"Bennani SARL\","
                                                + "\"ice\":\"1234\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("ICE_REQUIRED")));
        as(
                        "ACCOUNTANT",
                        put("/api/v1/accounting/billing-parties/" + id)
                                .content(
                                        "{\"kind\":\"COMPANY\",\"legalName\":\"Bennani SARL\","
                                                + "\"ice\":\"001 234 567 000 089\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ice").value("001234567000089"))
                .andExpect(jsonPath("$.country").value("MA"))
                .andExpect(jsonPath("$.invoiceable").value(true));
        as("AGENT", get("/api/v1/accounting/billing-parties?q=bennani"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].legalName").value("Bennani SARL"));

        entityManager.flush();
        entityManager.clear();
        call(
                        put("/api/v1/accounting/billing-parties/" + id)
                                .content("{\"kind\":\"PERSON\",\"legalName\":\"Pris\"}"),
                        OTHER,
                        "admin-b",
                        "ADMIN")
                .andExpect(status().isNotFound());
    }

    @Test
    void anotherAgencyNeverSeesTheRequests_andTheModuleGatesThem() throws Exception {
        long id = preparedInvoice();
        entityManager.flush();
        entityManager.clear();
        call(get("/api/v1/fee-requests/" + id), OTHER, "admin-b", "ADMIN")
                .andExpect(status().isNotFound());

        agencies.moduleOff(ORG, Feature.ADDON_INTEGRATIONS);
        try {
            as("ADMIN", get("/api/v1/fee-requests/" + id))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.detail", containsString("FEATURE_DISABLED")));
        } finally {
            agencies.moduleOn(ORG, Feature.ADDON_INTEGRATIONS);
        }
    }
}
