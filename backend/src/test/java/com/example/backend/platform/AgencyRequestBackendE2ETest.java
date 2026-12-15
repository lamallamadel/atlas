package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** SF-26, EX-PLT-008 : l'inscription publique dépose une demande que l'équipe Atlas décide. */
@BackendE2ETest
class AgencyRequestBackendE2ETest extends BaseBackendE2ETest {

    private static final String REQUESTS = "/api/v1/admin/agency-requests";
    private static final String PLATFORM = "dem-plateforme";
    private static final String EMAIL = "imane@port-demande.ma";

    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private AgencyAdminDirectory directory;

    @BeforeEach
    void directoryWorks() {
        when(directory.create(any())).thenReturn("kc-admin");
        when(directory.sendInvitation(anyString(), anyString())).thenReturn(true);
    }

    private static Map<String, Object> form() {
        Map<String, Object> f = new HashMap<>();
        f.put("agencyName", "Agence du Port");
        f.put("city", "Tanger");
        f.put("firstName", "Imane");
        f.put("lastName", "Zerouali");
        f.put("email", EMAIL);
        f.put("phone", "0662000222");
        f.put("teamSize", "3-10");
        f.put("message", "Nous ouvrons en janvier.");
        f.put("consent", true);
        return f;
    }

    private ResultActions submit(Map<String, Object> form) throws Exception {
        return mockMvc.perform(
                post("/api/v1/portal/agency-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(form)));
    }

    private ResultActions read(String query, String role) throws Exception {
        return mockMvc.perform(
                get(REQUESTS + query)
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", role)));
    }

    private ResultActions reject(long id, String reason) throws Exception {
        return mockMvc.perform(
                post("/api/v1/admin/agency-requests/" + id + "/reject")
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", reason))));
    }

    private ResultActions accept(long id) throws Exception {
        return mockMvc.perform(
                post("/api/v1/admin/agencies")
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                objectMapper.writeValueAsString(
                                        Map.of(
                                                "name", "Agence du Port",
                                                "city", "Tanger",
                                                "adminFirstName", "Imane",
                                                "adminLastName", "Zerouali",
                                                "adminEmail", EMAIL,
                                                "requestId", id))));
    }

    private long id() {
        return jdbc.queryForObject(
                "select max(id) from agency_request where email = ?", Long.class, EMAIL);
    }

    private int count() {
        return jdbc.queryForObject(
                "select count(*) from agency_request where email = ?", Integer.class, EMAIL);
    }

    @Test
    void aVisitorLeavesARequestThatTheTeamReads() throws Exception {
        submit(form()).andExpect(status().isAccepted()).andExpect(content().string(""));

        read("?status=PENDING", "SUPER_ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].agencyName").value("Agence du Port"))
                .andExpect(jsonPath("$.content[0].phone").value("+212662000222"))
                .andExpect(jsonPath("$.content[0].email").value(EMAIL))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"));
        read("/" + id(), "SUPER_ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Nous ouvrons en janvier."));
        read("/999999", "SUPER_ADMIN").andExpect(status().isNotFound());
        read("/" + id(), "ADMIN").andExpect(status().isForbidden());
        read("", "MODERATOR").andExpect(status().isForbidden());
        read("", "ADMIN").andExpect(status().isForbidden());
    }

    @Test
    void aSecondRequestLooksTheSameAndAddsNothing() throws Exception {
        submit(form()).andExpect(status().isAccepted());
        Map<String, Object> again = form();
        again.put("email", EMAIL.toUpperCase());
        submit(again).andExpect(status().isAccepted()).andExpect(content().string(""));

        assertThat(count()).isEqualTo(1);
    }

    @Test
    void incompleteRequestsAreRefused() throws Exception {
        for (String field :
                new String[] {
                    "agencyName", "city", "firstName", "lastName", "email", "phone", "consent"
                }) {
            Map<String, Object> f = form();
            f.remove(field);
            submit(f).andExpect(status().isBadRequest());
        }
        Map<String, Object> refused = form();
        refused.put("consent", false);
        submit(refused)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("CONSENT_REQUIRED")));
        assertThat(count()).isZero();
    }

    @Test
    void acceptingCreatesTheAgencyOnce() throws Exception {
        submit(form());
        long id = id();

        String orgId =
                objectMapper
                        .readTree(
                                accept(id)
                                        .andExpect(status().isCreated())
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("orgId")
                        .asText();

        read("?status=ACCEPTED", "SUPER_ADMIN")
                .andExpect(jsonPath("$.content[0].orgId").value(orgId));
        accept(id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("REQUEST_ALREADY_DECIDED")));
        reject(id, "Trop tard").andExpect(status().isConflict());
        verify(directory, times(1)).create(any());
    }

    @Test
    void rejectingNeedsAReason() throws Exception {
        submit(form());
        long id = id();

        reject(id, " ").andExpect(status().isBadRequest());
        reject(id, "Hors du Maroc")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decisionNote").value("Hors du Maroc"));
        accept(id).andExpect(status().isConflict());
        reject(999_999L, "Inconnue").andExpect(status().isNotFound());
        // Après un refus, la même personne peut redemander.
        submit(form()).andExpect(status().isAccepted());
        assertThat(count()).isEqualTo(2);
    }
}
