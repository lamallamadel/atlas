package com.example.backend.platform;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * Lot T4 : {@code /api/v1/report-schedules} était une maquette en mémoire, commune à toutes les
 * agences (B lisait et modifiait les plannings et destinataires de A ; « exécuter » n'envoyait
 * rien). Aucun écran ne l'utilisait : les rapports programmés passent par {@code
 * /api/v1/scheduled-reports}. Retirée.
 */
@BackendE2ETest
class ReportSchedulesMockBackendE2ETest extends BaseBackendE2ETest {

    @Test
    void theInMemoryMockIsGone_soNoAgencySeesAnothersSchedules() throws Exception {
        mockMvc.perform(
                post("/api/v1/report-schedules")
                        .header(TENANT_HEADER, "ORG-RS-A")
                        .with(asUser("ORG-RS-A", "manager-a", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hebdo A\",\"recipients\":[\"direction@a.ma\"]}"));
        mockMvc.perform(
                        get("/api/v1/report-schedules")
                                .header(TENANT_HEADER, "ORG-RS-B")
                                .with(asUser("ORG-RS-B", "manager-b", "MANAGER")))
                .andExpect(status().isNotFound());
    }
}
