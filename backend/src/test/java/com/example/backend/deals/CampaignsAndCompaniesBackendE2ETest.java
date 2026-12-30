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
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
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

    @Autowired private EntityManager em;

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
                            "{\"statusCode\":\"" + code + "\"}")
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
