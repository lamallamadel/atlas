package com.example.backend.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Le seed de démonstration ({@code db/demo/demo-seed.sql}) se charge sur le schéma des migrations
 * et se lit par l'application comme des données réelles. Exécuté dans la transaction du test
 * (annulée à la fin) pour ne pas polluer les autres tests.
 */
@BackendE2ETest
class DemoSeedBackendE2ETest extends BaseBackendE2ETest {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private com.example.backend.learning.DossierOutcomeService outcomes;

    @BeforeEach
    void seed() throws Exception {
        Connection c = DataSourceUtils.getConnection(dataSource);
        assertThat(DemoSeedLoader.alreadyLoaded(c)).isFalse();
        DemoSeedLoader.execute(c);
        assertThat(DemoSeedLoader.alreadyLoaded(c)).isTrue();
    }

    private <T extends MockHttpServletRequestBuilder> T as(
            T builder, String org, String sub, String... roles) {
        builder.header(TENANT_HEADER, org).header(CORRELATION_ID_HEADER, "demo-seed");
        builder.with(jwtAs(org, sub, roles));
        return builder;
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    @Test
    void volumes() {
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM organization WHERE org_id LIKE 'DEMO-%' AND"
                                        + " org_type = 'AGENCY' AND org_id <> 'DEMO-PLATFORM'"))
                .isEqualTo(10);
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM organization WHERE org_id LIKE 'OWN-DEMO%'"
                                        + " AND org_type = 'OWNER'"))
                .isEqualTo(10);
        // L'équipe Atlas n'est pas une agence : ni parrainage, ni compteur d'agences du portail.
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM organization WHERE org_id = 'DEMO-PLATFORM'"
                                        + " AND org_type = 'PLATFORM'"))
                .isEqualTo(1);
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM organization WHERE org_id LIKE 'DEMO-%' AND"
                                        + " verified = FALSE"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM property WHERE owner_org_id LIKE 'OWN-DEMO%'"))
                .isEqualTo(20);
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM property WHERE owner_org_id LIKE 'OWN-DEMO%'"
                                        + " AND transaction_type = 'RENT'"))
                .isEqualTo(9);
        assertThat(count("SELECT COUNT(*) FROM agency_zone WHERE org_id LIKE 'DEMO-%'"))
                .isGreaterThanOrEqualTo(20);
        assertThat(count("SELECT COUNT(*) FROM mandate WHERE agency_org_id LIKE 'DEMO-%'"))
                .isEqualTo(9);
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM mandate WHERE dossier_id IS NULL AND"
                                        + " agency_org_id LIKE 'DEMO-%'"))
                .isZero();
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM dossier WHERE org_id LIKE 'DEMO-%' AND"
                                        + " case_type LIKE 'CRM_LEAD_%'"))
                .isEqualTo(76);
        assertThat(
                        count(
                                "SELECT COUNT(DISTINCT assigned_to) FROM dossier WHERE org_id LIKE"
                                        + " 'DEMO-%'"))
                .isGreaterThanOrEqualTo(25);
        assertThat(count("SELECT COUNT(*) FROM mandate_offer WHERE agency_org_id LIKE 'DEMO-%'"))
                .isEqualTo(5);
        assertThat(count("SELECT COUNT(*) FROM agency_review WHERE agency_org_id LIKE 'DEMO-%'"))
                .isEqualTo(3);
    }

    @Test
    void ownerFollowsHerMandate_withOffersAndOnlyVisibleEvents() throws Exception {
        String body =
                mockMvc.perform(
                                as(
                                        get("/api/v1/owner/mandates"),
                                        "OWN-DEMO01",
                                        "demo-owner-01",
                                        "OWNER"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[0].agencyName").value("Agence du Détroit"))
                        .andExpect(jsonPath("$[0].status").value("MANDATE_ACTIVE"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long mandateId = objectMapper.readTree(body).get(0).get("id").asLong();
        String followUp =
                mockMvc.perform(
                                as(
                                        get("/api/v1/owner/mandates/" + mandateId),
                                        "OWN-DEMO01",
                                        "demo-owner-01",
                                        "OWNER"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.offers.length()").value(2))
                        .andExpect(jsonPath("$.events.length()").value(3))
                        .andExpect(jsonPath("$.listings[0].status").value("PUBLISHED"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(followUp).doesNotContain("ne pas communiquer");
    }

    @Test
    void agencySeesTheMarketplace_withCompatibleBuyersFromItsOwnPortfolio() throws Exception {
        String list =
                mockMvc.perform(
                                as(
                                        get("/api/v1/marketplace/requests"),
                                        "DEMO-DETROIT",
                                        "demo-detroit-manager",
                                        "MANAGER",
                                        "PRO"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode villa = null;
        for (JsonNode r : objectMapper.readTree(list)) {
            if ("Boubana".equals(r.path("district").asText())) {
                villa = r;
            }
        }
        assertThat(villa)
                .as("la villa de Boubana est dans la bourse de l'Agence du Détroit")
                .isNotNull();
        mockMvc.perform(
                        as(
                                get("/api/v1/marketplace/requests/" + villa.get("id").asLong()),
                                "DEMO-DETROIT",
                                "demo-detroit-manager",
                                "MANAGER",
                                "PRO"))
                .andExpect(jsonPath("$.compatibleBuyers").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.myProposal.status").value("MPROP_SENT"));

        mockMvc.perform(
                        as(
                                get("/api/v1/marketplace/mandates"),
                                "DEMO-DETROIT",
                                "demo-detroit-agent1",
                                "AGENT",
                                "PRO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(
                        as(
                                get("/api/v1/agency/marketplace-profile"),
                                "DEMO-DETROIT",
                                "demo-detroit-directeur",
                                "ADMIN"))
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.rating").value(5.0))
                .andExpect(jsonPath("$.zones.length()").value(3));
    }

    @Test
    void ownerGetsRecommendations_fromTheZoneOnly() throws Exception {
        String reqs =
                mockMvc.perform(
                                as(
                                        get("/api/v1/owner/mandate-requests"),
                                        "OWN-DEMO02",
                                        "demo-owner-02",
                                        "OWNER"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long openId = -1;
        for (JsonNode r : objectMapper.readTree(reqs)) {
            if ("MREQ_OPEN".equals(r.path("status").asText())) {
                openId = r.get("id").asLong();
            }
        }
        assertThat(openId).isPositive();
        mockMvc.perform(
                        as(
                                get("/api/v1/owner/mandate-requests/" + openId),
                                "OWN-DEMO02",
                                "demo-owner-02",
                                "OWNER"))
                .andExpect(jsonPath("$.proposals.length()").value(3));
        mockMvc.perform(
                        as(
                                get("/api/v1/owner/mandate-requests/" + openId + "/recommended"),
                                "OWN-DEMO02",
                                "demo-owner-02",
                                "OWNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].orgId", hasItem("DEMO-DETROIT")))
                .andExpect(jsonPath("$[*].orgId", not(hasItem("DEMO-KECH"))))
                .andExpect(jsonPath("$[*].orgId", not(hasItem("DEMO-CASAPRESTIGE"))));
    }

    @Test
    void priceReference_usesDistrictAskingPrices() throws Exception {
        Long p01 =
                jdbc.queryForObject(
                        "SELECT id FROM property WHERE owner_org_id = 'OWN-DEMO01' AND district ="
                                + " 'Malabata'",
                        Long.class);
        mockMvc.perform(
                        as(
                                get("/api/v1/owner/properties/" + p01 + "/price-reference"),
                                "OWN-DEMO01",
                                "demo-owner-01",
                                "OWNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.scope").value("DISTRICT"))
                .andExpect(jsonPath("$.area").value("Malabata"))
                .andExpect(jsonPath("$.comparables").value(greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.basis").value("ASKING_PRICES"));
        JsonNode ref =
                objectMapper.readTree(
                        mockMvc.perform(
                                        as(
                                                get(
                                                        "/api/v1/owner/properties/"
                                                                + p01
                                                                + "/price-reference"),
                                                "OWN-DEMO01",
                                                "demo-owner-01",
                                                "OWNER"))
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        assertThat(ref.get("low").asDouble()).isLessThanOrEqualTo(ref.get("mid").asDouble());
        assertThat(ref.get("mid").asDouble()).isLessThanOrEqualTo(ref.get("high").asDouble());
        // Un autre propriétaire n'a pas accès au bien.
        mockMvc.perform(
                        as(
                                get("/api/v1/owner/properties/" + p01 + "/price-reference"),
                                "OWN-DEMO02",
                                "demo-owner-02",
                                "OWNER"))
                .andExpect(status().isNotFound());
    }

    @Test
    void liquidity_tangerIsOpen_andMarrakechStillBuilding() throws Exception {
        mockMvc.perform(
                        as(
                                get("/api/v1/admin/marketplace/liquidity"),
                                "DEMO-PLATFORM",
                                "super-1",
                                "SUPER_ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minVerifiedAgencies").value(3))
                .andExpect(jsonPath("$.zones[0].status").value("OPEN"))
                .andExpect(jsonPath("$.zones[?(@.city == 'Tanger')].status").value(hasItem("OPEN")))
                .andExpect(
                        jsonPath("$.zones[?(@.city == 'Tanger')].openRequests")
                                .value(hasItem(greaterThanOrEqualTo(1))))
                .andExpect(
                        jsonPath("$.zones[?(@.city == 'Marrakech')].pendingAgencies")
                                .value(hasItem(1)))
                .andExpect(
                        jsonPath("$.zones[?(@.city == 'Marrakech')].status")
                                .value(hasItem("BUILDING")));
    }

    @Test
    void performance_isPrivateUntilPublished_thenOwnersSeeReliableIndicatorsOnly()
            throws Exception {
        String base = "/api/v1/agency/marketplace-profile/performance";
        mockMvc.perform(as(get(base), "DEMO-DETROIT", "demo-detroit-directeur", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(false))
                .andExpect(jsonPath("$.indicators.length()").value(5))
                .andExpect(
                        jsonPath("$.indicators[?(@.metric == 'LEAD_RESPONSE_MINUTES')].value")
                                .value(hasItem(25.0)))
                .andExpect(
                        jsonPath("$.indicators[?(@.metric == 'LEAD_RESPONSE_MINUTES')].reliable")
                                .value(hasItem(true)));

        String owner = "/api/v1/owner/agencies/performance?orgIds=DEMO-DETROIT,DEMO-IBERIA";
        mockMvc.perform(as(get(owner), "OWN-DEMO01", "demo-owner-01", "OWNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(
                        as(
                                        put(base + "/publication"),
                                        "DEMO-DETROIT",
                                        "demo-detroit-agent1",
                                        "AGENT")
                                .contentType("application/json")
                                .content("{\"published\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        as(
                                        put(base + "/publication"),
                                        "DEMO-DETROIT",
                                        "demo-detroit-directeur",
                                        "ADMIN")
                                .contentType("application/json")
                                .content("{\"published\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(true));

        mockMvc.perform(as(get(owner), "OWN-DEMO01", "demo-owner-01", "OWNER"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].agencyOrgId").value("DEMO-DETROIT"))
                .andExpect(jsonPath("$[0].indicators[*].reliable", not(hasItem(false))))
                .andExpect(jsonPath("$[0].indicators[*].metric", hasItem("LEAD_RESPONSE_MINUTES")));
    }

    @Test
    void winLoss_detroitHistoryShowsWhatWinsAndWhatLoses() throws Exception {
        outcomes.reconcile(10);
        mockMvc.perform(
                        as(
                                get("/api/v1/learning/win-loss?months=12"),
                                "DEMO-DETROIT",
                                "demo-detroit-directeur",
                                "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closed").value(greaterThanOrEqualTo(36)))
                .andExpect(jsonPath("$.winRate").exists())
                .andExpect(
                        jsonPath("$.byFirstContact[?(@.key == 'UNDER_15_MIN')].winRate")
                                .value(hasItem(greaterThanOrEqualTo(0.7))))
                .andExpect(jsonPath("$.byPriceGap[?(@.key == 'WELL_ABOVE')].won").value(hasItem(0)))
                .andExpect(jsonPath("$.stages.length()").value(4))
                .andExpect(jsonPath("$.stages[0].code").value("CRM_NEW"))
                .andExpect(jsonPath("$.lostReasons[0].code").exists());
    }

    @Test
    void verificationPage_vouchesForVerifiedAgencies_only() throws Exception {
        Long detroit =
                jdbc.queryForObject(
                        "SELECT MIN(id) FROM annonce WHERE org_id = 'DEMO-DETROIT' AND status ="
                                + " 'PUBLISHED'",
                        Long.class);
        Long kech =
                jdbc.queryForObject(
                        "SELECT MIN(id) FROM annonce WHERE org_id = 'DEMO-KECH' AND status ="
                                + " 'PUBLISHED'",
                        Long.class);
        mockMvc.perform(get("/api/v1/portal/verification/" + detroit))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.publisherName").value("Agence du Détroit"))
                .andExpect(
                        jsonPath("$.listingUrl")
                                .value(org.hamcrest.Matchers.endsWith("/annonces/" + detroit)));
        if (kech != null) {
            mockMvc.perform(get("/api/v1/portal/verification/" + kech))
                    .andExpect(jsonPath("$.verified").value(false))
                    .andExpect(jsonPath("$.agencyVerified").value(false));
        }
        mockMvc.perform(get("/api/v1/portal/verification/999999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void priceMap_showsDistrictsWithEnoughAskingPrices() throws Exception {
        mockMvc.perform(get("/api/v1/portal/prices?city=tanger"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Tanger"))
                .andExpect(jsonPath("$.category").value("Appartement"))
                .andExpect(jsonPath("$.basis").value("ASKING_PRICES"))
                .andExpect(jsonPath("$.sale.city.sample").value(greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.sale.districts[*].area", hasItem("Malabata")))
                .andExpect(jsonPath("$.sale.districts[*].sample", not(hasItem(1))))
                .andExpect(jsonPath("$.sale.districts[*].sample", not(hasItem(2))));
        mockMvc.perform(get("/api/v1/portal/prices?city=Tanger&category=Villa"))
                .andExpect(jsonPath("$.category").value("Villa"))
                .andExpect(jsonPath("$.sale.districts[*].area", hasItem("Boubana")));
    }

    @Test
    void portalListsOwnerAndAgencyListings_withPhotos() throws Exception {
        String page =
                mockMvc.perform(
                                get("/api/v1/portal/annonces")
                                        .param("city", "Tanger")
                                        .param("size", "50"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode content = objectMapper.readTree(page).get("content");
        boolean owner = false;
        boolean agency = false;
        for (JsonNode a : content) {
            if ("Studio meublé centre-ville".equals(a.path("title").asText())) {
                owner =
                        "OWNER".equals(a.path("publisherKind").asText())
                                && a.path("photos").size() > 0;
            }
            if ("Appartement 3 pièces vue mer".equals(a.path("title").asText())) {
                agency = "AGENCY".equals(a.path("publisherKind").asText());
            }
        }
        assertThat(owner).as("annonce de particulier avec photos").isTrue();
        assertThat(agency).as("annonce de l'agence mandatée").isTrue();
    }

    @Test
    void mandateDossierFollowsTheMandateWorkflow() throws Exception {
        Long dossierId =
                jdbc.queryForObject(
                        "SELECT dossier_id FROM mandate m JOIN property p ON p.id = m.property_id"
                                + " WHERE p.title = 'Appartement 3 pièces vue mer'",
                        Long.class);
        mockMvc.perform(
                        as(
                                get("/api/v1/dossiers/" + dossierId + "/transitions"),
                                "DEMO-DETROIT",
                                "demo-detroit-agent1",
                                "AGENT",
                                "PRO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value("CRM_OFFER_RECEIVED"))
                .andExpect(jsonPath("$.transitions[*].statusCode", hasItem("CRM_NEGOTIATION")));
    }

    /** Agenda et rapports de l'agence de démonstration : lus à chaque ouverture en local. */
    /** Une réunion passée avec son compte rendu, une à venir et une absence par agence. */
    @Test
    void chaqueAgenceASesReunionsEtUneAbsence() throws Exception {
        for (String org : new String[] {"DEMO-DETROIT", "DEMO-KECH"}) {
            String agent = org.toLowerCase() + "-agent1";
            mockMvc.perform(as(get("/api/v1/meetings"), org, agent, "PRO"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].myReply").value("PENDING"));
            String past =
                    mockMvc.perform(as(get("/api/v1/meetings?view=PAST"), org, agent, "PRO"))
                            .andExpect(jsonPath("$.content.length()").value(1))
                            .andReturn()
                            .getResponse()
                            .getContentAsString();
            long id = objectMapper.readTree(past).at("/content/0/id").asLong();
            mockMvc.perform(as(get("/api/v1/meetings/" + id), org, agent, "PRO"))
                    .andExpect(jsonPath("$.participants.length()").value(4))
                    .andExpect(jsonPath("$.decisions.length()").value(1))
                    .andExpect(jsonPath("$.actions[0].sent").value(false));
        }
        assertThat(count("SELECT COUNT(*) FROM member_absence WHERE org_id LIKE 'DEMO-%'"))
                .isEqualTo(10);
    }

    @Test
    void agendaEtRapportsSOuvrent() throws Exception {
        mockMvc.perform(
                        as(
                                get("/api/v1/appointments").param("size", "100"),
                                "DEMO-DETROIT",
                                "demo-detroit-directeur",
                                "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()", greaterThanOrEqualTo(1)));
        for (String report : new String[] {"kpi", "analytics"}) {
            mockMvc.perform(
                            as(
                                    get("/api/v1/reports/" + report),
                                    "DEMO-DETROIT",
                                    "demo-detroit-directeur",
                                    "ADMIN"))
                    .andExpect(status().isOk());
        }
    }
}
