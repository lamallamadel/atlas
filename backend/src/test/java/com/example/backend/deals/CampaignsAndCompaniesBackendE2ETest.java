package com.example.backend.deals;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.billing.AgencySubscriptionEntity;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.BillingPeriod;
import com.example.backend.billing.Plan;
import com.example.backend.billing.SubscriptionStatus;
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Campagnes et sociétés de l'agence (ADR 0015, lot 7). */
@BackendE2ETest
class CampaignsAndCompaniesBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-CAMPAIGN-A";
    private static final String OTHER = "ORG-CAMPAIGN-B";
    private static final String LIMITED = "ORG-CAMPAIGN-ESSENTIEL";

    @Autowired private EntityManager em;
    @Autowired private AgencySubscriptionRepository subscriptions;

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private ResultActions call(
            MockHttpServletRequestBuilder b, String org, String role, String body)
            throws Exception {
        b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
        if (body != null) {
            b.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        ResultActions r = mockMvc.perform(b);
        em.flush();
        em.clear();
        return r;
    }

    private ResultActions manager(MockHttpServletRequestBuilder b, String body) throws Exception {
        return call(b, ORG, "MANAGER", body);
    }

    private ResultActions agent(MockHttpServletRequestBuilder b, String body) throws Exception {
        return call(b, ORG, "AGENT", body);
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private long id(ResultActions r) throws Exception {
        r.andExpect(status().isCreated());
        return json(r).get("id").asLong();
    }

    private long campaign() throws Exception {
        return id(
                manager(
                        post("/api/v1/campaigns"),
                        "{\"name\":\"Salon de Tanger\",\"startsOn\":\"2026-11-01\"}"));
    }

    private long dossier(String caseType, String phone) throws Exception {
        return id(
                agent(
                        post("/api/v1/dossiers"),
                        "{\"leadName\":\"Nadia Fassi\",\"leadPhone\":\""
                                + phone
                                + "\",\"caseType\":\""
                                + caseType
                                + "\"}"));
    }

    private void move(long dossier, String... codes) throws Exception {
        for (String code : codes) {
            if (code.equals("CRM_CLOSED_WON")) {
                agent(
                                post("/api/v1/dossiers/" + dossier + "/sale"),
                                "{\"finalPrice\":900000,\"closedOn\":\"" + java.time.LocalDate.now() + "\"}")
                        .andExpect(status().isNoContent());
                continue;
            }
            agent(
                            patch("/api/v1/dossiers/" + dossier + "/status"),
                            "{\"statusCode\":\""
                                    + code
                                    + (code.equals("CRM_CLOSED_LOST")
                                            ? "\",\"lossReason\":\"PRICE_TOO_HIGH\"}"
                                            : "\"}"))
                    .andExpect(status().isOk());
        }
    }

    /** Ces dossiers viennent de la campagne. */
    private void from(long campaign, long... dossiers) throws Exception {
        for (long d : dossiers) {
            agent(
                            put("/api/v1/dossiers/" + d + "/deal/campaign"),
                            "{\"campaignId\":" + campaign + "}")
                    .andExpect(status().isOk());
        }
    }

    private long contactOf(long dossier) throws Exception {
        return json(agent(get("/api/v1/dossiers/" + dossier + "/deal"), null))
                .at("/contact/id")
                .asLong();
    }

    @Test
    void figuresFollowTheDossiersOfItsLeads() throws Exception {
        long campaign = campaign();
        String origin = "{\"campaignId\":" + campaign + "}";
        long fresh = dossier("CRM_LEAD_BUY", "0612000001");
        long won = dossier("CRM_LEAD_BUY", "0612000002");
        for (long d : new long[] {fresh, won}) {
            agent(put("/api/v1/dossiers/" + d + "/deal/campaign"), origin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.campaign.name").value("Salon de Tanger"));
        }
        move(won, "CRM_QUALIFYING", "CRM_QUALIFIED", "CRM_VISIT_PLANNED", "CRM_CLOSED_WON");
        agent(get("/api/v1/campaigns/" + campaign), null)
                .andExpect(jsonPath("$.leads").value(2))
                .andExpect(jsonPath("$.qualified").value(1))
                .andExpect(jsonPath("$.won").value(1));

        agent(put("/api/v1/dossiers/" + fresh + "/deal/campaign"), "{\"campaignId\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaign").isEmpty());
        agent(get("/api/v1/campaigns").param("q", "salon"), null)
                .andExpect(jsonPath("$.content[0].leads").value(1));
        // Un mandat n'a pas de lead : il ne vient pas d'une campagne.
        agent(
                        put(
                                "/api/v1/dossiers/"
                                        + dossier("CRM_MANDATE_SALE", "0612000003")
                                        + "/deal/campaign"),
                        origin)
                .andExpect(status().isConflict());
    }

    @Test
    void managersManage_agentsOnlyEnrol() throws Exception {
        long campaign = campaign();
        agent(post("/api/v1/campaigns"), "{\"name\":\"X\"}").andExpect(status().isForbidden());
        agent(put("/api/v1/campaigns/" + campaign), "{\"name\":\"X\"}")
                .andExpect(status().isForbidden());
        manager(
                        put("/api/v1/campaigns/" + campaign),
                        "{\"name\":\"Salon\",\"startsOn\":\"2026-11-02\",\"endsOn\":\"2026-11-01\"}")
                .andExpect(status().isBadRequest());
        manager(put("/api/v1/campaigns/" + campaign), "{\"name\":\"Salon 2026\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Salon 2026"));

        long dossier = dossier("CRM_LEAD_BUY", "0612000004");
        move(dossier, "CRM_QUALIFYING", "CRM_QUALIFIED");
        String member = "/api/v1/campaigns/" + campaign + "/contacts/" + contactOf(dossier);
        agent(put(member), null).andExpect(status().isNoContent());
        agent(put(member), null).andExpect(status().isNoContent());
        agent(get("/api/v1/campaigns/" + campaign + "/contacts"), null)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].displayName").value("Nadia Fassi"));
        agent(delete(member), null).andExpect(status().isNoContent());
        agent(get("/api/v1/campaigns/" + campaign + "/contacts"), null)
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    /**
     * Canal et objectif d'une campagne (V267). Les autres cas d'une écriture sont déjà tenus : rôle
     * et autre agence par les tests de cette classe, lecture seule par {@code
     * BillingBackendE2ETest} (règle commune à toutes les écritures) ; les campagnes n'ont pas de
     * module à désactiver.
     */
    @Test
    void aCampaign_keepsItsChannelAndItsGoal() throws Exception {
        String full =
                "{\"name\":\"Portes ouvertes Malabata\",\"channel\":\"EVENT\","
                        + "\"goalMetric\":\"LEADS\",\"goalTarget\":40}";
        long campaign =
                id(
                        manager(post("/api/v1/campaigns"), full)
                                .andExpect(jsonPath("$.channel").value("EVENT"))
                                .andExpect(jsonPath("$.goalMetric").value("LEADS"))
                                .andExpect(jsonPath("$.goalTarget").value(40)));
        // Relu par un agent, sur la fiche et dans la liste.
        agent(get("/api/v1/campaigns/" + campaign), null)
                .andExpect(jsonPath("$.channel").value("EVENT"))
                .andExpect(jsonPath("$.goalMetric").value("LEADS"))
                .andExpect(jsonPath("$.goalTarget").value(40));
        agent(get("/api/v1/campaigns").param("q", "malabata"), null)
                .andExpect(jsonPath("$.content[0].channel").value("EVENT"))
                .andExpect(jsonPath("$.content[0].goalTarget").value(40));

        // Un canal inconnu, un objectif à moitié rempli ou nul : refusés, rien n'est écrit.
        for (String wrong :
                new String[] {
                    "\"channel\":\"FAX\"",
                    "\"goalMetric\":\"OPENED\",\"goalTarget\":5",
                    "\"goalMetric\":\"WON\"",
                    "\"goalTarget\":5",
                    "\"goalMetric\":\"WON\",\"goalTarget\":0"
                }) {
            manager(put("/api/v1/campaigns/" + campaign), "{\"name\":\"Autre nom\"," + wrong + "}")
                    .andExpect(status().isBadRequest());
            manager(post("/api/v1/campaigns"), "{\"name\":\"Refusée\"," + wrong + "}")
                    .andExpect(status().isBadRequest());
        }
        agent(put("/api/v1/campaigns/" + campaign), full.replace("EVENT", "WEB"))
                .andExpect(status().isForbidden());
        manager(get("/api/v1/campaigns/" + campaign), null)
                .andExpect(jsonPath("$.name").value("Portes ouvertes Malabata"))
                .andExpect(jsonPath("$.channel").value("EVENT"))
                .andExpect(jsonPath("$.goalMetric").value("LEADS"))
                .andExpect(jsonPath("$.goalTarget").value(40));
        manager(get("/api/v1/campaigns").param("q", "Refusée"), null)
                .andExpect(jsonPath("$.totalElements").value(0));

        // L'enregistrement remplace tout : changer l'objectif, puis le retirer avec le canal.
        manager(
                        put("/api/v1/campaigns/" + campaign),
                        "{\"name\":\"Portes ouvertes Malabata\",\"channel\":\"SOCIAL_MEDIA\","
                                + "\"goalMetric\":\"WON\",\"goalTarget\":6}")
                .andExpect(status().isOk());
        manager(get("/api/v1/campaigns/" + campaign), null)
                .andExpect(jsonPath("$.channel").value("SOCIAL_MEDIA"))
                .andExpect(jsonPath("$.goalMetric").value("WON"))
                .andExpect(jsonPath("$.goalTarget").value(6));
        manager(put("/api/v1/campaigns/" + campaign), "{\"name\":\"Portes ouvertes Malabata\"}")
                .andExpect(status().isOk());
        manager(get("/api/v1/campaigns/" + campaign), null)
                .andExpect(jsonPath("$.channel").isEmpty())
                .andExpect(jsonPath("$.goalMetric").isEmpty())
                .andExpect(jsonPath("$.goalTarget").isEmpty());

        // Une campagne créée comme avant, sans canal ni objectif, reste acceptée.
        manager(get("/api/v1/campaigns/" + campaign()), null)
                .andExpect(jsonPath("$.channel").isEmpty())
                .andExpect(jsonPath("$.goalMetric").isEmpty());
    }

    /**
     * Budget d'une campagne (V268) : réservé aux managers, à partir de 1 dirham. Rôle, autre
     * agence, lecture seule et module : comme pour le canal et l'objectif, ci-dessus.
     */
    @Test
    void theBudget_isForManagers_andStartsAtOne() throws Exception {
        long campaign =
                id(
                        manager(
                                        post("/api/v1/campaigns"),
                                        "{\"name\":\"Salon du logement\",\"budget\":15000}")
                                .andExpect(jsonPath("$.budget").value(15000)));
        manager(get("/api/v1/campaigns/" + campaign), null)
                .andExpect(jsonPath("$.budget").value(15000));
        agent(get("/api/v1/campaigns/" + campaign), null)
                .andExpect(jsonPath("$.name").value("Salon du logement"))
                .andExpect(jsonPath("$.budget").isEmpty());
        agent(get("/api/v1/campaigns").param("q", "logement"), null)
                .andExpect(jsonPath("$.content[0].budget").isEmpty());

        manager(put("/api/v1/campaigns/" + campaign), "{\"name\":\"Autre\",\"budget\":0}")
                .andExpect(status().isBadRequest());
        manager(post("/api/v1/campaigns"), "{\"name\":\"Refusée\",\"budget\":-5}")
                .andExpect(status().isBadRequest());
        manager(get("/api/v1/campaigns/" + campaign), null)
                .andExpect(jsonPath("$.name").value("Salon du logement"))
                .andExpect(jsonPath("$.budget").value(15000));
        manager(get("/api/v1/campaigns").param("q", "Refusée"), null)
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void theList_filtersByStateAndChannel_andTheSummaryCounts() throws Exception {
        LocalDate today = LocalDate.now();
        String body = "{\"name\":\"%s\",\"startsOn\":\"%s\",\"endsOn\":%s,\"channel\":\"%s\"}";
        manager(
                        post("/api/v1/campaigns"),
                        body.formatted("En cours", today.minusDays(3), "null", "EVENT"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("ACTIVE"));
        manager(
                        post("/api/v1/campaigns"),
                        body.formatted("À venir", today.plusDays(9), "null", "SOCIAL_MEDIA"))
                .andExpect(jsonPath("$.state").value("UPCOMING"));
        manager(
                        post("/api/v1/campaigns"),
                        body.formatted(
                                "Terminée",
                                today.minusDays(30),
                                "\"" + today.minusDays(1) + "\"",
                                "EVENT"))
                .andExpect(jsonPath("$.state").value("ENDED"));

        agent(get("/api/v1/campaigns").param("state", "ACTIVE"), null)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("En cours"));
        agent(get("/api/v1/campaigns").param("state", "ENDED"), null)
                .andExpect(jsonPath("$.content[0].name").value("Terminée"));
        agent(get("/api/v1/campaigns").param("channel", "EVENT"), null)
                .andExpect(jsonPath("$.totalElements").value(2));
        agent(get("/api/v1/campaigns").param("channel", "EVENT").param("state", "UPCOMING"), null)
                .andExpect(jsonPath("$.totalElements").value(0));
        agent(get("/api/v1/campaigns").param("size", "2").param("page", "1"), null)
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));
        agent(get("/api/v1/campaigns").param("state", "PAUSED"), null)
                .andExpect(status().isBadRequest());

        agent(get("/api/v1/campaigns/summary"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaigns").value(3))
                .andExpect(jsonPath("$.active").value(1))
                .andExpect(jsonPath("$.matching").value(3))
                .andExpect(jsonPath("$.matchingActive").value(1))
                .andExpect(jsonPath("$.matchingUpcoming").value(1))
                .andExpect(jsonPath("$.matchingEnded").value(1))
                .andExpect(jsonPath("$.channels[0]").value("EVENT"))
                .andExpect(jsonPath("$.channels[1]").value("SOCIAL_MEDIA"))
                .andExpect(jsonPath("$.limit.open").value(2))
                .andExpect(jsonPath("$.limit.reached").value(false));
        agent(get("/api/v1/campaigns/summary").param("channel", "EVENT").param("q", "termin"), null)
                .andExpect(jsonPath("$.campaigns").value(3))
                .andExpect(jsonPath("$.matching").value(1))
                .andExpect(jsonPath("$.matchingEnded").value(1));
    }

    @Test
    void eachChannel_showsWhatItBroughtIn_andItsCostToManagersOnly() throws Exception {
        long paid =
                id(
                        manager(
                                post("/api/v1/campaigns"),
                                "{\"name\":\"Salon\",\"channel\":\"EVENT\",\"budget\":10000}"));
        long free =
                id(
                        manager(
                                post("/api/v1/campaigns"),
                                "{\"name\":\"Stand\",\"channel\":\"EVENT\"}"));
        campaign();
        long won = dossier("CRM_LEAD_BUY", "0612000011");
        from(paid, won, dossier("CRM_LEAD_BUY", "0612000012"));
        from(free, dossier("CRM_LEAD_RENT", "0612000013"));
        move(won, "CRM_QUALIFYING", "CRM_QUALIFIED", "CRM_VISIT_PLANNED", "CRM_CLOSED_WON");

        manager(get("/api/v1/campaigns/channels"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].channel").value("EVENT"))
                .andExpect(jsonPath("$[0].campaigns").value(2))
                .andExpect(jsonPath("$[0].leads").value(3))
                .andExpect(jsonPath("$[0].qualified").value(1))
                .andExpect(jsonPath("$[0].won").value(1))
                .andExpect(jsonPath("$[0].budget").value(10000))
                .andExpect(jsonPath("$[0].paidLeads").value(2))
                // Campagne créée avant qu'on lui demande un canal.
                .andExpect(jsonPath("$[1].channel").isEmpty())
                .andExpect(jsonPath("$[1].campaigns").value(1))
                .andExpect(jsonPath("$[1].leads").value(0));
        agent(get("/api/v1/campaigns/channels"), null)
                .andExpect(jsonPath("$[0].leads").value(3))
                .andExpect(jsonPath("$[0].budget").isEmpty())
                .andExpect(jsonPath("$[0].paidLeads").isEmpty());
    }

    @Test
    void theOverviewAndTheLeads_followTheDossiers() throws Exception {
        long campaign = campaign();
        long fresh = dossier("CRM_LEAD_BUY", "0612000021");
        long won = dossier("CRM_LEAD_BUY", "0612000022");
        long lost = dossier("CRM_LEAD_RENT", "0612000023");
        from(campaign, fresh, won, lost);
        move(won, "CRM_QUALIFYING", "CRM_QUALIFIED", "CRM_VISIT_PLANNED", "CRM_CLOSED_WON");
        move(lost, "CRM_CLOSED_LOST");
        String url = "/api/v1/campaigns/" + campaign;

        manager(get(url + "/overview"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps.length()").value(3))
                .andExpect(jsonPath("$.steps[0].status").value("NEW"))
                .andExpect(jsonPath("$.steps[0].leads").value(1))
                .andExpect(jsonPath("$.steps[1].status").value("WON"))
                .andExpect(jsonPath("$.steps[2].status").value("LOST"))
                .andExpect(jsonPath("$.agents.length()").value(1))
                .andExpect(jsonPath("$.agents[0].leads").value(3))
                .andExpect(jsonPath("$.agents[0].qualified").value(1))
                .andExpect(jsonPath("$.agents[0].won").value(1))
                .andExpect(jsonPath("$.latest.length()").value(3))
                .andExpect(jsonPath("$.contacts").value(0))
                .andExpect(jsonPath("$.lastSend").isEmpty());
        // Le détail par agent et la dernière relance sont pour les managers.
        agent(get(url + "/overview"), null)
                .andExpect(jsonPath("$.steps.length()").value(3))
                .andExpect(jsonPath("$.agents.length()").value(0))
                .andExpect(jsonPath("$.latest[0].client").value("Nadia Fassi"));

        agent(get(url + "/leads"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.all").value(3))
                .andExpect(jsonPath("$.qualified").value(1))
                .andExpect(jsonPath("$.won").value(1))
                .andExpect(jsonPath("$.lost").value(1));
        agent(get(url + "/leads").param("filter", "WON"), null)
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.content[0].dossierId").value(won))
                .andExpect(jsonPath("$.page.content[0].qualified").value(true))
                .andExpect(jsonPath("$.page.content[0].caseType").value("CRM_LEAD_BUY"));
        agent(get(url + "/leads").param("filter", "QUALIFIED"), null)
                .andExpect(jsonPath("$.page.content[0].dossierId").value(won));
        agent(get(url + "/leads").param("filter", "LOST"), null)
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.content[0].dossierId").value(lost))
                .andExpect(jsonPath("$.page.content[0].status").value("LOST"));
        agent(get(url + "/leads").param("size", "2").param("page", "1"), null)
                .andExpect(jsonPath("$.page.content.length()").value(1));
        agent(get(url + "/leads").param("filter", "OPEN"), null).andExpect(status().isBadRequest());
    }

    /**
     * Inscriptions à la création. Rôle : {@code managersManage_agentsOnlyEnrol} ; lecture seule :
     * {@code BillingBackendE2ETest} ; pas de module à désactiver ; rejouer la création ouvre une
     * seconde campagne, comme avant.
     */
    @Test
    void aCampaign_enrolsItsFirstContacts_orIsNotCreated() throws Exception {
        long dossier = dossier("CRM_LEAD_BUY", "0612000031");
        move(dossier, "CRM_QUALIFYING", "CRM_QUALIFIED");
        long contact = contactOf(dossier);
        agent(get("/api/v1/campaigns/candidates").param("q", "nadia"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(contact))
                .andExpect(jsonPath("$.content[0].consentConfirmed").value(false));

        // Un contact inconnu, ou celui d'une autre agence : rien n'est créé.
        long elsewhere =
                id(
                        call(
                                post("/api/v1/dossiers"),
                                OTHER,
                                "ADMIN",
                                "{\"leadName\":\"Omar Ailleurs\",\"leadPhone\":\"0612000032\","
                                        + "\"caseType\":\"CRM_LEAD_BUY\"}"));
        for (String code : new String[] {"CRM_QUALIFYING", "CRM_QUALIFIED"}) {
            call(
                            patch("/api/v1/dossiers/" + elsewhere + "/status"),
                            OTHER,
                            "ADMIN",
                            "{\"statusCode\":\"" + code + "\"}")
                    .andExpect(status().isOk());
        }
        long theirs =
                json(call(get("/api/v1/dossiers/" + elsewhere + "/deal"), OTHER, "ADMIN", null))
                        .at("/contact/id")
                        .asLong();
        for (long unknown : new long[] {999_999L, theirs}) {
            manager(
                            post("/api/v1/campaigns"),
                            "{\"name\":\"Sans suite\",\"contactIds\":[%d,%d]}"
                                    .formatted(contact, unknown))
                    .andExpect(status().isNotFound());
        }
        manager(get("/api/v1/campaigns").param("q", "Sans suite"), null)
                .andExpect(jsonPath("$.totalElements").value(0));

        long campaign =
                id(
                        manager(
                                post("/api/v1/campaigns"),
                                "{\"name\":\"Relance d'hiver\",\"contactIds\":[%d,%d]}"
                                        .formatted(contact, contact)));
        String url = "/api/v1/campaigns/" + campaign;
        agent(get(url + "/contacts"), null)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(contact))
                .andExpect(jsonPath("$.content[0].phone").isNotEmpty())
                .andExpect(jsonPath("$.content[0].consentConfirmed").value(false));
        agent(get(url + "/contacts/consents"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.confirmed").value(0));
        agent(get(url + "/overview"), null).andExpect(jsonPath("$.contacts").value(1));
        // Déjà inscrit : on ne le propose plus pour cette campagne.
        agent(
                        get("/api/v1/campaigns/candidates")
                                .param("q", "nadia")
                                .param("campaignId", String.valueOf(campaign)),
                        null)
                .andExpect(jsonPath("$.totalElements").value(0));
        // La modification n'inscrit personne.
        manager(put(url), "{\"name\":\"Relance d'hiver\",\"contactIds\":[999999]}")
                .andExpect(status().isOk());
        agent(get(url + "/contacts"), null).andExpect(jsonPath("$.totalElements").value(1));
    }

    /** Limite du niveau (SF-08) : campagnes en cours ou à venir ; une terminée ne compte pas. */
    @Test
    void theLevel_limitsTheCampaignsStillOpen() throws Exception {
        AgencySubscriptionEntity sub = new AgencySubscriptionEntity();
        sub.setOrgId(LIMITED);
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setPlan(Plan.ESSENTIEL);
        sub.setBillingPeriod(BillingPeriod.MONTHLY);
        sub.setTrialEndsAt(LocalDateTime.now().minusDays(10));
        sub.setPaidUntil(LocalDateTime.now().plusDays(20));
        subscriptions.save(sub);
        String yesterday = "\"" + LocalDate.now().minusDays(1) + "\"";

        long first = id(call(post("/api/v1/campaigns"), LIMITED, "ADMIN", "{\"name\":\"Une\"}"));
        id(call(post("/api/v1/campaigns"), LIMITED, "ADMIN", "{\"name\":\"Deux\"}"));
        long ended =
                id(
                        call(
                                post("/api/v1/campaigns"),
                                LIMITED,
                                "ADMIN",
                                "{\"name\":\"Passée\",\"endsOn\":" + yesterday + "}"));

        call(post("/api/v1/campaigns"), LIMITED, "ADMIN", "{\"name\":\"Trois\"}")
                .andExpect(status().isConflict())
                .andExpect(content().string(containsString("CAMPAIGN_LIMIT")))
                .andExpect(content().string(containsString("Le niveau Essentiel permet 2")))
                .andExpect(content().string(containsString("Passez au niveau Agence")));
        // Rouvrir une campagne terminée compte comme en ouvrir une.
        call(put("/api/v1/campaigns/" + ended), LIMITED, "ADMIN", "{\"name\":\"Passée\"}")
                .andExpect(status().isConflict());
        call(get("/api/v1/campaigns"), LIMITED, "ADMIN", null)
                .andExpect(jsonPath("$.totalElements").value(3));
        call(get("/api/v1/campaigns/" + ended), LIMITED, "ADMIN", null)
                .andExpect(jsonPath("$.state").value("ENDED"));
        call(get("/api/v1/campaigns/summary"), LIMITED, "ADMIN", null)
                .andExpect(jsonPath("$.limit.max").value(2))
                .andExpect(jsonPath("$.limit.open").value(2))
                .andExpect(jsonPath("$.limit.reached").value(true))
                .andExpect(jsonPath("$.limit.message").value(containsString("jusqu'à 20")));

        // Celles qui sont ouvertes se modifient toujours ; en clore une libère une place.
        call(put("/api/v1/campaigns/" + first), LIMITED, "ADMIN", "{\"name\":\"Une, revue\"}")
                .andExpect(status().isOk());
        call(
                        put("/api/v1/campaigns/" + first),
                        LIMITED,
                        "ADMIN",
                        "{\"name\":\"Une\",\"endsOn\":" + yesterday + "}")
                .andExpect(status().isOk());
        id(call(post("/api/v1/campaigns"), LIMITED, "ADMIN", "{\"name\":\"Trois\"}"));
    }

    @Test
    void aCompany_groupsItsContacts_andItsIceIsUnique() throws Exception {
        long company =
                id(
                        agent(
                                post("/api/v1/companies"),
                                "{\"name\":\"SCI Marshan\",\"ice\":\"001 234 567 000 089\"}"));
        agent(post("/api/v1/companies"), "{\"name\":\"Y\",\"ice\":\"123\"}")
                .andExpect(status().isBadRequest());
        agent(post("/api/v1/companies"), "{\"name\":\"Y\",\"ice\":\"001234567000089\"}")
                .andExpect(status().isConflict())
                .andExpect(content().string(containsString("SCI Marshan")));
        agent(
                        put("/api/v1/companies/" + company),
                        "{\"name\":\"SCI"
                                + " Marshan\",\"ice\":\"001234567000089\",\"rcNumber\":\"88\"}")
                .andExpect(status().isOk());

        long dossier = dossier("CRM_LEAD_BUY", "0612000005");
        move(dossier, "CRM_QUALIFYING", "CRM_QUALIFIED");
        String choice = "/api/v1/contacts/" + contactOf(dossier) + "/company";
        agent(put(choice), "{\"companyId\":" + company + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.company.name").value("SCI Marshan"));
        agent(get("/api/v1/companies/" + company), null)
                .andExpect(jsonPath("$.company.rcNumber").value("88"))
                .andExpect(jsonPath("$.contacts[0].displayName").value("Nadia Fassi"));
        agent(put(choice), "{\"companyId\":null}").andExpect(jsonPath("$.company").isEmpty());
    }

    @Test
    void anotherAgency_reachesNothing() throws Exception {
        long campaign = campaign();
        long company = id(agent(post("/api/v1/companies"), "{\"name\":\"SCI\"}"));
        long dossier = dossier("CRM_LEAD_BUY", "0612000006");
        move(dossier, "CRM_QUALIFYING", "CRM_QUALIFIED");
        long contact = contactOf(dossier);
        long theirs = id(call(post("/api/v1/campaigns"), OTHER, "ADMIN", "{\"name\":\"Autre\"}"));
        call(get("/api/v1/campaigns/" + campaign), OTHER, "ADMIN", null)
                .andExpect(status().isNotFound());
        call(put("/api/v1/campaigns/" + campaign), OTHER, "ADMIN", "{\"name\":\"X\"}")
                .andExpect(status().isNotFound());
        for (String part :
                new String[] {
                    "/overview", "/leads", "/contacts", "/contacts/consents", "/messages/sends"
                }) {
            call(get("/api/v1/campaigns/" + campaign + part), OTHER, "ADMIN", null)
                    .andExpect(status().isNotFound());
        }
        call(
                        get("/api/v1/campaigns/candidates")
                                .param("campaignId", String.valueOf(campaign)),
                        OTHER,
                        "ADMIN",
                        null)
                .andExpect(status().isNotFound());
        call(get("/api/v1/campaigns/candidates").param("q", "nadia"), OTHER, "ADMIN", null)
                .andExpect(jsonPath("$.totalElements").value(0));
        call(get("/api/v1/campaigns/summary"), OTHER, "ADMIN", null)
                .andExpect(jsonPath("$.campaigns").value(1));
        call(get("/api/v1/campaigns/channels"), OTHER, "ADMIN", null)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].leads").value(0));
        call(get("/api/v1/companies/" + company), OTHER, "ADMIN", null)
                .andExpect(status().isNotFound());
        call(put("/api/v1/companies/" + company), OTHER, "ADMIN", "{\"name\":\"X\"}")
                .andExpect(status().isNotFound());
        call(put("/api/v1/campaigns/" + theirs + "/contacts/" + contact), OTHER, "ADMIN", null)
                .andExpect(status().isNotFound());
        agent(
                        put("/api/v1/dossiers/" + dossier + "/deal/campaign"),
                        "{\"campaignId\":" + theirs + "}")
                .andExpect(status().isNotFound());
    }
}
