package com.example.backend.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import java.net.URI;
import org.junit.jupiter.api.Test;

/** Seules les adresses sous leur forme canonique sont acceptées. */
@BackendE2ETest
class CanonicalPathBackendE2ETest extends BaseBackendE2ETest {

    @Test
    void onlyCanonicalPathsAreAccepted() throws Exception {
        mockMvc.perform(
                        get(URI.create("/api/v1/dossier%73"))
                                .header(TENANT_HEADER, "ORG-ENC-B")
                                .with(asUser("ORG-ENC-B", "membre-b", "ADMIN")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        get(URI.create("/api/v1/inconnu/F%C3%A8s%20m%C3%A9dina"))
                                .header(TENANT_HEADER, "ORG-ENC-B")
                                .with(asUser("ORG-ENC-B", "membre-b", "ADMIN")))
                .andExpect(status().isNotFound());
    }
}
