package com.example.backend.referral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.billing.AgencyInvoiceEntity;
import com.example.backend.billing.AgencyInvoiceRepository;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.BillingPeriod;
import com.example.backend.billing.InvoicePaidEvent;
import com.example.backend.billing.InvoiceStatus;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-14 : parrainage entre agences et programme partenaires. Les écouteurs après validation
 * (demande de démo, facture payée) ne tournent pas dans la transaction d'un test : le test appelle
 * directement ce qu'ils appellent.
 */
@BackendE2ETest
@org.springframework.test.context.event.RecordApplicationEvents
class ReferralBackendE2ETest extends BaseBackendE2ETest {

    private static final String PARRAIN = "par-parrain";
    private static final String FILLEULE = "par-filleule";
    private static final String PLATFORM = "par-plateforme";

    @Autowired private OrganizationRepository organizations;
    @Autowired private AgencySubscriptionRepository subscriptions;
    @Autowired private AgencyInvoiceRepository invoices;
    @Autowired private ReferralAttributionRepository attributions;
    @Autowired private ReferralRewardRepository rewards;
    @Autowired private ReferralPayoutRepository payouts;
    @Autowired private com.example.backend.billing.StripeClient stripeClient;
    @Autowired private com.example.backend.billing.SubscriptionService subscriptionService;
    @Autowired private ReferralAttributionService attributionService;
    @Autowired private ReferralSettings settings;
    @Autowired private ReferralAdminService adminService;
    @Autowired private org.springframework.test.context.event.ApplicationEvents events;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        settings.setEnabled(true);
        agency(
                PARRAIN,
                "Agence du Parc",
                "contact@agenceduparc.ma",
                "0661000000",
                "001111111000011");
    }

    @AfterEach
    void tearDown() {
        settings.setEnabled(false);
    }

    private OrganizationEntity agency(
            String orgId, String name, String email, String phone, String ice) {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(orgId);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName(name);
        o.setContactEmail(email);
        o.setContactPhone(phone);
        o.setVerificationIce(ice);
        return organizations.saveAndFlush(o);
    }

    private void createdDaysAgo(String orgId, int days) {
        entityManager.flush();
        jdbc.update(
                "UPDATE organization SET created_at = ? WHERE org_id = ?",
                LocalDateTime.now().minusDays(days),
                orgId);
        entityManager.clear();
    }

    private ResultActions as(String org, String role, MockHttpServletRequestBuilder b)
            throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, org).with(jwtAs(org, "u-" + role.toLowerCase(), role)));
    }

    private ResultActions json(
            String org, String role, MockHttpServletRequestBuilder b, String body)
            throws Exception {
        return as(org, role, b.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions platform(MockHttpServletRequestBuilder b) throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, PLATFORM).with(jwtAs(PLATFORM, "super-1", "SUPER_ADMIN")));
    }

    private ResultActions platformJson(MockHttpServletRequestBuilder b, String body)
            throws Exception {
        return platform(b.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions publicJson(MockHttpServletRequestBuilder b, String body)
            throws Exception {
        return mockMvc.perform(b.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode read(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private String parrainCode() throws Exception {
        return read(as(PARRAIN, "ADMIN", get("/api/v1/referral/me")).andExpect(status().isOk()))
                .get("code")
                .asText();
    }

    private void lead(long dossierId, String code, String name, String email, String phone) {
        lead(PLATFORM, dossierId, code, name, email, phone);
    }

    private void lead(
            String org, long dossierId, String code, String name, String email, String phone) {
        jdbc.update(
                "INSERT INTO lead (id, org_id, name, email, phone, created_at, updated_at) VALUES"
                        + " (?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                dossierId,
                org,
                name,
                email,
                phone);
        jdbc.update(
                "INSERT INTO dossier (id, org_id, lead_id, case_type, status, status_code,"
                        + " created_at, updated_at) VALUES (?, ?, ?, 'CRM_LEAD_B2B_DEMO', 'NEW',"
                        + " 'B2B_NEW', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                dossierId,
                org,
                dossierId);
        attributionService.recordLead(
                new ReferralLeadSubmitted(dossierId, code, true, null, name, email, phone));
    }

    private void paid(String orgId, BillingPeriod period) {
        attributionService.countPayment(
                new InvoicePaidEvent(orgId, 1L, period, 129000, LocalDateTime.now()));
    }

    private static String currentQuarter() {
        LocalDate d = LocalDate.now();
        return d.getYear() + "-T" + ((d.getMonthValue() - 1) / 3 + 1);
    }

    @Test
    void theModuleIsOffUntilSwitchedOn() throws Exception {
        settings.setEnabled(false);
        mockMvc.perform(get("/api/v1/portal/referral/codes/ABC234"))
                .andExpect(status().isNotFound());
        as(PARRAIN, "ADMIN", get("/api/v1/referral/me")).andExpect(status().isNotFound());
        publicJson(
                        post("/api/v1/portal/referral/partner-applications"),
                        "{\"companyName\":\"X\",\"legalStatus\":\"SOCIETE\",\"ice\":\"1\","
                                + "\"contactName\":\"Y\",\"email\":\"y@x.ma\",\"consent\":true}")
                .andExpect(status().isNotFound());
    }

    @Test
    void theAgencyGetsACodeAndCanChangeIt() throws Exception {
        JsonNode me =
                read(
                        as(PARRAIN, "ADMIN", get("/api/v1/referral/me"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.canManage").value(true))
                                .andExpect(jsonPath("$.counters.recommended").value(0))
                                .andExpect(jsonPath("$.refereeTrialDays").value(30)));
        String code = me.get("code").asText();
        assertThat(code).hasSize(6);
        assertThat(me.get("link").asText()).endsWith("/biz?ref=" + code);

        as(PARRAIN, "MANAGER", get("/api/v1/referral/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.canManage").value(false));
        as(PARRAIN, "PRO", get("/api/v1/referral/me")).andExpect(status().isForbidden());
        as(PARRAIN, "MANAGER", post("/api/v1/referral/me/code")).andExpect(status().isForbidden());

        String fresh =
                read(as(PARRAIN, "ADMIN", post("/api/v1/referral/me/code"))
                                .andExpect(status().isOk()))
                        .get("code")
                        .asText();
        assertThat(fresh).isNotEqualTo(code);
        // L'ancien code reste valable 30 jours ; le nom du parrain n'est jamais renvoyé.
        mockMvc.perform(get("/api/v1/portal/referral/codes/" + code.toLowerCase()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valide").value(true))
                .andExpect(jsonPath("$.type").value("CLIENT"))
                .andExpect(
                        content()
                                .string(
                                        org.hamcrest.Matchers.not(
                                                org.hamcrest.Matchers.containsString("Parc"))));
        mockMvc.perform(get("/api/v1/portal/referral/codes/ZZZZZZ"))
                .andExpect(status().isNotFound());

        json(PARRAIN, "ADMIN", put("/api/v1/referral/me/visibility"), "{\"showName\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showName").value(false));
        json(PARRAIN, "MANAGER", put("/api/v1/referral/me/visibility"), "{\"showName\":true}")
                .andExpect(status().isForbidden());
    }

    @Test
    void aReferredAgencyThatPaysTwoMonthsEarnsAMonthOffTheNextInvoice() throws Exception {
        String code = parrainCode();
        lead(4242L, code, "Agence Filleule", "contact@filleule.ma", "0612345678");
        // Une deuxième demande de la même personne ne change pas de parrain.
        lead(4243L, code, "Agence Filleule", "CONTACT@filleule.ma", "0612345678");
        assertThat(attributions.findByLeadEmailIgnoreCase("contact@filleule.ma")).hasSize(1);
        ReferralAttributionEntity a = attributions.findByDossierId(4242L).get(0);
        assertThat(a.getStatus()).isEqualTo(Referral.AttributionStatus.EN_ATTENTE);
        assertThat(a.getSource()).isEqualTo(Referral.AttributionSource.LIEN);

        as(PARRAIN, "ADMIN", get("/api/v1/referral/me"))
                .andExpect(jsonPath("$.referees[0].state").value("DEMANDE_RECUE"))
                .andExpect(jsonPath("$.referees[0].agencyName").doesNotExist());

        // L'agence est créée avec la même adresse : la tâche du jour la rattache, essai de 30
        // jours.
        agency(FILLEULE, "Agence Filleule", "contact@filleule.ma", "0612345678", "002222222000022");
        assertThat(attributionService.dailyRun()).isEqualTo(1);
        assertThat(attributions.findById(a.getId()).orElseThrow().getReferredOrgId())
                .isEqualTo(FILLEULE);
        assertThat(subscriptions.findByOrgId(FILLEULE).orElseThrow().getTrialEndsAt())
                .isAfter(LocalDateTime.now().plusDays(29));
        as(FILLEULE, "ADMIN", get("/api/v1/referral/subscription-info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.referralTrial").value(true))
                .andExpect(jsonPath("$.referredBy").value("Agence du Parc"));
        as(PARRAIN, "ADMIN", get("/api/v1/referral/me"))
                .andExpect(jsonPath("$.referees[0].state").value("EN_ESSAI"))
                .andExpect(jsonPath("$.referees[0].agencyName").value("Agence Filleule"));

        // Une seule facture payée ne suffit pas.
        paid(FILLEULE, BillingPeriod.MONTHLY);
        platform(post("/api/v1/admin/referral/attributions/" + a.getId() + "/validate"))
                .andExpect(status().isConflict());
        paid(FILLEULE, BillingPeriod.MONTHLY);
        assertThat(attributions.findById(a.getId()).orElseThrow().getStatus())
                .isEqualTo(Referral.AttributionStatus.QUALIFIEE);
        as(PARRAIN, "ADMIN", post("/api/v1/admin/referral/attributions/" + a.getId() + "/validate"))
                .andExpect(status().isForbidden());
        platform(post("/api/v1/admin/referral/attributions/" + a.getId() + "/validate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rewardStatus").value("ACQUISE"));
        platform(post("/api/v1/admin/referral/attributions/" + a.getId() + "/validate"))
                .andExpect(status().isConflict());
        as(PARRAIN, "ADMIN", get("/api/v1/referral/subscription-info"))
                .andExpect(jsonPath("$.pendingCredits").value(1));

        // Le parrain choisit l'offre annuelle par virement : un mois offert sur la facture.
        json(
                        PARRAIN,
                        "ADMIN",
                        post("/api/v1/billing/subscription"),
                        "{\"plan\":\"ESSENTIEL\",\"period\":\"ANNUAL\",\"seats\":1,\"method\":\"TRANSFER\"}")
                .andExpect(status().is2xxSuccessful());
        AgencyInvoiceEntity invoice =
                invoices.findByOrgIdAndStatus(PARRAIN, InvoiceStatus.OPEN).get(0);
        long credit =
                ReferralCreditService.monthCreditCents(
                        com.example.backend.billing.Plan.ESSENTIEL, BillingPeriod.ANNUAL, 1, false);
        long annual =
                com.example.backend.billing.Pricing.quote(
                                com.example.backend.billing.Plan.ESSENTIEL,
                                BillingPeriod.ANNUAL,
                                1,
                                false)
                        .htCents();
        assertThat(invoice.getAmountHtCents()).isEqualTo(annual - credit);
        ReferralRewardEntity reward = rewards.findByAttributionId(a.getId()).orElseThrow();
        assertThat(reward.getStatus()).isEqualTo(Referral.RewardStatus.VERSEE);
        assertThat(reward.getInvoiceId()).isEqualTo(invoice.getId());
        as(PARRAIN, "ADMIN", get("/api/v1/referral/me"))
                .andExpect(jsonPath("$.referees[0].state").value("MOIS_APPLIQUE"))
                .andExpect(jsonPath("$.counters.monthsEarned").value(1))
                .andExpect(jsonPath("$.counters.monthsLeftToApply").value(0));

        // Déjà déduit d'une facture : il ne peut plus être repris (sinon le plafond se rouvre).
        platformJson(
                        post("/api/v1/admin/referral/rewards/" + reward.getId() + "/reclaim"),
                        "{\"motif\":\"Résiliation sous 90 jours\"}")
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.startsWith("CREDIT_ALREADY_APPLIED")));
        assertThat(rewards.findById(reward.getId()).orElseThrow().getStatus())
                .isEqualTo(Referral.RewardStatus.VERSEE);
    }

    /** Agence filleule : sa période payée a pris fin il y a 10 jours, sans paiement. */
    private void leftUnpaid(String orgId, String status) {
        entityManager.flush();
        jdbc.update(
                "UPDATE agency_subscription SET status = ?, trial_ends_at = ?, paid_until = ?"
                        + " WHERE org_id = ?",
                status,
                LocalDateTime.now().minusDays(70),
                LocalDateTime.now().minusDays(10),
                orgId);
        entityManager.clear();
    }

    private ReferralAttributionEntity qualifiedReferee(long dossierId) throws Exception {
        String code = parrainCode();
        lead(dossierId, code, "Agence Filleule", "contact@filleule.ma", "0612345678");
        agency(FILLEULE, "Agence Filleule", "contact@filleule.ma", "0612345678", "002222222000022");
        attributionService.dailyRun();
        paid(FILLEULE, BillingPeriod.MONTHLY);
        paid(FILLEULE, BillingPeriod.MONTHLY);
        ReferralAttributionEntity a = attributions.findByDossierId(dossierId).get(0);
        assertThat(a.getStatus()).isEqualTo(Referral.AttributionStatus.QUALIFIEE);
        return a;
    }

    @Test
    void aMonthOffIsTakenBackWhenTheReferredAgencyStopsPaying() throws Exception {
        ReferralAttributionEntity a = qualifiedReferee(5151L);
        platform(post("/api/v1/admin/referral/attributions/" + a.getId() + "/validate"))
                .andExpect(status().isOk());
        ReferralRewardEntity reward = rewards.findByAttributionId(a.getId()).orElseThrow();
        assertThat(reward.getStatus()).isEqualTo(Referral.RewardStatus.ACQUISE);

        // Encore couverte ou dans le délai de grâce : rien ne change.
        assertThat(adminService.reclaimUnpaid()).isZero();

        // Le mois suivant n'est pas payé : lecture seule, le mois offert est repris tout seul.
        leftUnpaid(FILLEULE, "ACTIVE");
        assertThat(adminService.reclaimUnpaid()).isEqualTo(1);
        ReferralRewardEntity taken = rewards.findById(reward.getId()).orElseThrow();
        assertThat(taken.getStatus()).isEqualTo(Referral.RewardStatus.REPRISE);
        assertThat(taken.getReason()).isEqualTo(ReferralAdminService.UNPAID_REASON);
        ReferralAttributionEntity closed = attributions.findById(a.getId()).orElseThrow();
        assertThat(closed.getStatus()).isEqualTo(Referral.AttributionStatus.ANNULEE);
        assertThat(closed.getReason()).isEqualTo(ReferralAdminService.UNPAID_REASON);
        assertThat(
                        events.stream(com.example.backend.mandate.AgencyAlert.class)
                                .filter(
                                        e ->
                                                e.agencyOrgIds().contains(PARRAIN)
                                                        && e.subject()
                                                                .equals(
                                                                        "Votre récompense de"
                                                                                + " parrainage a été"
                                                                                + " annulée")))
                .singleElement()
                .satisfies(e -> assertThat(e.message()).contains("Agence Filleule"));

        as(PARRAIN, "ADMIN", get("/api/v1/referral/me"))
                .andExpect(jsonPath("$.referees[0].state").value("NON_RETENUE"))
                .andExpect(jsonPath("$.counters.monthsLeftToApply").value(0));
        as(PARRAIN, "ADMIN", get("/api/v1/referral/subscription-info"))
                .andExpect(jsonPath("$.pendingCredits").value(0));

        // Rejouée le lendemain, la tâche ne reprend rien de plus.
        assertThat(adminService.reclaimUnpaid()).isZero();
        platformJson(
                        post("/api/v1/admin/referral/rewards/" + reward.getId() + "/reclaim"),
                        "{\"motif\":\"Fraude\"}")
                .andExpect(status().isConflict());
    }

    @Test
    void anUnpaidReferralNotYetValidatedIsCancelledButAResignationIsNot() throws Exception {
        ReferralAttributionEntity a = qualifiedReferee(5252L);

        // Résiliée : ce n'est pas un impayé.
        leftUnpaid(FILLEULE, "CANCELLED");
        assertThat(adminService.reclaimUnpaid()).isZero();

        // Impayée, mais qualifiée il y a plus de 90 jours : la récompense reste due.
        leftUnpaid(FILLEULE, "ACTIVE");
        jdbc.update(
                "UPDATE referral_attribution SET qualified_at = ? WHERE id = ?",
                LocalDateTime.now().minusDays(settings.clawbackDays() + 1),
                a.getId());
        entityManager.clear();
        assertThat(adminService.reclaimUnpaid()).isZero();

        // Impayée sous 90 jours, avant la validation : l'attribution est annulée, rien à valider.
        jdbc.update(
                "UPDATE referral_attribution SET qualified_at = ? WHERE id = ?",
                LocalDateTime.now().minusDays(30),
                a.getId());
        entityManager.clear();
        assertThat(adminService.reclaimUnpaid()).isEqualTo(1);
        assertThat(attributions.findById(a.getId()).orElseThrow().getStatus())
                .isEqualTo(Referral.AttributionStatus.ANNULEE);
        assertThat(rewards.findByAttributionId(a.getId())).isEmpty();
        platform(post("/api/v1/admin/referral/attributions/" + a.getId() + "/validate"))
                .andExpect(status().isConflict());

        // Module éteint : la tâche ne touche à rien.
        settings.setEnabled(false);
        assertThat(adminService.reclaimUnpaid()).isZero();
    }

    @Test
    void aCardPayingReferrerGetsItsMonthOffAsAStripeBalanceCredit() throws Exception {
        String code = parrainCode();
        lead(4343L, code, "Agence Filleule", "contact@filleule.ma", "0612345678");
        agency(FILLEULE, "Agence Filleule", "contact@filleule.ma", "0612345678", "002222222000022");
        attributionService.dailyRun();
        paid(FILLEULE, BillingPeriod.MONTHLY);
        paid(FILLEULE, BillingPeriod.MONTHLY);
        ReferralAttributionEntity a = attributions.findByDossierId(4343L).get(0);
        platform(post("/api/v1/admin/referral/attributions/" + a.getId() + "/validate"))
                .andExpect(status().isOk());

        // Le parrain paie par carte (abonnement Stripe déjà en place).
        as(PARRAIN, "ADMIN", get("/api/v1/billing/subscription")).andExpect(status().isOk());
        var sub = subscriptions.findByOrgId(PARRAIN).orElseThrow();
        sub.setPlan(com.example.backend.billing.Plan.ESSENTIEL);
        sub.setBillingPeriod(BillingPeriod.MONTHLY);
        sub.setPaymentMethod(com.example.backend.billing.PaymentMethod.CARD);
        sub.setStripeCustomerId("cus_parrain");
        sub.setStripeSubscriptionId("sub_parrain");
        subscriptions.saveAndFlush(sub);

        java.util.List<String> stripeCalls = new java.util.concurrent.CopyOnWriteArrayList<>();
        com.sun.net.httpserver.HttpServer fake =
                com.sun.net.httpserver.HttpServer.create(
                        new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext(
                "/",
                exchange -> {
                    stripeCalls.add(
                            exchange.getRequestURI().getPath()
                                    + " "
                                    + java.net.URLDecoder.decode(
                                            new String(
                                                    exchange.getRequestBody().readAllBytes(),
                                                    java.nio.charset.StandardCharsets.UTF_8),
                                            java.nio.charset.StandardCharsets.UTF_8)
                                    + " key="
                                    + exchange.getRequestHeaders().getFirst("Idempotency-Key"));
                    byte[] out =
                            "{\"id\":\"cbtxn_1\"}"
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, out.length);
                    exchange.getResponseBody().write(out);
                    exchange.close();
                });
        fake.start();
        org.springframework.test.util.ReflectionTestUtils.setField(
                stripeClient, "baseUrl", "http://127.0.0.1:" + fake.getAddress().getPort());
        try {
            LocalDateTime start = LocalDateTime.now().plusDays(1).withNano(0);
            com.example.backend.billing.Pricing.Quote base =
                    com.example.backend.billing.Pricing.quote(
                            com.example.backend.billing.Plan.ESSENTIEL,
                            BillingPeriod.MONTHLY,
                            1,
                            false);
            long creditHt =
                    ReferralCreditService.monthCreditCents(
                            com.example.backend.billing.Plan.ESSENTIEL,
                            BillingPeriod.MONTHLY,
                            1,
                            false);

            // Brouillon de renouvellement : le mois offert part sur le solde client Stripe.
            subscriptionService.onInvoiceCreated(
                    "in_renew1", "sub_parrain", "subscription_cycle", "draft", start);
            subscriptionService.onInvoiceCreated(
                    "in_renew1", "sub_parrain", "subscription_cycle", "draft", start);
            assertThat(stripeCalls).hasSize(1);
            assertThat(stripeCalls.get(0))
                    .startsWith("/v1/customers/cus_parrain/balance_transactions ")
                    .contains("amount=-" + base.ttcCents())
                    .contains("currency=mad")
                    .contains("key=atlas-referral-in_renew1");
            ReferralRewardEntity reward = rewards.findByAttributionId(a.getId()).orElseThrow();
            assertThat(reward.getStatus()).isEqualTo(Referral.RewardStatus.VERSEE);
            assertThat(reward.getInvoiceId()).isNull();

            // Stripe déduit le solde : la facture payée est à 0, la facture Atlas porte le mois
            // offert.
            subscriptionService.onInvoicePaid(
                    "in_renew1", "sub_parrain", 0, start, start.plusMonths(1));
            AgencyInvoiceEntity invoice =
                    invoices.findByOrgIdAndStatus(PARRAIN, InvoiceStatus.PAID).stream()
                            .filter(i -> "in_renew1".equals(i.getStripeInvoiceId()))
                            .findFirst()
                            .orElseThrow();
            assertThat(invoice.getAmountHtCents()).isEqualTo(base.htCents() - creditHt);
            assertThat(rewards.findById(reward.getId()).orElseThrow().getInvoiceId())
                    .isEqualTo(invoice.getId());

            // Facture suivante sans mois offert : rien n'est crédité.
            subscriptionService.onInvoiceCreated(
                    "in_renew2", "sub_parrain", "subscription_cycle", "draft", start.plusMonths(1));
            assertThat(stripeCalls).hasSize(1);
        } finally {
            fake.stop(0);
            org.springframework.test.util.ReflectionTestUtils.setField(
                    stripeClient, "baseUrl", "http://127.0.0.1:9");
        }
    }

    @Test
    void aPrimeReclaimedFromAPreparedPayoutBelowTheThresholdDissolvesIt() throws Exception {
        long partnerId =
                read(platformJson(
                                        post("/api/v1/admin/referral/partners"),
                                        "{\"companyName\":\"Cabinet Repris\","
                                                + "\"legalStatus\":\"SOCIETE\","
                                                + "\"ice\":\"008888888000088\","
                                                + "\"email\":\"repris@cabinet.ma\"}")
                                .andExpect(status().isCreated()))
                        .get("id")
                        .asLong();
        String code =
                read(platformJson(
                                        patch("/api/v1/admin/referral/partners/" + partnerId),
                                        "{\"status\":\"ACTIF\","
                                                + "\"contractDate\":\"2026-12-01\"}")
                                .andExpect(status().isOk()))
                        .get("code")
                        .asText();
        lead(7272L, code, "Agence Filleule", "contact@filleule.ma", "0612345678");
        agency(FILLEULE, "Agence Filleule", "contact@filleule.ma", "0612345678", "002222222000022");
        attributionService.dailyRun();
        json(
                        FILLEULE,
                        "ADMIN",
                        post("/api/v1/billing/subscription"),
                        "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"seats\":6,\"method\":\"TRANSFER\"}")
                .andExpect(status().is2xxSuccessful());
        paid(FILLEULE, BillingPeriod.MONTHLY);
        paid(FILLEULE, BillingPeriod.MONTHLY);
        ReferralAttributionEntity a = attributions.findByDossierId(7272L).get(0);
        platform(post("/api/v1/admin/referral/attributions/" + a.getId() + "/validate"))
                .andExpect(status().isOk());
        ReferralRewardEntity prime = rewards.findByAttributionId(a.getId()).orElseThrow();

        String quarter = currentQuarter();
        long payoutId =
                read(platformJson(
                                        post("/api/v1/admin/referral/payouts"),
                                        "{\"trimestre\":\"" + quarter + "\"}")
                                .andExpect(jsonPath("$.payouts.length()").value(1)))
                        .get("payouts")
                        .get(0)
                        .get("id")
                        .asLong();

        // La seule prime est reprise avant le virement : le versement à 0 MAD disparaît.
        platformJson(
                        post("/api/v1/admin/referral/rewards/" + prime.getId() + "/reclaim"),
                        "{\"motif\":\"Remboursement\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REPRISE"))
                .andExpect(jsonPath("$.payoutId").doesNotExist());
        assertThat(payouts.findById(payoutId)).isEmpty();
        assertThat(payouts.findByPartnerIdAndQuarter(partnerId, quarter)).isEmpty();
        platformJson(
                        post("/api/v1/admin/referral/payouts/" + payoutId + "/paid"),
                        "{\"reference\":\"FAC-1\",\"paidOn\":\"2026-12-15\"}")
                .andExpect(status().isNotFound());
    }

    @Test
    void theSameCompanyCannotReferItself() throws Exception {
        String code = parrainCode();
        lead(5151L, code, "Moi-même", "autre@agenceduparc.ma", "+212 661 000 000");
        ReferralAttributionEntity a = attributions.findByDossierId(5151L).get(0);
        assertThat(a.getStatus()).isEqualTo(Referral.AttributionStatus.REJETEE);
        assertThat(a.getReason()).isEqualTo("Même entreprise");
        assertThat(a.getSignals()).contains("MEME_TELEPHONE").contains("MEME_DOMAINE");
    }

    @Test
    void anAgencyCreatedFromAReferredDemo_isLinkedToItsReferrer_withALongerTrial()
            throws Exception {
        long demo = 990701L;
        // La démo gagnée se lit dans l'organisation de l'équipe Atlas.
        lead("ORG-001", demo, parrainCode(), "Karim Filleul", "karim@filleul.ma", "+212611000701");
        jdbc.update(
                "UPDATE dossier SET status = 'WON', status_code = 'B2B_WON' WHERE id = ?", demo);
        String orgId =
                read(platformJson(
                                        post("/api/v1/admin/agencies"),
                                        "{\"name\":\"Agence Filleule\",\"city\":\"Tanger\","
                                                + "\"adminFirstName\":\"Karim\","
                                                + "\"adminLastName\":\"Filleul\","
                                                + "\"adminEmail\":\"karim@filleul.ma\","
                                                + "\"demoDossierId\":"
                                                + demo
                                                + "}")
                                .andExpect(status().isCreated()))
                        .get("orgId")
                        .asText();
        entityManager.flush();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT referred_org_id FROM referral_attribution WHERE dossier_id"
                                        + " = ?",
                                String.class,
                                demo))
                .isEqualTo(orgId);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT trial_ends_at FROM agency_subscription WHERE org_id = ?",
                                java.sql.Timestamp.class,
                                orgId)
                                .toLocalDateTime())
                .isAfter(LocalDateTime.now().plusDays(29));
    }

    @Test
    void theTeamDeclaresClaimsLinksAndRejects() throws Exception {
        String code = parrainCode();
        Long partnerId = attributionService.usableCode(code).orElseThrow().getPartnerId();

        agency("par-recente", "Agence Récente", "info@recente.ma", "0622000000", "003333333000033");
        agency(
                "par-ancienne",
                "Agence Ancienne",
                "info@ancienne.ma",
                "0633000000",
                "004444444000044");
        createdDaysAgo("par-ancienne", 40);

        platformJson(
                        post("/api/v1/admin/referral/attributions"),
                        "{\"partnerId\":"
                                + partnerId
                                + ",\"source\":\"RECLAMATION\","
                                + "\"orgId\":\"par-recente\"}")
                .andExpect(status().isBadRequest());
        platformJson(
                        post("/api/v1/admin/referral/attributions"),
                        "{\"partnerId\":"
                                + partnerId
                                + ",\"source\":\"RECLAMATION\","
                                + "\"orgId\":\"par-ancienne\",\"proof\":\"WhatsApp du 2 mars\"}")
                .andExpect(status().isConflict());
        JsonNode claimed =
                read(
                        platformJson(
                                        post("/api/v1/admin/referral/attributions"),
                                        "{\"partnerId\":"
                                                + partnerId
                                                + ",\"source\":\"RECLAMATION\","
                                                + "\"orgId\":\"par-recente\","
                                                + "\"proof\":\"WhatsApp du 2 mars\"}")
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.status").value("EN_ATTENTE"))
                                .andExpect(jsonPath("$.referredOrgId").value("par-recente")));
        // Le premier parrain enregistré est retenu.
        platformJson(
                        post("/api/v1/admin/referral/attributions"),
                        "{\"partnerId\":"
                                + partnerId
                                + ",\"source\":\"DECLARATION\","
                                + "\"orgId\":\"par-recente\",\"proof\":\"e-mail\"}")
                .andExpect(status().isConflict());

        platformJson(
                        post(
                                "/api/v1/admin/referral/attributions/"
                                        + claimed.get("id").asLong()
                                        + "/reject"),
                        "{\"motif\":\"\"}")
                .andExpect(status().isBadRequest());
        platformJson(
                        post(
                                "/api/v1/admin/referral/attributions/"
                                        + claimed.get("id").asLong()
                                        + "/reject"),
                        "{\"motif\":\"Déjà en contact avec l'équipe\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJETEE"));

        // Rattacher à la main une demande arrivée par le lien.
        lead(6161L, code, "Agence Nouvelle", "direction@nouvelle.ma", "0644000000");
        ReferralAttributionEntity pending = attributions.findByDossierId(6161L).get(0);
        agency(
                "par-nouvelle",
                "Agence Nouvelle",
                "accueil@nouvelle.ma",
                "0655000000",
                "005555555000055");
        platformJson(
                        post("/api/v1/admin/referral/attributions/" + pending.getId() + "/agency"),
                        "{\"orgId\":\"par-nouvelle\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.referredOrgId").value("par-nouvelle"))
                .andExpect(jsonPath("$.status").value("EN_ATTENTE"));
        platform(get("/api/v1/admin/referral/attributions").param("statut", "EN_ATTENTE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].partnerName").value("Agence du Parc"));
        as(PARRAIN, "ADMIN", get("/api/v1/admin/referral/attributions"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aPartnerAppliesIsAcceptedEarnsAPrimeAndGetsAQuarterlyPayout() throws Exception {
        publicJson(
                        post("/api/v1/portal/referral/partner-applications"),
                        "{\"companyName\":\"Cabinet Conseil\",\"legalStatus\":\"SOCIETE\","
                                + "\"ice\":\"006666666000066\",\"contactName\":\"Samir\","
                                + "\"email\":\"samir@cabinet.ma\"}")
                .andExpect(status().isBadRequest());
        publicJson(
                        post("/api/v1/portal/referral/partner-applications"),
                        "{\"companyName\":\"Particulier\",\"legalStatus\":\"PARTICULIER\","
                                + "\"contactName\":\"Nadia\",\"email\":\"nadia@exemple.ma\","
                                + "\"consent\":true}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REFUSE"));
        publicJson(
                        post("/api/v1/portal/referral/partner-applications"),
                        "{\"companyName\":\"Cabinet Conseil\",\"legalStatus\":\"SOCIETE\","
                                + "\"ice\":\"006666666000066\",\"contactName\":\"Samir\","
                                + "\"email\":\"samir@cabinet.ma\",\"consent\":true}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CANDIDAT"));
        // R-PAR-15 : sans ICE lisible, ni la vitrine ni l'équipe n'enregistrent de partenaire.
        for (String ice : new String[] {"", "123"}) {
            platformJson(
                            post("/api/v1/admin/referral/partners"),
                            "{\"companyName\":\"Sans ICE\",\"legalStatus\":\"SOCIETE\",\"ice\":\""
                                    + ice
                                    + "\"}")
                    .andExpect(status().isBadRequest());
            publicJson(
                            post("/api/v1/portal/referral/partner-applications"),
                            "{\"companyName\":\"Sans ICE\",\"legalStatus\":\"SOCIETE\",\"ice\":\""
                                    + ice
                                    + "\",\"contactName\":\"Samir\",\"email\":\"s@cabinet.ma\","
                                    + "\"consent\":true}")
                    .andExpect(status().isBadRequest());
        }
        JsonNode created =
                read(
                        platformJson(
                                        post("/api/v1/admin/referral/partners"),
                                        "{\"companyName\":\"Expert Immo Conseil\","
                                                + "\"legalStatus\":\"AUTO_ENTREPRENEUR\","
                                                + "\"ice\":\"007777777000077\","
                                                + "\"email\":\"expert@conseil.ma\"}")
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.status").value("CANDIDAT")));
        long otherId = created.get("id").asLong();
        platformJson(patch("/api/v1/admin/referral/partners/" + otherId), "{\"status\":\"REFUSE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUSE"));

        long partnerId = 0;
        for (JsonNode p :
                read(
                        platform(
                                get("/api/v1/admin/referral/partners")
                                        .param("type", "PARTENAIRE")))) {
            if (p.get("companyName").asText().equals("Cabinet Conseil")) {
                partnerId = p.get("id").asLong();
            }
        }
        assertThat(partnerId).isPositive();

        platformJson(
                        patch("/api/v1/admin/referral/partners/" + partnerId),
                        "{\"status\":\"ACTIF\"}")
                .andExpect(status().isBadRequest());
        String code =
                read(platformJson(
                                        patch("/api/v1/admin/referral/partners/" + partnerId),
                                        "{\"status\":\"ACTIF\","
                                                + "\"contractDate\":\"2026-12-01\"}")
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.status").value("ACTIF")))
                        .get("code")
                        .asText();
        mockMvc.perform(get("/api/v1/portal/referral/codes/" + code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("PARTENAIRE"));

        // L'agence recommandée choisit l'offre Agence et paie deux mois.
        lead(7171L, code, "Agence Filleule", "contact@filleule.ma", "0612345678");
        agency(FILLEULE, "Agence Filleule", "contact@filleule.ma", "0612345678", "002222222000022");
        attributionService.dailyRun();
        json(
                        FILLEULE,
                        "ADMIN",
                        post("/api/v1/billing/subscription"),
                        "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"seats\":6,\"method\":\"TRANSFER\"}")
                .andExpect(status().is2xxSuccessful());
        paid(FILLEULE, BillingPeriod.MONTHLY);
        paid(FILLEULE, BillingPeriod.MONTHLY);
        ReferralAttributionEntity a = attributions.findByDossierId(7171L).get(0);
        platform(post("/api/v1/admin/referral/attributions/" + a.getId() + "/validate"))
                .andExpect(status().isOk());
        ReferralRewardEntity prime = rewards.findByAttributionId(a.getId()).orElseThrow();
        assertThat(prime.getType()).isEqualTo(Referral.RewardType.PRIME);
        assertThat(prime.getAmountHtCents())
                .isEqualTo(6 * com.example.backend.billing.Plan.AGENCE.seatMonthlyCents());

        String quarter = currentQuarter();
        platformJson(post("/api/v1/admin/referral/payouts"), "{\"trimestre\":\"2027\"}")
                .andExpect(status().isBadRequest());
        JsonNode run =
                read(
                        platformJson(
                                        post("/api/v1/admin/referral/payouts"),
                                        "{\"trimestre\":\"" + quarter + "\"}")
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.payouts.length()").value(1)));
        JsonNode payout = run.get("payouts").get(0);
        long total = prime.getAmountHtCents();
        assertThat(payout.get("totalHtCents").asLong()).isEqualTo(total);
        assertThat(payout.get("tvaCents").asLong()).isEqualTo(total * 20 / 100);
        platformJson(post("/api/v1/admin/referral/payouts"), "{\"trimestre\":\"" + quarter + "\"}")
                .andExpect(jsonPath("$.payouts.length()").value(0))
                .andExpect(
                        jsonPath("$.message")
                                .value("Aucun partenaire n'atteint le seuil ce trimestre."));

        long payoutId = payout.get("id").asLong();
        platformJson(
                        post("/api/v1/admin/referral/payouts/" + payoutId + "/paid"),
                        "{\"reference\":\"\",\"paidOn\":\"2026-12-15\"}")
                .andExpect(status().isBadRequest());
        platformJson(
                        post("/api/v1/admin/referral/payouts/" + payoutId + "/paid"),
                        "{\"reference\":\"FAC-CC-12\",\"paidOn\":\"2026-12-15\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VERSE"));
        assertThat(rewards.findById(prime.getId()).orElseThrow().getStatus())
                .isEqualTo(Referral.RewardStatus.VERSEE);
        platform(get("/api/v1/admin/referral/payouts/export").param("trimestre", quarter))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("FAC-CC-12")));

        platformJson(post("/api/v1/admin/referral/rewards/" + prime.getId() + "/reclaim"), "{}")
                .andExpect(status().isBadRequest());
        platformJson(
                        post("/api/v1/admin/referral/rewards/" + prime.getId() + "/reclaim"),
                        "{\"motif\":\"Résiliation sous 90 jours\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REPRISE"));

        // Suspendu : le code ne marche plus.
        platformJson(
                        patch("/api/v1/admin/referral/partners/" + partnerId),
                        "{\"status\":\"SUSPENDU\"}")
                .andExpect(status().isBadRequest());
        platformJson(
                        patch("/api/v1/admin/referral/partners/" + partnerId),
                        "{\"status\":\"SUSPENDU\",\"reason\":\"Démarchage abusif\"}")
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/portal/referral/codes/" + code))
                .andExpect(status().isNotFound());
        platform(get("/api/v1/admin/referral/rules")).andExpect(status().isOk());
    }
}
