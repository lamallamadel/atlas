package com.example.backend.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Fiche d'action (lot T2) : requêtes SQL personnalisées ({@code /api/v1/custom-queries}). Du SQL
 * natif ignore le filtre d'agence : la fonction est réservée à la plateforme. Avant, un
 * administrateur d'agence écrivait, approuvait et exécutait une requête qui lisait toutes les
 * agences.
 */
@BackendE2ETest
class CustomQueryBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "SQL-A";
    private static final String PLATFORM = "PLATFORM-TEST";

    @Autowired private BackendE2ETestDataBuilder data;

    private ResultActions as(MockHttpServletRequestBuilder b, String org, String role)
            throws Exception {
        return mockMvc.perform(
                b.header("X-Org-Id", org)
                        .with(asUser(org, "sql-" + role.toLowerCase(), role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private static String query(String sql) {
        return "{\"name\":\"Comptage\",\"sqlQuery\":\"" + sql + "\",\"isPublic\":false}";
    }

    @Test
    void agencyMembersCannotWriteApproveOrRunSql() throws Exception {
        for (String role : new String[] {"AGENT", "MANAGER", "ADMIN"}) {
            as(
                            post("/api/v1/custom-queries")
                                    .content(query("SELECT lead_name FROM dossier")),
                            ORG,
                            role)
                    .andExpect(status().isForbidden());
            as(post("/api/v1/custom-queries/1/approve"), ORG, role)
                    .andExpect(status().isForbidden());
            as(post("/api/v1/custom-queries/1/execute").content("{}"), ORG, role)
                    .andExpect(status().isForbidden());
            as(get("/api/v1/custom-queries"), ORG, role).andExpect(status().isForbidden());
        }
    }

    @Test
    void platformRunsAnApprovedQuery_withBoundParameters() throws Exception {
        data.dossierBuilder().withOrgId(ORG).withLeadName("O'Brien").persist();
        String created =
                as(
                                post("/api/v1/custom-queries")
                                        .content(
                                                query(
                                                        "SELECT COUNT(*) FROM dossier WHERE lead_name = :name")),
                                PLATFORM,
                                "SUPER_ADMIN")
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(created).get("id").asLong();

        as(
                        post("/api/v1/custom-queries/" + id + "/execute")
                                .content("{\"name\":\"O'Brien\"}"),
                        PLATFORM,
                        "SUPER_ADMIN")
                .andExpect(status().isConflict());

        as(post("/api/v1/custom-queries/" + id + "/approve"), PLATFORM, "SUPER_ADMIN")
                .andExpect(status().isOk());
        // L'apostrophe est une valeur, pas du SQL : la requête compte le dossier, sans erreur.
        as(
                        post("/api/v1/custom-queries/" + id + "/execute")
                                .content("{\"name\":\"O'Brien\"}"),
                        PLATFORM,
                        "SUPER_ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].col_0").value(1));
        // Une tentative d'injection ne trouve rien et ne casse rien.
        as(
                        post("/api/v1/custom-queries/" + id + "/execute")
                                .content("{\"name\":\"x' OR '1'='1\"}"),
                        PLATFORM,
                        "SUPER_ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].col_0").value(0));
        as(
                        post("/api/v1/custom-queries/" + id + "/execute")
                                .content("{\"inconnu\":\"1\"}"),
                        PLATFORM,
                        "SUPER_ADMIN")
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlyReadQueriesAreAccepted() throws Exception {
        as(
                        post("/api/v1/custom-queries").content(query("DELETE FROM dossier")),
                        PLATFORM,
                        "SUPER_ADMIN")
                .andExpect(status().isBadRequest());
        as(
                        post("/api/v1/custom-queries")
                                .content(query("SELECT 1; DROP TABLE dossier")),
                        PLATFORM,
                        "SUPER_ADMIN")
                .andExpect(status().isBadRequest());
    }
}
