package com.example.backend.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Accueil du portail : les chiffres affichés viennent de la base (annonces publiées, agences
 * vérifiées, annonces par ville), sans connexion. Avant, ils étaient écrits en dur.
 */
@BackendE2ETest
class PortalOverviewBackendE2ETest extends BaseBackendE2ETest {

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    private JsonNode overview() throws Exception {
        entityManager.flush();
        entityManager.clear();
        return objectMapper.readTree(
                mockMvc.perform(get("/api/v1/portal/overview"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    private static long city(JsonNode o, String name) {
        for (JsonNode c : o.get("cities")) {
            if (name.equals(c.get("name").asText())) {
                return c.get("count").asLong();
            }
        }
        return 0;
    }

    private void annonce(String org, String city, AnnonceStatus status) {
        data.annonceBuilder()
                .withOrgId(org)
                .withTitle("Bien " + city)
                .withCity(city)
                .withStatus(status)
                .persist();
    }

    @Test
    void theHomeFiguresAreCountedFromPublishedListingsOnly() throws Exception {
        JsonNode before = overview();

        annonce("ORG-OVERVIEW-A", "Ifrane-Test", AnnonceStatus.PUBLISHED);
        annonce("ORG-OVERVIEW-B", "Ifrane-Test", AnnonceStatus.PUBLISHED);
        annonce("ORG-OVERVIEW-A", "Ifrane-Test", AnnonceStatus.DRAFT);
        annonce("ORG-OVERVIEW-A", "Azrou-Test", AnnonceStatus.ARCHIVED);
        jdbc.update(
                "INSERT INTO organization (org_id, display_name, org_type, verified, created_at, updated_at)"
                        + " VALUES ('ORG-OVERVIEW-V', 'Agence vérifiée', 'AGENCY', true,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        jdbc.update(
                "INSERT INTO organization (org_id, display_name, org_type, verified, created_at, updated_at)"
                        + " VALUES ('ORG-OVERVIEW-N', 'Agence non vérifiée', 'AGENCY', false,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");

        JsonNode after = overview();
        assertThat(after.get("listings").asLong() - before.get("listings").asLong()).isEqualTo(2);
        assertThat(after.get("verifiedAgencies").asLong() - before.get("verifiedAgencies").asLong())
                .isEqualTo(1);
        assertThat(city(after, "Ifrane-Test") - city(before, "Ifrane-Test")).isEqualTo(2);
        assertThat(city(after, "Azrou-Test")).isZero();
        assertThat(after.get("cities").size()).isLessThanOrEqualTo(8);
    }
}
