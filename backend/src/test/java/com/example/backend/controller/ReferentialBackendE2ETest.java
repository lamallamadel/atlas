package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ReferentialEntity;
import com.example.backend.repository.ReferentialRepository;
import com.example.backend.support.AgencyStates;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Fiche d'action (lot T2) : référentiels de l'agence ({@code /api/referentials} : raisons de perte,
 * sources…). Lecture pour tous les membres, écriture par l'administrateur ; les éléments fournis
 * par Atlas ne se modifient pas. Pas de module, pas de lien à un dossier.
 */
@BackendE2ETest
class ReferentialBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "REF-A";
    private static final String OTHER = "REF-B";
    private static final String ITEM =
            "{\"category\":\"LOSS_REASON\",\"code\":\"BUDGET_BANQUE\",\"label\":\"Crédit refusé\"}";

    @Autowired private ReferentialRepository referentials;
    @Autowired private AgencyStates agencies;
    @PersistenceContext private EntityManager entityManager;

    private ResultActions as(MockHttpServletRequestBuilder b, String org, String role)
            throws Exception {
        return mockMvc.perform(
                b.header("X-Org-Id", org)
                        .with(asUser(org, "ref-" + role.toLowerCase(), role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private long create() throws Exception {
        String body =
                as(post("/api/referentials").content(ITEM), ORG, "ADMIN")
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    @Test
    void adminMaintainsTheList_membersReadIt() throws Exception {
        long id = create();
        as(get("/api/referentials/" + id), ORG, "AGENT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("Crédit refusé"));
        as(
                        put("/api/referentials/" + id)
                                .content(ITEM.replace("Crédit refusé", "Prêt refusé")),
                        ORG,
                        "ADMIN")
                .andExpect(status().isOk());
        entityManager.flush();
        entityManager.clear();
        assertThat(referentials.findById(id).orElseThrow().getLabel()).isEqualTo("Prêt refusé");
        as(delete("/api/referentials/" + id), ORG, "ADMIN").andExpect(status().isNoContent());
    }

    @Test
    void agentsAndManagersDoNotChangeIt() throws Exception {
        long id = create();
        for (String role : new String[] {"AGENT", "MANAGER"}) {
            as(
                            post("/api/referentials")
                                    .content(ITEM.replace("BUDGET_BANQUE", "X_" + role)),
                            ORG,
                            role)
                    .andExpect(status().isForbidden());
            as(put("/api/referentials/" + id).content(ITEM), ORG, role)
                    .andExpect(status().isForbidden());
            as(delete("/api/referentials/" + id), ORG, role).andExpect(status().isForbidden());
        }
        assertThat(referentials.findById(id)).isPresent();
    }

    @Test
    void invalidItemIsRefused() throws Exception {
        long before = referentials.count();
        as(post("/api/referentials").content("{\"category\":\"LOSS_REASON\"}"), ORG, "ADMIN")
                .andExpect(status().isBadRequest());
        assertThat(referentials.count()).isEqualTo(before);
    }

    @Test
    void atlasItemsAreNotEditable() throws Exception {
        long id = create();
        ReferentialEntity item = referentials.findById(id).orElseThrow();
        item.setIsSystem(true);
        referentials.saveAndFlush(item);
        as(
                        put("/api/referentials/" + id)
                                .content(ITEM.replace("Crédit refusé", "Autre")),
                        ORG,
                        "ADMIN")
                .andExpect(status().isBadRequest());
        as(delete("/api/referentials/" + id), ORG, "ADMIN").andExpect(status().isBadRequest());
        assertThat(referentials.findById(id)).isPresent();
    }

    @Test
    void anotherAgencyNeitherSeesNorChangesIt() throws Exception {
        long id = create();
        entityManager.flush();
        entityManager.clear();
        as(get("/api/referentials/" + id), OTHER, "ADMIN").andExpect(status().isNotFound());
        as(put("/api/referentials/" + id).content(ITEM), OTHER, "ADMIN")
                .andExpect(status().isNotFound());
        as(delete("/api/referentials/" + id), OTHER, "ADMIN").andExpect(status().isNotFound());
        assertThat(referentials.findById(id)).isPresent();
    }

    @Test
    void readOnlyAgencyCannotChangeIt() throws Exception {
        long id = create();
        agencies.readOnly(ORG);
        as(delete("/api/referentials/" + id), ORG, "ADMIN").andExpect(status().isPaymentRequired());
    }
}
