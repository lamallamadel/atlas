package com.example.backend.platform;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** SF-26, lot 1 : lecture du journal de la plateforme, réservée à SUPER_ADMIN. */
@BackendE2ETest
class PlatformJournalBackendE2ETest extends BaseBackendE2ETest {

    private static final String PLATFORM = "jrn-plateforme";
    private static final String ORG = "jrn-agence";

    @Autowired private PlatformJournal journal;

    private ResultActions read(String query, String orgId, String role) throws Exception {
        return mockMvc.perform(
                get("/api/v1/admin/journal" + query)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, "u-" + role.toLowerCase(), role)));
    }

    @Test
    void superAdminReadsNewestFirst() throws Exception {
        journal.record("A_ONE", ORG, null, null);
        journal.record("A_TWO", ORG, "12", "motif");

        read("?orgId=" + ORG, PLATFORM, "SUPER_ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].action").value("A_TWO"))
                .andExpect(jsonPath("$.content[0].target").value("12"))
                .andExpect(jsonPath("$.content[0].reason").value("motif"))
                .andExpect(jsonPath("$.content[0].occurredAt").exists());
    }

    @Test
    void filtersByAction() throws Exception {
        journal.record("A_ONE", ORG, null, null);
        journal.record("A_TWO", ORG, null, null);

        read("?orgId=" + ORG + "&action=A_ONE", PLATFORM, "SUPER_ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void longTextsAreCutToTheColumnSize() throws Exception {
        journal.record("A_LONG", ORG, "t".repeat(300), "r".repeat(600));

        read("?orgId=" + ORG, PLATFORM, "SUPER_ADMIN")
                .andExpect(jsonPath("$.content[0].target").value("t".repeat(255)))
                .andExpect(jsonPath("$.content[0].reason").value("r".repeat(500)));
    }

    @Test
    void moderatorAndAgencyAdminAreRefused() throws Exception {
        read("", PLATFORM, "MODERATOR").andExpect(status().isForbidden());
        read("", ORG, "ADMIN").andExpect(status().isForbidden());
    }
}
