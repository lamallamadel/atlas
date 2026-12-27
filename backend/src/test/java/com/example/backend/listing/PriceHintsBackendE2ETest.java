package com.example.backend.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Un prix ne change qu'avec l'accord de l'agent ; la nuit ne fait que suggérer. */
@BackendE2ETest
class PriceHintsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "org-prix";
    private static final String OTHER = "org-prix-autre";

    @Autowired private PriceHints hints;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private AnnonceRepository annonces;
    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager em;

    private void fresh() {
        em.flush();
        em.clear();
    }

    private Annonce listing(int requests, int ageDays) {
        Annonce a =
                data.annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle("Bien demandé")
                        .withPrice(new BigDecimal("100000"))
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .persist();
        for (int i = 0; i < requests; i++) {
            data.dossierBuilder()
                    .withOrgId(ORG)
                    .withAnnonceId(a.getId())
                    .withLeadName("Client " + i)
                    .persist();
        }
        fresh();
        jdbc.update(
                "UPDATE annonce SET created_at = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusDays(ageDays)),
                a.getId());
        hints.refresh();
        fresh();
        return a;
    }

    private ResultActions as(String org, String role, MockHttpServletRequestBuilder request)
            throws Exception {
        ResultActions r =
                mockMvc.perform(
                        request.header(TENANT_HEADER, org)
                                .with(asUser(org, "u-" + role.toLowerCase(), role))
                                .contentType(MediaType.APPLICATION_JSON));
        fresh();
        return r;
    }

    private ResultActions answer(String org, String role, Annonce a, String price)
            throws Exception {
        return as(
                org,
                role,
                post("/api/v1/annonces/" + a.getId() + "/price-hint")
                        .content("{\"price\":" + price + "}"));
    }

    private ResultActions activity(Annonce a) throws Exception {
        return as(ORG, "AGENT", get("/api/v1/annonces/" + a.getId() + "/activity"))
                .andExpect(status().isOk());
    }

    private void assertPrice(Annonce a, String price) {
        assertThat(annonces.findById(a.getId()).orElseThrow().getPrice())
                .isEqualByComparingTo(price);
    }

    @Test
    void aListingInDemandGetsASuggestionAndKeepsItsPrice() throws Exception {
        Annonce a = listing(6, 5);

        assertPrice(a, "100000");
        activity(a)
                .andExpect(jsonPath("$.priceHint.direction").value("UP"))
                .andExpect(jsonPath("$.priceHint.suggested").value(102000));

        // Un autre prix que celui affiché : refusé, rien ne bouge.
        answer(ORG, "AGENT", a, "150000").andExpect(status().isConflict());
        assertPrice(a, "100000");

        answer(ORG, "AGENT", a, "102000").andExpect(status().isNoContent());
        assertPrice(a, "102000");
        activity(a).andExpect(jsonPath("$.priceHint").doesNotExist());

        // La nuit suivante ne repropose rien, et une seconde réponse est refusée.
        hints.refresh();
        fresh();
        activity(a).andExpect(jsonPath("$.priceHint").doesNotExist());
        answer(ORG, "AGENT", a, "104040").andExpect(status().isConflict());
        assertPrice(a, "102000");
    }

    /** Le prix changé par un collègue, après la lecture de l'annonce, n'est pas écrasé. */
    @Test
    void aPriceChangedMeanwhileIsKept() throws Exception {
        Annonce a = listing(6, 5);
        annonces.findById(a.getId()).orElseThrow(); // ancien prix en mémoire
        jdbc.update("UPDATE annonce SET price = 120000 WHERE id = ?", a.getId());

        answer(ORG, "AGENT", a, "102000").andExpect(status().isConflict());
        assertPrice(a, "120000");
    }

    @Test
    void anIgnoredSuggestionLeavesThePriceAndDisappears() throws Exception {
        Annonce a = listing(6, 5);
        answer(ORG, "AGENT", a, "null").andExpect(status().isNoContent());
        assertPrice(a, "100000");
        activity(a).andExpect(jsonPath("$.priceHint").doesNotExist());
    }

    @Test
    void anOldListingWithoutRequestsIsAdvisedARecentOneIsNot() throws Exception {
        Annonce old = listing(0, 45);
        activity(old)
                .andExpect(jsonPath("$.priceHint.direction").value("DOWN"))
                .andExpect(jsonPath("$.priceHint.suggested").doesNotExist());
        answer(ORG, "AGENT", old, "90000").andExpect(status().isConflict());
        assertPrice(old, "100000");

        activity(listing(0, 5)).andExpect(jsonPath("$.priceHint").doesNotExist());
    }

    @Test
    void onlyTheAgencyOfTheListingAnswers() throws Exception {
        Annonce a = listing(6, 5);
        answer(OTHER, "ADMIN", a, "102000").andExpect(status().isNotFound());
        answer(ORG, "ACCOUNTANT", a, "102000").andExpect(status().isForbidden());
        agencies.readOnly(ORG);
        answer(ORG, "AGENT", a, "102000").andExpect(status().isPaymentRequired());
        assertPrice(a, "100000");
    }
}
