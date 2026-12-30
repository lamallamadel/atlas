package com.example.backend.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot 5 : essai, choix de l'offre (virement ou carte), facture, virement reçu, lecture seule,
 * résiliation, accès offert et événements Stripe signés.
 */
@BackendE2ETest
class BillingBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "abo-agence";
    private static final String PLATFORM = "abo-plateforme";

    @Autowired private OrganizationRepository organizations;
    @Autowired private AgencySubscriptionRepository subscriptions;
    @Autowired private AgencyInvoiceRepository invoices;
    @Autowired private StripeClient stripeClient;
    @Autowired private SubscriptionService service;
    @Autowired private BillingSettings billingSettings;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate founderCounter;

    private HttpServer stripe;
    private final List<String> stripeRequests = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        // Places du prix fondateur : toutes libres au début de chaque test.
        founderCounter.update("UPDATE founder_offer SET granted = 0 WHERE id = 1");
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(ORG);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence du Port");
        o.setVerificationIce("001234567000089");
        organizations.save(o);

        stripe = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stripe.createContext(
                "/",
                exchange -> {
                    String body =
                            new String(
                                    exchange.getRequestBody().readAllBytes(),
                                    StandardCharsets.UTF_8);
                    String path = exchange.getRequestURI().getPath();
                    stripeRequests.add(
                            path
                                    + " "
                                    + URLDecoder.decode(body, StandardCharsets.UTF_8)
                                    + " auth="
                                    + exchange.getRequestHeaders().getFirst("Authorization"));
                    String reply =
                            path.equals("/v1/customers")
                                    ? "{\"id\":\"cus_test1\"}"
                                    : path.equals("/v1/coupons")
                                            ? "{\"id\":\"co_fondateur1\"}"
                                            : path.equals("/v1/checkout/sessions")
                                                    ? "{\"id\":\"cs_test1\",\"url\":\"https://checkout.stripe.test/cs_test1\"}"
                                                    : "{\"id\":\"sub_x\"}";
                    byte[] out = reply.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, out.length);
                    exchange.getResponseBody().write(out);
                    exchange.close();
                });
        stripe.start();
        stripeClient.setBaseUrl("http://127.0.0.1:" + stripe.getAddress().getPort());
    }

    @AfterEach
    void tearDown() {
        billingSettings.setFounderOfferOpen(false);
        stripe.stop(0);
        stripeClient.setBaseUrl("http://127.0.0.1:9");
    }

    private ResultActions as(MockHttpServletRequestBuilder b, String role) throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, ORG).with(jwtAs(ORG, "u-" + role.toLowerCase(), role)));
    }

    private ResultActions json(MockHttpServletRequestBuilder b, String role, String body)
            throws Exception {
        return as(b.contentType(MediaType.APPLICATION_JSON).content(body), role);
    }

    private ResultActions platform(MockHttpServletRequestBuilder b) throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, PLATFORM).with(jwtAs(PLATFORM, "super-1", "SUPER_ADMIN")));
    }

    private AgencySubscriptionEntity sub() {
        return subscriptions.findByOrgId(ORG).orElseThrow();
    }

    private void moveTrialEnd(LocalDateTime trialEnd) {
        AgencySubscriptionEntity s = service.subscription(ORG);
        s.setTrialEndsAt(trialEnd);
        subscriptions.saveAndFlush(s);
    }

    @Test
    void aNewAgencyIsOnTrialAndSeesTheOffer() throws Exception {
        as(get("/api/v1/billing/subscription"), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("TRIAL"))
                .andExpect(jsonPath("$.plan").doesNotExist())
                .andExpect(jsonPath("$.plans[0].plan").value("ESSENTIEL"))
                .andExpect(jsonPath("$.plans[0].seatMonthlyHtCents").value(11900))
                .andExpect(jsonPath("$.plans[0].seatAnnualMonthlyHtCents").value(9500))
                .andExpect(jsonPath("$.plans[0].limits.messagesPerSeat").value(50))
                .andExpect(jsonPath("$.plans[2].plan").value("PREMIUM"))
                .andExpect(jsonPath("$.plans[2].seatMonthlyHtCents").value(24900))
                .andExpect(jsonPath("$.plans[3].seatMonthlyHtCents").value(29900))
                .andExpect(jsonPath("$.plans.length()").value(4))
                .andExpect(jsonPath("$.cardAvailable").value(true))
                .andExpect(jsonPath("$.transferAvailable").value(true))
                .andExpect(jsonPath("$.canManage").value(true));
        LocalDateTime trialEnd = sub().getTrialEndsAt();
        assertThat(trialEnd)
                .isAfter(LocalDateTime.now().plusDays(13))
                .isBefore(LocalDateTime.now().plusDays(15));

        // Les agents voient l'état (bandeau), pas l'écran ; le manager voit sans pouvoir choisir.
        as(get("/api/v1/billing/status"), "PRO")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("TRIAL"))
                .andExpect(jsonPath("$.hasPlan").value(false));
        as(get("/api/v1/billing/subscription"), "PRO").andExpect(status().isForbidden());
        as(get("/api/v1/billing/subscription"), "MANAGER")
                .andExpect(jsonPath("$.canManage").value(false));
        json(
                        post("/api/v1/billing/subscription"),
                        "MANAGER",
                        "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"method\":\"TRANSFER\"}")
                .andExpect(status().isForbidden());
    }

    @Test
    void choosingTransferIssuesAnInvoiceThatThePlatformMarksPaid() throws Exception {
        as(get("/api/v1/billing/subscription"), "ADMIN");
        json(
                        post("/api/v1/billing/subscription"),
                        "ADMIN",
                        "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"seats\":12,\"method\":\"TRANSFER\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkoutUrl").doesNotExist())
                .andExpect(jsonPath("$.view.plan").value("AGENCE"))
                .andExpect(jsonPath("$.view.seats").value(12))
                .andExpect(jsonPath("$.view.state").value("TRIAL"))
                .andExpect(jsonPath("$.view.openInvoice.amountTtcCents").value(272_160))
                .andExpect(jsonPath("$.view.transfer.rib").value("000 000 0000000000000000 00"));

        AgencyInvoiceEntity invoice = invoices.findByOrgIdAndStatus(ORG, InvoiceStatus.OPEN).get(0);
        assertThat(invoice.getNumber()).matches("ATL-\\d{4}-\\d{5}");
        assertThat(invoice.getPeriodStart()).isEqualTo(sub().getTrialEndsAt());
        assertThat(invoice.getDueAt()).isEqualTo(sub().getTrialEndsAt());
        assertThat(invoice.getAmountHtCents()).isEqualTo(226_800); // 12 × 189 MAD
        assertThat(invoice.getSeats()).isEqualTo(12);
        assertThat(invoice.getCustomerIce()).isEqualTo("001234567000089");
        // Offre fondateur fermée : prix public, pas de prix fondateur posé.
        assertThat(sub().getFounderUntil()).isNull();

        String html =
                as(get("/api/v1/billing/invoices/" + invoice.getId()), "ADMIN")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8)
                        .replace('\u00a0', ' ');
        assertThat(html)
                .contains("Facture " + invoice.getNumber())
                .contains("Atlas Test SARL")
                .contains("001234567000089")
                .contains("Abonnement Atlas Agence, par utilisateur, 1 mois")
                .contains("189,00 MAD")
                .contains("2 268,00 MAD")
                .contains("453,60 MAD")
                .contains("2 721,60 MAD")
                .contains("deux mille sept cent vingt et un dirhams et soixante centimes")
                .contains("000 000 0000000000000000 00")
                .contains("Motif du virement");
        // Une autre agence ne lit pas la facture.
        mockMvc.perform(
                        get("/api/v1/billing/invoices/" + invoice.getId())
                                .header(TENANT_HEADER, "abo-autre")
                                .with(jwtAs("abo-autre", "x", "ADMIN")))
                .andExpect(status().isNotFound());

        platform(
                        post("/api/v1/admin/billing/invoices/" + invoice.getId() + "/paid")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reference\":\"\"}"))
                .andExpect(status().isBadRequest());
        platform(
                        post("/api/v1/admin/billing/invoices/" + invoice.getId() + "/paid")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reference\":\"VIR-778899\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orgId").value(ORG))
                .andExpect(jsonPath("$.openInvoice").doesNotExist());
        assertThat(sub().getPaidUntil()).isEqualTo(invoice.getPeriodStart().plusMonths(1));
        as(get("/api/v1/billing/invoices"), "ADMIN")
                .andExpect(jsonPath("$[0].status").value("PAID"));
        // Les agences ne marquent pas leurs factures payées.
        as(
                        post("/api/v1/admin/billing/invoices/" + invoice.getId() + "/paid")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reference\":\"X\"}"),
                        "ADMIN")
                .andExpect(status().isForbidden());
    }

    @Test
    void theFounderPriceIsReservedToTheFirstTwentyAgencies() throws Exception {
        billingSettings.setFounderOfferOpen(true);
        founderCounter.update("UPDATE founder_offer SET granted = 19 WHERE id = 1");
        as(get("/api/v1/billing/subscription"), "ADMIN")
                .andExpect(jsonPath("$.founderOfferOpen").value(true))
                .andExpect(jsonPath("$.founderPlacesLeft").value(1));

        // La 20e agence a la dernière place.
        json(
                        post("/api/v1/billing/subscription"),
                        "ADMIN",
                        "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"seats\":12,\"method\":\"TRANSFER\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.view.openInvoice.amountTtcCents").value(136_080))
                .andExpect(jsonPath("$.view.founderPlacesLeft").value(0));
        assertThat(sub().getFounderUntil()).isNotNull();
        assertThat(
                        founderCounter.queryForObject(
                                "SELECT granted FROM founder_offer WHERE id = 1", Integer.class))
                .isEqualTo(20);

        // Une autre agence, une fois les 20 places prises : prix public.
        AgencySubscriptionEntity s = sub();
        s.setFounderUntil(null);
        s.setPlan(null);
        subscriptions.saveAndFlush(s);
        invoices.findByOrgIdAndStatus(ORG, InvoiceStatus.OPEN)
                .forEach(
                        i -> {
                            i.setStatus(InvoiceStatus.VOID);
                            invoices.saveAndFlush(i);
                        });
        as(get("/api/v1/billing/subscription"), "ADMIN")
                .andExpect(jsonPath("$.founderOfferOpen").value(false));
        json(
                        post("/api/v1/billing/subscription"),
                        "ADMIN",
                        "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"seats\":12,\"method\":\"TRANSFER\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.view.openInvoice.amountTtcCents").value(272_160));
        assertThat(sub().getFounderUntil()).isNull();
    }

    @Test
    void theFounderPriceHalvesTheFirstTwelveMonthsByTransferAndByCard() throws Exception {
        billingSettings.setFounderOfferOpen(true);
        as(get("/api/v1/billing/subscription"), "ADMIN")
                .andExpect(jsonPath("$.founderOfferOpen").value(true))
                .andExpect(jsonPath("$.founderUntil").doesNotExist())
                .andExpect(jsonPath("$.founderDiscountPercent").value(50));

        // Virement : la première facture (après l'essai) est à moitié prix, TVA comprise.
        json(
                        post("/api/v1/billing/subscription"),
                        "ADMIN",
                        "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"seats\":12,\"method\":\"TRANSFER\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.view.openInvoice.amountTtcCents").value(136_080))
                .andExpect(jsonPath("$.view.founderOfferOpen").value(false))
                .andExpect(jsonPath("$.view.founderUntil").exists());
        assertThat(sub().getFounderUntil()).isEqualTo(sub().getTrialEndsAt().plusMonths(12));
        AgencyInvoiceEntity invoice = invoices.findByOrgIdAndStatus(ORG, InvoiceStatus.OPEN).get(0);
        assertThat(invoice.getAmountHtCents()).isEqualTo(113_400); // 12 × 189 ÷ 2
        String html =
                as(get("/api/v1/billing/invoices/" + invoice.getId()), "ADMIN")
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        assertThat(html).contains("Prix fondateur");

        // Carte : le prix Stripe reste le prix public, un coupon de 50 % sur 12 prélèvements.
        json(
                        post("/api/v1/billing/subscription"),
                        "ADMIN",
                        "{\"plan\":\"RESEAU\",\"period\":\"MONTHLY\",\"seats\":10,\"method\":\"CARD\"}")
                .andExpect(status().isOk());
        assertThat(stripeRequests.stream().filter(r -> r.startsWith("/v1/coupons")).findFirst())
                .hasValueSatisfying(
                        r ->
                                assertThat(r)
                                        .contains("percent_off=50")
                                        .contains("duration=repeating")
                                        .contains("duration_in_months=12"));
        assertThat(
                        stripeRequests.stream()
                                .filter(r -> r.startsWith("/v1/checkout/sessions"))
                                .findFirst())
                .hasValueSatisfying(
                        r ->
                                assertThat(r)
                                        .contains("line_items[0][price_data][unit_amount]=358800")
                                        .contains("discounts[0][coupon]=co_fondateur1"));

        // Après les 12 mois : prix public, et le prix fondateur n'est pas reposé.
        AgencySubscriptionEntity s = sub();
        s.setFounderUntil(LocalDateTime.now().minusDays(1));
        subscriptions.saveAndFlush(s);
        json(
                        post("/api/v1/billing/subscription"),
                        "ADMIN",
                        "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"seats\":12,\"method\":\"TRANSFER\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.view.openInvoice.amountTtcCents").value(272_160));
        assertThat(sub().getFounderUntil()).isBefore(LocalDateTime.now());
    }

    @Test
    void afterTheGracePeriodTheAgencyIsReadOnlyButKeepsReadingAndPaying() throws Exception {
        String identity = "{\"name\":\"Agence du Port\"}";
        moveTrialEnd(LocalDateTime.now().minusDays(3));
        as(get("/api/v1/billing/status"), "PRO")
                .andExpect(jsonPath("$.state").value("PAYMENT_DUE"));
        json(put("/api/v1/agency/identity"), "MANAGER", identity).andExpect(status().isOk());

        moveTrialEnd(LocalDateTime.now().minusDays(8));
        as(get("/api/v1/billing/status"), "PRO").andExpect(jsonPath("$.state").value("READ_ONLY"));
        json(put("/api/v1/agency/identity"), "MANAGER", identity)
                .andExpect(status().isPaymentRequired())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.startsWith("SUBSCRIPTION_READ_ONLY")));
        as(get("/api/v1/agency/identity"), "MANAGER").andExpect(status().isOk());

        // Plus couverte : la facture part aujourd'hui, une semaine pour payer ; lecture seule
        // jusqu'au paiement.
        json(
                        post("/api/v1/billing/subscription"),
                        "ADMIN",
                        "{\"plan\":\"ESSENTIEL\",\"period\":\"ANNUAL\",\"method\":\"TRANSFER\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.view.state").value("READ_ONLY"));
        AgencyInvoiceEntity invoice = invoices.findByOrgIdAndStatus(ORG, InvoiceStatus.OPEN).get(0);
        // Sans nombre d'utilisateurs : les membres actifs, ici un seul (95 MAD × 12).
        assertThat(invoice.getAmountHtCents()).isEqualTo(114_000);
        assertThat(invoice.getPeriodEnd()).isEqualTo(invoice.getPeriodStart().plusMonths(12));
        platform(
                        post("/api/v1/admin/billing/invoices/" + invoice.getId() + "/paid")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reference\":\"VIR-1\"}"))
                .andExpect(status().isOk());
        json(put("/api/v1/agency/identity"), "MANAGER", identity).andExpect(status().isOk());
        as(get("/api/v1/billing/status"), "PRO").andExpect(jsonPath("$.state").value("ACTIVE"));
    }

    @Test
    void cancellingStopsAtTheEndOfThePeriodAndCanBeUndone() throws Exception {
        json(
                post("/api/v1/billing/subscription"),
                "ADMIN",
                "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"method\":\"TRANSFER\"}");
        as(post("/api/v1/billing/subscription/cancel"), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelAtPeriodEnd").value(true))
                .andExpect(jsonPath("$.openInvoice").doesNotExist());
        assertThat(invoices.findByOrgIdAndStatus(ORG, InvoiceStatus.VOID)).hasSize(1);
        as(post("/api/v1/billing/subscription/resume"), "ADMIN")
                .andExpect(jsonPath("$.cancelAtPeriodEnd").value(false))
                .andExpect(jsonPath("$.openInvoice.number").exists());
        // Résilié et plus couvert : lecture seule sans délai de grâce.
        as(post("/api/v1/billing/subscription/cancel"), "ADMIN");
        moveTrialEnd(LocalDateTime.now().minusHours(1));
        as(get("/api/v1/billing/status"), "PRO").andExpect(jsonPath("$.state").value("READ_ONLY"));
    }

    @Test
    void thePlatformCanOfferAccess() throws Exception {
        moveTrialEnd(LocalDateTime.now().minusDays(30));
        platform(
                        put("/api/v1/admin/billing/agencies/" + ORG + "/complimentary")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"complimentary\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("COMPLIMENTARY"));
        json(put("/api/v1/agency/identity"), "MANAGER", "{\"name\":\"Agence du Port\"}")
                .andExpect(status().isOk());
        json(
                        post("/api/v1/billing/subscription"),
                        "ADMIN",
                        "{\"plan\":\"AGENCE\",\"period\":\"MONTHLY\",\"method\":\"TRANSFER\"}")
                .andExpect(status().isConflict());
        platform(get("/api/v1/admin/billing"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$[?(@.orgId == '" + ORG + "')].agencyName")
                                .value("Agence du Port"));
        as(get("/api/v1/admin/billing"), "ADMIN").andExpect(status().isForbidden());
        // Fin de l'accès offert : un nouvel essai.
        platform(
                        put("/api/v1/admin/billing/agencies/" + ORG + "/complimentary")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"complimentary\":false}"))
                .andExpect(jsonPath("$.state").value("TRIAL"));
    }

    @Test
    void payingByCardGoesThroughStripeAndSignedEvents() throws Exception {
        as(get("/api/v1/billing/subscription"), "ADMIN");
        String body =
                json(
                                post("/api/v1/billing/subscription"),
                                "ADMIN",
                                "{\"plan\":\"RESEAU\",\"period\":\"MONTHLY\",\"seats\":10,\"method\":\"CARD\"}")
                        .andExpect(status().isOk())
                        .andExpect(
                                jsonPath("$.checkoutUrl")
                                        .value("https://checkout.stripe.test/cs_test1"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body).doesNotContain("sk_test");
        String checkout =
                stripeRequests.stream()
                        .filter(r -> r.startsWith("/v1/checkout/sessions"))
                        .findFirst()
                        .orElseThrow();
        assertThat(checkout)
                .contains("mode=subscription")
                .contains("customer=cus_test1")
                .contains("line_items[0][price_data][currency]=mad")
                .contains("line_items[0][price_data][unit_amount]=358800")
                .contains("line_items[0][price_data][recurring][interval]=month")
                .contains("subscription_data[trial_end]=")
                .contains("metadata[org_id]=" + ORG)
                .contains("auth=Bearer sk_test_atlas_fake");
        // Rien ne change avant la confirmation de Stripe.
        assertThat(sub().getPlan()).isNull();

        stripeEvent(
                        "{\"type\":\"checkout.session.completed\",\"data\":{\"object\":{\"mode\":\"subscription\","
                                + "\"client_reference_id\":\""
                                + ORG
                                + "\",\"customer\":\"cus_test1\",\"subscription\":\"sub_test1\","
                                + "\"metadata\":{\"org_id\":\""
                                + ORG
                                + "\",\"plan\":\"RESEAU\",\"period\":\"MONTHLY\",\"seats\":\"10\"}}}}")
                .andExpect(status().isOk());
        assertThat(sub().getPlan()).isEqualTo(Plan.RESEAU);
        assertThat(sub().getPaymentMethod()).isEqualTo(PaymentMethod.CARD);
        assertThat(sub().getStripeSubscriptionId()).isEqualTo("sub_test1");

        long start = Instant.now().getEpochSecond();
        long end = start + 30L * 86400;
        String paid =
                "{\"type\":\"invoice.paid\",\"data\":{\"object\":{\"id\":\"in_test1\",\"subscription\":\"sub_test1\","
                        + "\"amount_paid\":358800,\"lines\":{\"data\":[{\"period\":{\"start\":"
                        + start
                        + ",\"end\":"
                        + end
                        + "}}]}}}}";
        stripeEvent(paid).andExpect(status().isOk());
        stripeEvent(paid).andExpect(status().isOk());
        List<AgencyInvoiceEntity> paidInvoices =
                invoices.findByOrgIdAndStatus(ORG, InvoiceStatus.PAID);
        assertThat(paidInvoices).hasSize(1);
        assertThat(paidInvoices.get(0).getAmountTtcCents()).isEqualTo(358_800);
        assertThat(sub().getPaidUntil())
                .isEqualTo(
                        LocalDateTime.ofInstant(
                                Instant.ofEpochSecond(end), ZoneId.systemDefault()));
        as(get("/api/v1/billing/status"), "PRO").andExpect(jsonPath("$.state").value("ACTIVE"));

        // Signature fausse ou absente : refusé, rien n'est lu.
        mockMvc.perform(
                        post("/api/v1/webhooks/stripe")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(paid.replace("in_test1", "in_test2"))
                                .header("Stripe-Signature", "t=1,v1=00"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        post("/api/v1/webhooks/stripe")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(paid))
                .andExpect(status().isBadRequest());

        stripeEvent(
                "{\"type\":\"customer.subscription.deleted\",\"data\":{\"object\":{\"id\":\"sub_test1\"}}}");
        assertThat(sub().getStatus()).isEqualTo(SubscriptionStatus.CANCELLED);
    }

    @Test
    void theDailyRunWarnsOnceBeforeTheTrialEnds() throws Exception {
        moveTrialEnd(LocalDateTime.now().plusDays(2));
        service.dailyRun();
        String notice = sub().getLastNotice();
        assertThat(notice).startsWith("TRIAL_ENDING:");
        service.dailyRun();
        assertThat(sub().getLastNotice()).isEqualTo(notice);
    }

    @Test
    void theDailyRunIssuesTheRenewalInvoiceForTransfers() throws Exception {
        json(
                post("/api/v1/billing/subscription"),
                "ADMIN",
                "{\"plan\":\"ESSENTIEL\",\"period\":\"MONTHLY\",\"method\":\"TRANSFER\"}");
        AgencyInvoiceEntity first = invoices.findByOrgIdAndStatus(ORG, InvoiceStatus.OPEN).get(0);
        platform(
                post("/api/v1/admin/billing/invoices/" + first.getId() + "/paid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reference\":\"VIR-2\"}"));
        // La période payée finit dans 5 jours : la facture suivante part.
        AgencySubscriptionEntity s = sub();
        s.setTrialEndsAt(LocalDateTime.now().minusDays(30));
        s.setPaidUntil(LocalDateTime.now().plusDays(5));
        subscriptions.saveAndFlush(s);
        service.dailyRun();
        List<AgencyInvoiceEntity> open = invoices.findByOrgIdAndStatus(ORG, InvoiceStatus.OPEN);
        assertThat(open).hasSize(1);
        assertThat(open.get(0).getPeriodStart()).isEqualTo(s.getPaidUntil());
        assertThat(open.get(0).getNumber()).isNotEqualTo(first.getNumber());
        service.dailyRun();
        assertThat(invoices.findByOrgIdAndStatus(ORG, InvoiceStatus.OPEN)).hasSize(1);
    }

    private ResultActions stripeEvent(String payload) throws Exception {
        long t = Instant.now().getEpochSecond();
        return mockMvc.perform(
                post("/api/v1/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .header(
                                "Stripe-Signature",
                                "t="
                                        + t
                                        + ",v1="
                                        + StripeSignature.hmac(
                                                "whsec_atlas_test", t + "." + payload)));
    }

    @SuppressWarnings("unused")
    private JsonNode read(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
