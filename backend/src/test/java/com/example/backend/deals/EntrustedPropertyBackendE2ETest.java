package com.example.backend.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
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
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Bien confié hors d'Atlas : propriétaire anonyme, confidentiel, quotes-parts (ADR 0015). */
@BackendE2ETest
class EntrustedPropertyBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-ENTRUST-A";
    private static final String OTHER = "ORG-ENTRUST-B";
    private static final String AMINE = "amine-entrust";
    private static final String SARA = "sara-entrust";
    private static final String SECRET = "Lalla Zineb Secret";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private DealConversionService conversion;
    @Autowired private AccountRepository accounts;
    @Autowired private EntityManager em;

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private ResultActions call(
            MockHttpServletRequestBuilder b, String org, String sub, String role, String body)
            throws Exception {
        b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
        if (body != null) {
            b.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        ResultActions r = mockMvc.perform(b);
        em.flush();
        em.clear();
        return r;
    }

    private ResultActions amine(MockHttpServletRequestBuilder b, String body) throws Exception {
        return call(b, ORG, AMINE, "AGENT", body);
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private String entrusted() throws Exception {
        TenantContext.setOrgId(ORG);
        Long id =
                data.annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle("Villa Marshan")
                        .withType(AnnonceType.SALE)
                        .withPrice(new BigDecimal("2500000"))
                        .withCity("Tanger")
                        .persist()
                        .getId();
        TenantContext.clear();
        String url = "/api/v1/annonces/" + id + "/entrustment";
        amine(put(url), "{\"origin\":\"VERBAL\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entrusted").value(true))
                .andExpect(jsonPath("$.origin").value("VERBAL"))
                .andExpect(jsonPath("$.owners.length()").value(0));
        return url;
    }

    private static String owner(String name, String share, boolean confidential) {
        return "{\"name\":"
                + (name == null ? "null" : "\"" + name + "\"")
                + ",\"phone\":"
                + (name == null ? "null" : "\"0612345678\"")
                + ",\"share\":"
                + share
                + ",\"confidential\":"
                + confidential
                + "}";
    }

    private long dossierOf(String url) throws Exception {
        return json(amine(get(url), null)).get("dossierId").asLong();
    }

    @Test
    void aVerballyEntrustedProperty_worksWithoutAnyName() throws Exception {
        String url = entrusted();
        long dossierId = dossierOf(url);
        Dossier d = dossiers.findById(dossierId).orElseThrow();
        assertThat(d.getLeadName()).isEqualTo(DealConversionService.UNNAMED_OWNER);
        // Signé sans nom : aucun compte de vendeur, il s'ouvre quand le nom est donné.
        amine(
                        patch("/api/v1/dossiers/" + dossierId + "/status"),
                        "{\"statusCode\":\"CRM_MANDATE_SIGNED\"}")
                .andExpect(status().isOk());
        assertThat(accounts.findByOpportunityIdOrderById(d.getOpportunityId())).isEmpty();
        amine(post(url + "/owners"), owner("Omar Tazi", "60", false)).andExpect(status().isOk());
        assertThat(accounts.findByOpportunityIdOrderById(d.getOpportunityId())).hasSize(1);
        assertThat(dossiers.findById(dossierId).orElseThrow().getLeadName()).isEqualTo("Omar Tazi");
    }

    @Test
    void sharesNeverExceedAHundredPercent_andPastOwnersLeaveRoom() throws Exception {
        String url = entrusted();
        amine(post(url + "/owners"), owner("Omar Tazi", "60", false)).andExpect(status().isOk());
        amine(post(url + "/owners"), owner(null, "50", false)).andExpect(status().isConflict());
        JsonNode view =
                json(
                        amine(post(url + "/owners"), owner(null, "40", false))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.owners.length()").value(2)));
        long first = view.at("/owners/0/id").asLong();
        amine(delete(url + "/owners/" + first), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owners.length()").value(1));
        assertThat(dossiers.findById(view.get("dossierId").asLong()).orElseThrow().getLeadName())
                .isEqualTo(DealConversionService.UNNAMED_OWNER);
        amine(post(url + "/owners"), owner("Hind Alaoui", "60", false)).andExpect(status().isOk());
    }

    @Test
    void aConfidentialName_isSeenOnlyByItsAuthorAndManagers() throws Exception {
        String url = entrusted();
        JsonNode mine =
                json(
                        amine(post(url + "/owners"), owner(SECRET, "100", true))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.owners[0].name").value(SECRET)));
        long contact = mine.at("/owners/0/contactId").asLong();
        long dossierId = mine.get("dossierId").asLong();
        long ownerId = mine.at("/owners/0/id").asLong();
        amine(
                        patch("/api/v1/dossiers/" + dossierId + "/status"),
                        "{\"statusCode\":\"CRM_MANDATE_SIGNED\"}")
                .andExpect(status().isOk());

        call(get(url), ORG, "chef", "MANAGER", null)
                .andExpect(jsonPath("$.owners[0].name").value(SECRET));
        call(get("/api/v1/contacts/" + contact), ORG, SARA, "AGENT", null)
                .andExpect(status().isNotFound());
        call(get("/api/v1/contacts").param("q", "zineb"), ORG, SARA, "AGENT", null)
                .andExpect(jsonPath("$.totalElements").value(0));
        call(delete(url + "/owners/" + ownerId), ORG, SARA, "AGENT", null)
                .andExpect(status().isForbidden());
        for (String path :
                new String[] {
                    url,
                    "/api/v1/customers",
                    "/api/v1/contacts",
                    "/api/v1/dossiers/" + dossierId,
                    "/api/v1/dossiers/" + dossierId + "/deal"
                }) {
            call(get(path), ORG, SARA, "AGENT", null)
                    .andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("Zineb"))))
                    .andExpect(content().string(not(containsString("0612345678"))));
        }
        // Même pour l'administrateur, le dossier ne porte pas le nom : exports et API le lisent.
        call(get("/api/v1/dossiers/" + dossierId), ORG, "chef", "ADMIN", null)
                .andExpect(content().string(not(containsString("Zineb"))));
        amine(
                        post("/api/v1/dossiers/" + dossierId + "/client-space/invitations"),
                        "{\"channel\":\"LINK\"}")
                .andExpect(status().isConflict());

        // Levée par celui qui l'a saisi, elle ne se remet pas : le nom est déjà connu.
        amine(patch("/api/v1/contacts/" + contact), "{\"confidential\":false}")
                .andExpect(status().isOk());
        call(get("/api/v1/customers"), ORG, SARA, "AGENT", null)
                .andExpect(content().string(containsString(SECRET)));
        amine(patch("/api/v1/contacts/" + contact), "{\"confidential\":true}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void anotherAgency_seesAndChangesNothing() throws Exception {
        String url = entrusted();
        call(get(url), OTHER, "x", "ADMIN", null).andExpect(status().isNotFound());
        call(put(url), OTHER, "x", "ADMIN", "{\"origin\":\"PAPER\"}")
                .andExpect(status().isNotFound());
        call(post(url + "/owners"), OTHER, "x", "ADMIN", owner("X", "10", false))
                .andExpect(status().isNotFound());
        amine(put(url), "{\"origin\":\"ATLAS\"}").andExpect(status().isBadRequest());
    }
}
