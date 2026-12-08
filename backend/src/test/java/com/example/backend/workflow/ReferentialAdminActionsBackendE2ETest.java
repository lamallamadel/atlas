package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.repository.ReferentialRepository;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : référentiels de l'agence ({@code /api/workflow-admin/referentials} : types de dossier,
 * statuts, sources, motifs de perte et de gain). L'écran est réservé à l'administrateur ; les
 * listes restent lisibles par les membres (motifs de perte, sources). Pas de module.
 */
@BackendE2ETest
class ReferentialAdminActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-REF-A";
    private static final String B = "ORG-REF-B";
    private static final String BASE = "/api/workflow-admin/referentials";

    @Autowired private AgencyStates agencies;
    @Autowired private ReferentialRepository referentials;
    @PersistenceContext private EntityManager entityManager;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode read(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private static Map<String, Object> lossReason(String code) {
        return Map.of("category", "LOSS_REASON", "code", code, "label", "Motif " + code);
    }

    private Long create(String org, String code) throws Exception {
        return read(send(as(post(BASE), org, "ADMIN"), lossReason(code))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private void clearSession() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void adminCreatesUpdatesAndDeletesAnItemWithItsHistory() throws Exception {
        Long id = create(A, "BUDGET_DEPASSE");

        send(
                        as(put(BASE + "/" + id), A, "ADMIN"),
                        Map.of(
                                "label",
                                "Budget dépassé",
                                "isActive",
                                false,
                                "changeReason",
                                "doublon"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("Budget dépassé"));
        mockMvc.perform(as(get(BASE + "/" + id + "/versions"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(
                        as(
                                get(BASE)
                                        .param("category", "LOSS_REASON")
                                        .param("activeOnly", "true"),
                                A,
                                "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'BUDGET_DEPASSE')]").isEmpty());

        mockMvc.perform(as(delete(BASE + "/" + id).param("reason", "inutile"), A, "ADMIN"))
                .andExpect(status().isNoContent());
        clearSession();
        assertThat(referentials.findById(id)).isEmpty();
    }

    @Test
    void membersReadTheListsButOnlyTheAdminChangesThem() throws Exception {
        Long id = create(A, "TROP_LOIN");

        mockMvc.perform(as(get(BASE).param("category", "LOSS_REASON"), A, "AGENT"))
                .andExpect(status().isOk());
        for (String role : List.of("AGENT", "MANAGER")) {
            send(as(post(BASE), A, role), lossReason("PAR_" + role))
                    .andExpect(status().isForbidden());
            send(as(put(BASE + "/" + id), A, role), Map.of("label", "Changé"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(as(delete(BASE + "/" + id), A, role)).andExpect(status().isForbidden());
            mockMvc.perform(as(post(BASE + "/seed"), A, role)).andExpect(status().isForbidden());
            send(
                            as(post(BASE + "/import"), A, role),
                            Map.of("templateName", "x", "items", List.of(lossReason("IMPORT"))))
                    .andExpect(status().isForbidden());
        }
        clearSession();
        assertThat(referentials.findById(id))
                .get()
                .extracting("label")
                .isEqualTo("Motif TROP_LOIN");
    }

    @Test
    void invalidOrDuplicateItemsAreRefused() throws Exception {
        create(A, "DEJA_LA");

        send(as(post(BASE), A, "ADMIN"), Map.of("category", "LOSS_REASON", "label", "Sans code"))
                .andExpect(status().isBadRequest());
        send(as(post(BASE), A, "ADMIN"), lossReason("DEJA_LA")).andExpect(status().isConflict());
        // Le même code dans une autre agence est permis (référentiels par agence).
        create(B, "DEJA_LA");
    }

    @Test
    void anotherAgencyNeitherReadsNorChangesTheItems() throws Exception {
        Long id = create(A, "PRIVE_A");
        clearSession();

        mockMvc.perform(as(get(BASE + "/" + id), B, "ADMIN")).andExpect(status().isNotFound());
        send(as(put(BASE + "/" + id), B, "ADMIN"), Map.of("label", "Pris par B"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(delete(BASE + "/" + id), B, "ADMIN")).andExpect(status().isNotFound());
        clearSession();
        assertThat(referentials.findById(id)).get().extracting("label").isEqualTo("Motif PRIVE_A");
    }

    @Test
    void seedingTwiceAddsNothingAndAtlasItemsStayUnchanged() throws Exception {
        mockMvc.perform(as(post(BASE + "/seed"), A, "ADMIN")).andExpect(status().isOk());
        clearSession();
        long count = referentials.count();
        mockMvc.perform(as(post(BASE + "/seed"), A, "ADMIN")).andExpect(status().isOk());
        clearSession();
        assertThat(referentials.count()).isEqualTo(count);

        Long system =
                referentials.findByCategoryOrderByDisplayOrderAsc("CASE_TYPE").stream()
                        .filter(r -> A.equals(r.getOrgId()) && Boolean.TRUE.equals(r.getIsSystem()))
                        .findFirst()
                        .orElseThrow()
                        .getId();
        send(as(put(BASE + "/" + system), A, "ADMIN"), Map.of("label", "Renommé"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(delete(BASE + "/" + system), A, "ADMIN"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void importAddsNewItemsOnceAndRefusesAnIncompleteTemplate() throws Exception {
        Map<String, Object> template =
                Map.of(
                        "templateName",
                        "Motifs",
                        "items",
                        List.of(lossReason("IMPORT_1"), lossReason("IMPORT_2")));
        send(as(post(BASE + "/import"), A, "ADMIN"), template)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(2));
        send(as(post(BASE + "/import"), A, "ADMIN"), template)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importedCount").value(0));

        send(as(post(BASE + "/import"), A, "ADMIN"), Map.of("templateName", "Vide"))
                .andExpect(status().isBadRequest());
        send(
                        as(post(BASE + "/import"), A, "ADMIN"),
                        Map.of(
                                "templateName",
                                "Sans code",
                                "items",
                                List.of(Map.of("category", "LOSS_REASON", "label", "?"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aReadOnlyAgencyChangesNothing() throws Exception {
        Long id = create(A, "AVANT_LECTURE");
        agencies.readOnly(A);

        send(as(post(BASE), A, "ADMIN"), lossReason("APRES"))
                .andExpect(status().isPaymentRequired());
        send(as(put(BASE + "/" + id), A, "ADMIN"), Map.of("label", "Changé"))
                .andExpect(status().isPaymentRequired());
        mockMvc.perform(as(delete(BASE + "/" + id), A, "ADMIN"))
                .andExpect(status().isPaymentRequired());
    }
}
