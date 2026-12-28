package com.example.backend.adoption;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Vague 3 du plan « 5 CRM », action 15 : avis de l'agence après 30 jours ({@code
 * /api/v1/agency-feedback}) et mesures d'usage pour la plateforme ({@code /api/v1/admin/adoption}).
 * L'avis appartient à l'agence de l'appelant : il n'y a pas d'id dans l'URL, donc pas de cas «
 * autre agence » en 404 ; une agence ne voit jamais l'avis d'une autre. Pas de module ; « mes
 * dossiers » sans objet.
 */
@BackendE2ETest
class AgencyFeedbackBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-AVIS-A";
    private static final String B = "ORG-AVIS-B";
    private static final String PLATFORM = "ORG-AVIS-PLATFORM";

    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @PersistenceContext private EntityManager entityManager;

    /** Écrit en base ce que la requête a fait, puis relit tout depuis la base. */
    private void sync() {
        entityManager.flush();
        entityManager.clear();
    }

    private void agencyAged(String org, int days) {
        agencies.active(org);
        jdbc.update(
                "UPDATE organization SET created_at = ? WHERE org_id = ?",
                LocalDateTime.now().minusDays(days),
                org);
        sync();
    }

    private ResultActions prompt(String org, String role) throws Exception {
        return mockMvc.perform(
                get("/api/v1/agency-feedback")
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, role.toLowerCase() + "-" + org, role)));
    }

    private ResultActions submit(String org, String role, String body) throws Exception {
        return mockMvc.perform(
                post("/api/v1/agency-feedback")
                        .header(TENANT_HEADER, org)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(asUser(org, role.toLowerCase() + "-" + org, role)));
    }

    private ResultActions dismiss(String org) throws Exception {
        return mockMvc.perform(
                post("/api/v1/agency-feedback/dismiss")
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, "admin-" + org, "ADMIN")));
    }

    private Map<String, Object> row(String org) {
        sync();
        return jdbc.queryForMap("SELECT * FROM agency_feedback WHERE org_id = ?", org);
    }

    private int rows(String org) {
        sync();
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM agency_feedback WHERE org_id = ?", Integer.class, org);
    }

    @Test
    void notAskedBefore30Days_askedAfter() throws Exception {
        agencyAged(A, 10);
        prompt(A, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.due").value(false))
                .andExpect(jsonPath("$.review").doesNotExist());
        agencyAged(A, 31);
        prompt(A, "ADMIN")
                .andExpect(jsonPath("$.due").value(true))
                .andExpect(jsonPath("$.consentText").value(AgencyFeedbackService.CONSENT_TEXT));
    }

    @Test
    void submit_withConsent_keepsTheAcceptedTextAndTime_thenStopsAsking() throws Exception {
        agencyAged(A, 40);
        submit(
                        A,
                        "ADMIN",
                        "{\"rating\":5,\"comment\":\"  Très utile  \",\"publicationConsent\":true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.comment").value("Très utile"))
                .andExpect(jsonPath("$.publicationConsent").value(true));
        Map<String, Object> r = row(A);
        assertThat(r.get("CONSENT_TEXT") != null ? r.get("CONSENT_TEXT") : r.get("consent_text"))
                .isEqualTo(AgencyFeedbackService.CONSENT_TEXT);
        assertThat(r.get("CONSENT_AT") != null ? r.get("CONSENT_AT") : r.get("consent_at"))
                .isNotNull();
        assertThat(r.get("USER_ID") != null ? r.get("USER_ID") : r.get("user_id"))
                .isEqualTo("admin-" + A);
        prompt(A, "ADMIN")
                .andExpect(jsonPath("$.due").value(false))
                .andExpect(jsonPath("$.review.rating").value(5));
    }

    @Test
    void submit_withoutConsent_storesNoConsent_andResubmitReplacesTheSameRow() throws Exception {
        agencyAged(A, 40);
        submit(A, "ADMIN", "{\"rating\":3}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publicationConsent").value(false));
        submit(A, "ADMIN", "{\"rating\":4,\"publicationConsent\":false}")
                .andExpect(status().isOk());
        assertThat(rows(A)).isEqualTo(1);
        Map<String, Object> r = row(A);
        Object consentText =
                r.containsKey("CONSENT_TEXT") ? r.get("CONSENT_TEXT") : r.get("consent_text");
        assertThat(consentText).isNull();
        Object rating = r.containsKey("RATING") ? r.get("RATING") : r.get("rating");
        assertThat(((Number) rating).intValue()).isEqualTo(4);
    }

    @Test
    void invalidReview_isRefused_andNothingIsWritten() throws Exception {
        agencyAged(A, 40);
        submit(A, "ADMIN", "{\"rating\":0}").andExpect(status().isBadRequest());
        submit(A, "ADMIN", "{\"rating\":6}").andExpect(status().isBadRequest());
        submit(A, "ADMIN", "{}").andExpect(status().isBadRequest());
        submit(A, "ADMIN", "{\"rating\":4,\"comment\":\"" + "x".repeat(1001) + "\"}")
                .andExpect(status().isBadRequest());
        assertThat(rows(A)).isZero();
    }

    @Test
    void onlyTheAgencyAdmin_answers() throws Exception {
        agencyAged(A, 40);
        prompt(A, "MANAGER").andExpect(status().isForbidden());
        submit(A, "MANAGER", "{\"rating\":5}").andExpect(status().isForbidden());
        submit(A, "PRO", "{\"rating\":5}").andExpect(status().isForbidden());
        assertThat(rows(A)).isZero();
    }

    @Test
    void readOnlyAgency_isNotAsked_andCannotWrite() throws Exception {
        agencies.readOnly(A);
        jdbc.update(
                "UPDATE organization SET created_at = ? WHERE org_id = ?",
                LocalDateTime.now().minusDays(60),
                A);
        sync();
        prompt(A, "ADMIN").andExpect(jsonPath("$.due").value(false));
        submit(A, "ADMIN", "{\"rating\":5}").andExpect(status().isPaymentRequired());
        dismiss(A).andExpect(status().isPaymentRequired());
        assertThat(rows(A)).isZero();
    }

    @Test
    void dismiss_asksAgainIn30Days_andNeverOverwritesAnAnswer() throws Exception {
        agencyAged(A, 40);
        dismiss(A).andExpect(status().isOk()).andExpect(jsonPath("$.due").value(false));
        sync();
        prompt(A, "ADMIN").andExpect(jsonPath("$.due").value(false));
        jdbc.update(
                "UPDATE agency_feedback SET dismissed_until = ? WHERE org_id = ?",
                LocalDateTime.now().minusMinutes(1),
                A);
        sync();
        prompt(A, "ADMIN").andExpect(jsonPath("$.due").value(true));

        submit(A, "ADMIN", "{\"rating\":4}").andExpect(status().isOk());
        dismiss(A).andExpect(jsonPath("$.review.status").value("ANSWERED"));
        assertThat(rows(A)).isEqualTo(1);
    }

    @Test
    void anotherAgency_neverSeesTheReview() throws Exception {
        agencyAged(A, 40);
        agencyAged(B, 40);
        submit(A, "ADMIN", "{\"rating\":2,\"comment\":\"Privé\"}").andExpect(status().isOk());
        prompt(B, "ADMIN")
                .andExpect(jsonPath("$.due").value(true))
                .andExpect(jsonPath("$.review").doesNotExist());
    }

    @Test
    void platform_seesUsageAndReviews_agenciesDoNot() throws Exception {
        agencyAged(A, 40);
        testDataBuilder.dossierBuilder().withOrgId(A).persist();
        testDataBuilder.dossierBuilder().withOrgId(A).persist();
        submit(A, "ADMIN", "{\"rating\":5,\"publicationConsent\":true}").andExpect(status().isOk());

        mockMvc.perform(
                        get("/api/v1/admin/adoption/usage")
                                .header(TENANT_HEADER, PLATFORM)
                                .with(asUser(PLATFORM, "platform", "SUPER_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.orgId == '" + A + "')].dossiers").value(2))
                .andExpect(jsonPath("$[?(@.orgId == '" + A + "')].dossiersLast30Days").value(2))
                // Annuaire absent ici : on ne sait pas, ce n'est pas zéro.
                .andExpect(
                        jsonPath("$[?(@.orgId == '" + A + "')].members")
                                .value(org.hamcrest.Matchers.contains((Object) null)));
        mockMvc.perform(
                        get("/api/v1/admin/adoption/reviews")
                                .header(TENANT_HEADER, PLATFORM)
                                .with(asUser(PLATFORM, "platform", "SUPER_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.orgId == '" + A + "')].rating").value(5))
                .andExpect(jsonPath("$[?(@.orgId == '" + A + "')].publicationConsent").value(true));

        mockMvc.perform(
                        get("/api/v1/admin/adoption/usage")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin-" + A, "ADMIN")))
                .andExpect(status().isForbidden());
    }
}
