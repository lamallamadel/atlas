package com.example.backend.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.accounting.FeeInvoiceRequest;
import com.example.backend.accounting.FeeInvoiceRequestRepository;
import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.LeadRepository;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * ADR 0015, lot 2 : contact et opportunité à Qualifié, compte et client à la conclusion, personne
 * connue proposée mais jamais reprise d'office, droits de l'agence et de l'agent.
 */
@BackendE2ETest
class DealConversionBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-CONVERSION";
    private static final String OTHER = "ORG-CONVERSION-B";

    @Autowired private EntityManager em;
    @Autowired private LeadRepository leads;
    @Autowired private ContactRepository contacts;
    @Autowired private AccountRepository accounts;
    @Autowired private ConsentementRepository consents;
    @Autowired private FeeInvoiceRequestRepository invoices;
    @Autowired private DealConversionService conversion;
    @Autowired private JdbcTemplate jdbc;

    private RequestPostProcessor admin;
    private RequestPostProcessor amine;
    private RequestPostProcessor salma;

    @BeforeEach
    void users() {
        admin = asUser(ORG, "admin-conv", "ADMIN");
        amine = asUser(ORG, "agent-amine", "AGENT");
        salma = asUser(ORG, "agent-salma", "AGENT");
    }

    @Test
    void lead_thenContactAndDeal_thenCustomerAndAccount() throws Exception {
        long id = create(admin, "CRM_LEAD_BUY", "0611000001");
        Dossier d = dossier(id);
        assertThat(d.getOpportunityId()).isNull();
        assertThat(leads.findById(d.getLeadId()).orElseThrow().getPhone())
                .isEqualTo("+212611000001");

        move(id, "CRM_QUALIFYING");
        assertThat(dossier(id).getOpportunityId()).isNull();

        move(id, "CRM_QUALIFIED");
        deal(admin, id)
                .andExpect(jsonPath("$.converted").value(true))
                .andExpect(jsonPath("$.kind").value("PURCHASE"))
                .andExpect(jsonPath("$.contact.displayName").value("Samira Alami"))
                .andExpect(jsonPath("$.accounts.length()").value(0));

        move(id, "CRM_VISIT_PLANNED");
        move(id, "CRM_CLOSED_WON");
        JsonNode deal = json(deal(admin, id));
        assertThat(deal.at("/accounts/0/kind").asText()).isEqualTo("PURCHASE");
        assertThat(deal.at("/accounts/0/status").asText()).isEqualTo("OPEN");
        assertThat(deal.at("/accounts/0/dossierId").asLong()).isEqualTo(id);

        call(get("/api/v1/customers").param("q", "samira"), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].active").value(true))
                .andExpect(jsonPath("$.content[0].contacts[0].role").value("HOLDER"));
        call(get("/api/v1/contacts/" + deal.at("/contact/id").asLong()), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dossiers[0].id").value(id))
                .andExpect(jsonPath("$.customers[0].accounts.length()").value(1));
    }

    @Test
    void customers_showTheirClientSpaceAccess() throws Exception {
        long id = won("0611000041");
        call(get("/api/v1/customers").param("q", "samira"), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].space.state").value("NONE"))
                .andExpect(jsonPath("$.content[0].accounts[0].dossierId").value(id));
        // Un lien envoyé sur le dossier de l'affaire ouvre l'accès du client.
        call(
                        json(
                                post("/api/v1/dossiers/" + id + "/client-space/invitations"),
                                Map.of("channel", "LINK")),
                        admin)
                .andExpect(status().isOk());
        call(get("/api/v1/customers").param("q", "samira"), admin)
                .andExpect(jsonPath("$.content[0].space.state").value("ACTIVE"))
                .andExpect(jsonPath("$.content[0].space.until").isNotEmpty());
    }

    @Test
    void leads_areTheOpenDossiersNotYetQualified() throws Exception {
        long open = create(admin, "CRM_LEAD_BUY", "0611000031");
        move(create(admin, "CRM_LEAD_BUY", "0611000032"), "CRM_CLOSED_LOST");
        create(admin, "CRM_MANDATE_SALE", "0611000033");
        call(get("/api/v1/leads"), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].dossierId").value(open))
                .andExpect(jsonPath("$.content[0].phone").value("+212611000031"));
        call(get("/api/v1/leads").param("q", "inconnu"), admin)
                .andExpect(jsonPath("$.totalElements").value(0));
        move(open, "CRM_QUALIFIED");
        call(get("/api/v1/leads"), admin).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void opportunities_areListedByKindAndState() throws Exception {
        long buy = create(admin, "CRM_LEAD_BUY", "0611000041");
        call(get("/api/v1/opportunities"), admin).andExpect(jsonPath("$.totalElements").value(0));
        move(buy, "CRM_QUALIFIED");
        long mandate = create(admin, "CRM_MANDATE_SALE", "0611000042");
        move(mandate, "CRM_MANDATE_SIGNED");

        call(get("/api/v1/opportunities"), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        call(get("/api/v1/opportunities").param("kind", "PURCHASE"), admin)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].dossierId").value(buy))
                .andExpect(jsonPath("$.content[0].kind").value("PURCHASE"));
        call(get("/api/v1/opportunities").param("q", "0611000042"), admin)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].dossierId").value(mandate));

        move(buy, "CRM_CLOSED_LOST");
        call(get("/api/v1/opportunities").param("kind", "PURCHASE"), admin)
                .andExpect(jsonPath("$.totalElements").value(0));
        call(get("/api/v1/opportunities").param("state", "LOST"), admin)
                .andExpect(jsonPath("$.content[0].dossierId").value(buy));
    }

    @Test
    void lostLead_leavesNoContactNorDeal() throws Exception {
        long id = create(admin, "CRM_LEAD_BUY", "0611000002");
        move(id, "CRM_CLOSED_LOST");
        assertThat(dossier(id).getOpportunityId()).isNull();
        call(get("/api/v1/contacts"), admin).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void signedMandate_opensTheOwnerAccount_andLossClosesIt() throws Exception {
        long id = create(admin, "CRM_MANDATE_SALE", "0611000003");
        assertThat(dossier(id).getLeadId()).isNull();
        assertThat(dossier(id).getOpportunityId()).isNull();
        // Le propriétaire est un contact dès l'ouverture, et le reste à la signature.
        Long owner = dossier(id).getContactId();
        assertThat(owner).isNotNull();
        call(get("/api/v1/contacts/" + owner), admin)
                .andExpect(jsonPath("$.dossiers[0].id").value(id));
        deal(admin, id).andExpect(jsonPath("$.contact.id").value(owner));

        move(id, "CRM_MANDATE_SIGNED");
        deal(admin, id).andExpect(jsonPath("$.contact.id").value(owner));
        deal(admin, id)
                .andExpect(jsonPath("$.kind").value("MANDATE"))
                .andExpect(jsonPath("$.accounts[0].kind").value("SALE"))
                .andExpect(jsonPath("$.accounts[0].status").value("OPEN"));

        move(id, "CRM_CLOSED_LOST");
        deal(admin, id)
                .andExpect(jsonPath("$.accounts[0].status").value("CLOSED"))
                .andExpect(jsonPath("$.accounts[0].closeReason").value("Affaire perdue"));
    }

    @Test
    void knownPerson_isProposed_neverMerged_thenChosenByTheAgent() throws Exception {
        long first = won("0611000004");
        long known = json(deal(admin, first)).at("/contact/id").asLong();

        // Même numéro, autre écriture : deuxième contact, et le premier est proposé.
        long second = won("+212611000004");
        JsonNode deal = json(deal(admin, second));
        long duplicate = deal.at("/contact/id").asLong();
        assertThat(duplicate).isNotEqualTo(known);
        assertThat(deal.at("/candidates/0/id").asLong()).isEqualTo(known);

        call(
                        json(
                                put("/api/v1/dossiers/" + second + "/deal/contact"),
                                Map.of("contactId", known)),
                        admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contact.id").value(known));
        fresh();
        assertThat(contacts.findById(duplicate)).isEmpty();
        // Un seul client, avec ses deux comptes.
        call(get("/api/v1/customers"), admin)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].accounts.length()").value(2));
    }

    @Test
    void contactChosenBeforeQualification_isUsedByTheConversion() throws Exception {
        long first = won("0611000005");
        long known = json(deal(admin, first)).at("/contact/id").asLong();
        long second = create(admin, "CRM_LEAD_BUY", "0611000005");
        call(
                        json(
                                put("/api/v1/dossiers/" + second + "/deal/contact"),
                                Map.of("contactId", known)),
                        admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.converted").value(false));
        move(second, "CRM_QUALIFIED");
        deal(admin, second).andExpect(jsonPath("$.contact.id").value(known));
    }

    @Test
    void contact_isCorrected_andKeepsItsName() throws Exception {
        long contact = json(deal(admin, won("0611000006"))).at("/contact/id").asLong();
        call(
                        json(
                                patch("/api/v1/contacts/" + contact),
                                Map.of("email", "samira@example.com", "phone", "")),
                        admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("samira@example.com"))
                .andExpect(jsonPath("$.phone").doesNotExist())
                .andExpect(jsonPath("$.displayName").value("Samira Alami"));
        call(json(patch("/api/v1/contacts/" + contact), Map.of("displayName", " ")), admin)
                .andExpect(status().isBadRequest());
    }

    /** R-CRM-06 : une seule identité, corrigée depuis la fiche du contact ou depuis le dossier. */
    @Test
    void anIdentityCorrectedOnOneSide_isReadOnTheOther() throws Exception {
        long id = won("0611000061");
        long contact = json(deal(admin, id)).at("/contact/id").asLong();
        call(
                        json(
                                patch("/api/v1/contacts/" + contact),
                                Map.of(
                                        "displayName", "Samira Corrigée",
                                        "phone", "0611000062",
                                        "email", "samira@example.com")),
                        admin)
                .andExpect(status().isOk());
        call(get("/api/v1/dossiers/" + id), admin)
                .andExpect(jsonPath("$.leadName").value("Samira Corrigée"))
                .andExpect(jsonPath("$.leadPhone").value("+212611000062"));
        assertThat(dossier(id).getLeadEmail()).isEqualTo("samira@example.com");

        call(
                        json(
                                patch("/api/v1/dossiers/" + id + "/lead"),
                                Map.of("leadName", "Samira Dossier", "leadPhone", "0611000063")),
                        admin)
                .andExpect(status().isOk());
        call(get("/api/v1/contacts/" + contact), admin)
                .andExpect(jsonPath("$.contact.displayName").value("Samira Dossier"))
                .andExpect(jsonPath("$.contact.phone").value("+212611000063"));

        // Même après un écart ancien entre les deux fiches.
        jdbc.update("UPDATE contact SET phone = '+212611000069' WHERE id = ?", contact);
        em.clear();
        call(
                        json(
                                patch("/api/v1/dossiers/" + id + "/lead"),
                                Map.of("leadName", "Samira Dossier", "leadPhone", "0611000064")),
                        admin)
                .andExpect(status().isOk());
        fresh();
        assertThat(contacts.findById(contact).orElseThrow().getPhone())
                .isEqualTo("+212611000064");
    }

    @Test
    void account_followsItsLifeCycle() throws Exception {
        long account = json(deal(admin, won("0611000007"))).at("/accounts/0/id").asLong();
        String url = "/api/v1/accounts/" + account + "/status";
        call(json(post(url), Map.of("status", "SUSPENDED")), admin)
                .andExpect(status().isConflict());
        call(json(post(url), Map.of("status", "ACTIVE")), admin).andExpect(status().isOk());
        call(json(post(url), Map.of("status", "CLOSED")), admin).andExpect(status().isBadRequest());
        call(json(post(url), Map.of("status", "CLOSED", "reason", "Honoraires réglés")), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closedAt").exists());
        call(json(post(url), Map.of("status", "ACTIVE")), admin).andExpect(status().isConflict());
        call(get("/api/v1/customers"), admin)
                .andExpect(jsonPath("$.content[0].active").value(false));
    }

    @Test
    void anotherAgency_seesAndChangesNothing() throws Exception {
        long id = won("0611000008");
        JsonNode deal = json(deal(admin, id));
        long contact = deal.at("/contact/id").asLong();
        long account = deal.at("/accounts/0/id").asLong();
        RequestPostProcessor other = asUser(OTHER, "admin-b", "ADMIN");

        callAs(OTHER, get("/api/v1/contacts/" + contact), other).andExpect(status().isNotFound());
        callAs(OTHER, get("/api/v1/contacts"), other)
                .andExpect(jsonPath("$.totalElements").value(0));
        callAs(OTHER, get("/api/v1/customers"), other)
                .andExpect(jsonPath("$.totalElements").value(0));
        callAs(OTHER, json(patch("/api/v1/contacts/" + contact), Map.of("phone", "1")), other)
                .andExpect(status().isNotFound());
        callAs(
                        OTHER,
                        json(
                                post("/api/v1/accounts/" + account + "/status"),
                                Map.of("status", "ACTIVE")),
                        other)
                .andExpect(status().isNotFound());
        callAs(OTHER, get("/api/v1/dossiers/" + id + "/deal"), other)
                .andExpect(status().isNotFound());
    }

    @Test
    void restrictedAgent_seesOnlyThePeopleOfHisDossiers() throws Exception {
        long id = create(amine, "CRM_LEAD_BUY", "0611000009");
        move(id, "CRM_QUALIFIED");
        move(id, "CRM_VISIT_PLANNED");
        move(id, "CRM_CLOSED_WON");
        long contact = json(deal(admin, id)).at("/contact/id").asLong();
        call(json(put("/api/v1/team/settings"), Map.of("restrictAgentsToOwnDossiers", true)), admin)
                .andExpect(status().isOk());

        call(get("/api/v1/contacts/" + contact), amine).andExpect(status().isOk());
        call(get("/api/v1/customers"), amine).andExpect(jsonPath("$.totalElements").value(1));
        call(get("/api/v1/contacts/" + contact), salma).andExpect(status().isNotFound());
        call(get("/api/v1/contacts"), salma).andExpect(jsonPath("$.totalElements").value(0));
        call(get("/api/v1/customers"), salma).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void refusalInAnotherDossier_ofTheSamePerson_wins() throws Exception {
        long first = won("0611000010");
        long known = json(deal(admin, first)).at("/contact/id").asLong();
        long second = create(amine, "CRM_LEAD_BUY", "0611000010");
        long old = consent(second, "GRANTED");
        jdbc.update(
                "UPDATE consentement SET updated_at = TIMESTAMP '2026-01-01 10:00:00' WHERE id = ?",
                old);
        assertThat(latestConsent(second)).isEqualTo(ConsentementStatus.GRANTED);

        // Le refus vient du dossier d'un collègue ; le rattachement ne redate pas l'ancien accord.
        consent(first, "DENIED");
        choose(second, known);
        fresh();
        assertThat(latestConsent(second)).isEqualTo(ConsentementStatus.DENIED);

        // Agent restreint : il voit le refus de son client, pas le dossier du collègue.
        call(json(put("/api/v1/team/settings"), Map.of("restrictAgentsToOwnDossiers", true)), admin)
                .andExpect(status().isOk());
        call(get("/api/v1/consentements").param("dossierId", String.valueOf(second)), amine)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        call(get("/api/v1/dossiers/" + first), amine).andExpect(status().isNotFound());
        call(get("/api/v1/consentements").param("dossierId", String.valueOf(first)), amine)
                .andExpect(status().isNotFound());
    }

    @Test
    void consentOfAStranger_changesNothing() throws Exception {
        long first = won("0611000011");
        long second = create(admin, "CRM_LEAD_BUY", "0611000012");
        consent(second, "GRANTED");
        consent(first, "DENIED");
        fresh();
        assertThat(latestConsent(second)).isEqualTo(ConsentementStatus.GRANTED);
    }

    @Test
    void settledFees_closeTheAccount_andACancelledPaymentReopensIt() throws Exception {
        long id = won("0611000013");
        Dossier d = dossier(id);
        FeeInvoiceRequest invoice = FeeInvoiceRequest.invoice(ORG, id, null);
        Long account = conversion.accountOfPayer(d, "BUYER");
        assertThat(conversion.accountOfPayer(d, "SELLER")).isNull();
        invoice.setAccountId(account);
        invoices.saveAndFlush(invoice);

        invoiceStatus(id, "PAID");
        assertThat(accounts.findById(account).orElseThrow().getStatus())
                .isEqualTo(AccountEntity.Status.CLOSED);
        invoiceStatus(id, "ISSUED");
        assertThat(accounts.findById(account).orElseThrow().getStatus())
                .isEqualTo(AccountEntity.Status.ACTIVE);
    }

    private void invoiceStatus(long dossierId, String state) {
        fresh();
        jdbc.update(
                "UPDATE fee_invoice_request SET status = ?, legal_number = 'FA-TEST-1', issued_at ="
                        + " TIMESTAMP '2026-01-05 10:00:00' WHERE dossier_id = ?",
                state,
                dossierId);
        conversion.feesChanged(ORG, dossierId);
        fresh();
    }

    private long consent(long dossierId, String state) throws Exception {
        return json(call(
                                json(
                                        post("/api/v1/consentements"),
                                        Map.of(
                                                "dossierId",
                                                dossierId,
                                                "channel",
                                                "WHATSAPP",
                                                "consentType",
                                                "TRANSACTIONNEL",
                                                "status",
                                                state)),
                                admin)
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private ConsentementStatus latestConsent(long dossierId) {
        return consents.findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
                        dossierId, ConsentementChannel.WHATSAPP, ConsentementType.TRANSACTIONNEL)
                .get(0)
                .getStatus();
    }

    private void choose(long dossierId, long contactId) throws Exception {
        call(
                        json(
                                put("/api/v1/dossiers/" + dossierId + "/deal/contact"),
                                Map.of("contactId", contactId)),
                        admin)
                .andExpect(status().isOk());
    }

    private long won(String phone) throws Exception {
        long id = create(admin, "CRM_LEAD_BUY", phone);
        move(id, "CRM_QUALIFIED");
        move(id, "CRM_VISIT_PLANNED");
        move(id, "CRM_CLOSED_WON");
        return id;
    }

    private long create(RequestPostProcessor user, String caseType, String phone) throws Exception {
        ResultActions created =
                call(
                                json(
                                        post("/api/v1/dossiers"),
                                        Map.of(
                                                "leadName",
                                                "Samira Alami",
                                                "leadPhone",
                                                phone,
                                                "caseType",
                                                caseType)),
                                user)
                        .andExpect(status().isCreated());
        return json(created).get("id").asLong();
    }

    private void move(long id, String code) throws Exception {
        String caseType = dossier(id).getCaseType();
        if (code.equals("CRM_CLOSED_WON") && DossierWorkflowCatalog.concludesWithPrice(caseType)) {
            call(
                            json(
                                    post("/api/v1/dossiers/" + id + "/sale"),
                                    Map.of(
                                            "finalPrice",
                                            900000,
                                            "closedOn",
                                            java.time.LocalDate.now().toString())),
                            admin)
                    .andExpect(status().isNoContent());
            return;
        }
        call(
                        json(
                                patch("/api/v1/dossiers/" + id + "/status"),
                                code.equals("CRM_CLOSED_LOST")
                                        ? Map.of("statusCode", code, "lossReason", "PRICE_TOO_HIGH")
                                        : Map.of("statusCode", code)),
                        admin)
                .andExpect(status().isOk());
    }

    private ResultActions deal(RequestPostProcessor user, long id) throws Exception {
        return call(get("/api/v1/dossiers/" + id + "/deal"), user).andExpect(status().isOk());
    }

    private Dossier dossier(long id) {
        fresh();
        return em.find(Dossier.class, id);
    }

    private void fresh() {
        em.flush();
        em.clear();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, Object body)
            throws Exception {
        return b.contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(MockHttpServletRequestBuilder b, RequestPostProcessor user)
            throws Exception {
        return callAs(ORG, b, user);
    }

    private ResultActions callAs(
            String org, MockHttpServletRequestBuilder b, RequestPostProcessor user)
            throws Exception {
        fresh();
        return mockMvc.perform(b.header(TENANT_HEADER, org).with(user));
    }
}
