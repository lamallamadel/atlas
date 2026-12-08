package com.example.backend.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Dossier;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : mode du score de conversion par agence ({@code PUT
 * /api/v1/learning/conversion-score/mode}) et anciennes routes {@code /api/ml/**}.
 *
 * <p>Les routes {@code /api/ml/**} exigent des autorités {@code SCOPE_*} que l'application ne
 * délivre pas (seulement des {@code ROLE_*}) et aucun écran ne les appelle : elles sont fermées à
 * tous. Ce test fige cet état tant qu'il n'est pas décidé de les rouvrir (avec quels rôles, et sans
 * contourner la garde de qualité du modèle, ADR 0006) ou de les retirer.
 */
@BackendE2ETest
class ConversionModelRoutesBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-CONVMODE-A";
    private static final String B = "ORG-CONVMODE-B";
    private static final String MODE = "/api/v1/learning/conversion-score/mode";
    private static final String REPORT = "/api/v1/learning/conversion-score/report";

    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    @Test
    void theManagerChoosesTheModeOfItsOwnAgency() throws Exception {
        send(as(put(MODE), A, "MANAGER"), Map.of("mode", "ON"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("ON"));
        send(as(put(MODE), B, "ADMIN"), Map.of("mode", "OFF"))
                .andExpect(jsonPath("$.mode").value("OFF"));

        mockMvc.perform(as(get(REPORT), A, "ADMIN")).andExpect(jsonPath("$.mode").value("ON"));
        mockMvc.perform(as(get(REPORT), B, "ADMIN")).andExpect(jsonPath("$.mode").value("OFF"));
    }

    @Test
    void anAgentOrAnInvalidModeChangesNothing() throws Exception {
        send(as(put(MODE), A, "ADMIN"), Map.of("mode", "ON")).andExpect(status().isOk());

        send(as(put(MODE), A, "AGENT"), Map.of("mode", "OFF")).andExpect(status().isForbidden());
        send(as(put(MODE), A, "ADMIN"), Map.of("mode", "PEUT-ETRE"))
                .andExpect(status().isBadRequest());
        send(as(put(MODE), A, "ADMIN"), Map.of()).andExpect(status().isBadRequest());

        mockMvc.perform(as(get(REPORT), A, "ADMIN")).andExpect(jsonPath("$.mode").value("ON"));
    }

    @Test
    void aReadOnlyAgencyOrTheModuleOffKeepsItsMode() throws Exception {
        agencies.readOnly(A);
        send(as(put(MODE), A, "ADMIN"), Map.of("mode", "ON"))
                .andExpect(status().isPaymentRequired());

        agencies.active(A);
        agencies.moduleOff(A, Feature.MODULE_CONVERSION_SCORE);
        try {
            send(as(put(MODE), A, "ADMIN"), Map.of("mode", "ON")).andExpect(status().isForbidden());
        } finally {
            agencies.moduleOn(A, Feature.MODULE_CONVERSION_SCORE);
        }
        mockMvc.perform(as(get(REPORT), A, "ADMIN")).andExpect(jsonPath("$.mode").value("SHADOW"));
    }

    @Test
    void theOldMlRoutesAreClosedToEveryRoleAndWriteNothing() throws Exception {
        Dossier dossier = data.dossierBuilder().withOrgId(A).withLeadName("Score").persist();
        long id = dossier.getId();
        int predictionsBefore = count("ml_prediction");
        int experimentsBefore = count("ab_test_experiment");

        List<String> routes =
                List.of(
                        "/api/ml/predict/" + id,
                        "/api/ml/predict/" + id + "/outcome?outcome=1",
                        "/api/ml/model/train",
                        "/api/ml/model/rollback/v1",
                        "/api/ml/ab-test",
                        "/api/ml/ab-test/1/stop");
        for (String role : List.of("AGENT", "MANAGER", "ADMIN", "SUPER_ADMIN")) {
            for (String route : routes) {
                send(
                                as(post(route), A, role),
                                Map.of(
                                        "experiment_name", "x",
                                        "control_method", "rules",
                                        "treatment_method", "ml"))
                        .andExpect(status().isForbidden());
            }
        }
        assertThat(count("ml_prediction")).isEqualTo(predictionsBefore);
        assertThat(count("ab_test_experiment")).isEqualTo(experimentsBefore);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
