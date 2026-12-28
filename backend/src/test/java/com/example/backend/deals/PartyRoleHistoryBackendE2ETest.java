package com.example.backend.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Le contact garde les informations, la partie prenante l'historique de son rôle (ADR 0015). */
@BackendE2ETest
class PartyRoleHistoryBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-ROLES-A";
    private static final String URL = "/api/v1/parties-prenantes";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    @Test
    void onePersonInTwoDossiers_hasOneSheet_andKeepsItsPastRoles() throws Exception {
        long first = dossier("Nadia Alami");
        long second = dossier("Omar Tazi");
        long party = id(add(first, "NOTARY", Map.of("name", "Me Berrada", "phone", "0699000001")));
        long contact = contactOf(party);

        long again = id(add(second, "NOTARY", Map.of("contactId", contact)));
        assertThat(contactOf(again)).isEqualTo(contact);

        // Corriger la fiche corrige tous ses dossiers.
        call(
                        put(URL + "/" + party)
                                .content(
                                        json(
                                                Map.of(
                                                        "role",
                                                        "ATTORNEY",
                                                        "name",
                                                        "Me Berrada",
                                                        "phone",
                                                        "0699000002"))),
                        "ADMIN")
                .andExpect(status().isOk());
        sync();
        call(get(URL + "/" + again), "ADMIN")
                .andExpect(jsonPath("$.phone").value("+212699000002"))
                .andExpect(jsonPath("$.role").value("NOTARY"));

        call(delete(URL + "/" + party), "ADMIN").andExpect(status().isNoContent());
        sync();
        call(get(URL).param("dossierId", "" + first), "ADMIN")
                .andExpect(jsonPath("$.length()").value(0));
        call(get("/api/v1/contacts/" + contact), "ADMIN")
                .andExpect(jsonPath("$.contact.displayName").value("Me Berrada"))
                .andExpect(jsonPath("$.roles.length()").value(3))
                .andExpect(jsonPath("$.roles[?(@.to == null)].dossierId").value((int) second))
                .andExpect(jsonPath("$.roles[?(@.role == 'ATTORNEY')].to").isNotEmpty());
    }

    @Test
    void thePersonOfTheLead_getsNoContactBeforeQualification() throws Exception {
        long id = dossier("Nadia Alami");
        long party = id(add(id, "BUYER", Map.of("name", "nadia alami", "address", "2 rue Atlas")));
        call(get(URL + "/" + party), "ADMIN")
                .andExpect(jsonPath("$.contactId").doesNotExist())
                .andExpect(jsonPath("$.name").value("Nadia Alami"))
                .andExpect(jsonPath("$.address").value("2 rue Atlas"));
    }

    @Test
    void contactOfAnotherAgency_isNotFound() throws Exception {
        long party = id(add(dossier("Nadia"), "BANK", Map.of("name", "Banque Atlas")));
        long contact = contactOf(party);
        long other =
                data.dossierBuilder().withOrgId("ORG-ROLES-B").withLeadName("X").persist().getId();
        sync();
        mockMvc.perform(
                        post(URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json(
                                                Map.of(
                                                        "dossierId",
                                                        other,
                                                        "role",
                                                        "BANK",
                                                        "contactId",
                                                        contact)))
                                .header("X-Org-Id", "ORG-ROLES-B")
                                .with(asUser("ORG-ROLES-B", "admin-b", "ADMIN")))
                .andExpect(status().isNotFound());
    }

    private long dossier(String name) {
        long id = data.dossierBuilder().withOrgId(A).withLeadName(name).persist().getId();
        sync();
        return id;
    }

    private ResultActions add(long dossier, String role, Map<String, Object> fields)
            throws Exception {
        Map<String, Object> body = new HashMap<>(fields);
        body.put("dossierId", dossier);
        body.put("role", role);
        ResultActions r =
                call(post(URL).content(json(body)), "ADMIN").andExpect(status().isCreated());
        sync();
        return r;
    }

    private long id(ResultActions r) throws Exception {
        return objectMapper
                .readTree(r.andReturn().getResponse().getContentAsString())
                .get("id")
                .asLong();
    }

    private long contactOf(long party) throws Exception {
        return objectMapper
                .readTree(
                        call(get(URL + "/" + party), "ADMIN")
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .get("contactId")
                .asLong();
    }

    private void sync() {
        entityManager.flush();
        entityManager.clear();
    }

    private String json(Object body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    private ResultActions call(MockHttpServletRequestBuilder r, String role) throws Exception {
        return mockMvc.perform(
                r.contentType(MediaType.APPLICATION_JSON)
                        .header("X-Org-Id", A)
                        .with(asUser(A, "admin-a", role)));
    }
}
