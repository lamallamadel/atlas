package com.example.backend.controller;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.OutboundMessageStatus;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Suivi des envois : les échecs par jour et par code sont ceux de la base, jamais estimés. */
@BackendE2ETest
class FailureTrendBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "echecs-org";
    private static final String OTHER = "echecs-autre";

    @Autowired private OutboundMessageRepository messages;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private EntityManager entityManager;

    private void failure(String org, Long dossierId, String code, LocalDateTime at) {
        OutboundMessageEntity m = new OutboundMessageEntity();
        m.setOrgId(org);
        m.setDossierId(dossierId);
        m.setChannel(MessageChannel.EMAIL);
        m.setTo("client@example.test");
        m.setStatus(OutboundMessageStatus.FAILED);
        m.setIdempotencyKey(UUID.randomUUID().toString());
        m.setErrorCode(code);
        m.setCreatedAt(at);
        messages.save(m);
    }

    @Test
    void failuresAreCountedPerDayAndCode() throws Exception {
        // Midi : le jour reste le même quel que soit le fuseau de la base.
        LocalDateTime first = LocalDate.now().minusDays(3).atTime(12, 0);
        LocalDateTime second = LocalDate.now().minusDays(1).atTime(12, 0);
        Long mine = data.dossierBuilder().withOrgId(ORG).persist().getId();
        Long theirs = data.dossierBuilder().withOrgId(OTHER).persist().getId();
        failure(ORG, mine, "TIMEOUT", first);
        failure(ORG, mine, "TIMEOUT", first);
        failure(ORG, mine, "REJECTED", second);
        failure(ORG, mine, null, second);
        failure(OTHER, theirs, "TIMEOUT", first);
        failure(OTHER, theirs, "AILLEURS", second);
        entityManager.flush();
        entityManager.clear();

        String f = "$.failureMetrics.";
        String trend = f + "failureTrendByErrorCode";
        String day1 = "['" + first.toLocalDate() + "']";
        String day2 = "['" + second.toLocalDate() + "']";
        mockMvc.perform(
                        get("/api/v1/reports/observability/metrics")
                                .param("from", LocalDate.now().minusDays(7).toString())
                                .param("to", LocalDate.now().toString())
                                .header("X-Org-Id", ORG)
                                .with(jwtAs(ORG, "admin-echecs", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath(trend, aMapWithSize(3)))
                .andExpect(jsonPath(trend + ".TIMEOUT", aMapWithSize(1)))
                .andExpect(jsonPath(trend + ".TIMEOUT" + day1).value(2))
                .andExpect(jsonPath(trend + ".REJECTED" + day2).value(1))
                .andExpect(jsonPath(trend + ".UNKNOWN" + day2).value(1))
                // Même total dans les deux graphiques : un échec sans code compte aussi.
                .andExpect(jsonPath(f + "failuresByErrorCode", aMapWithSize(3)))
                .andExpect(jsonPath(f + "failuresByErrorCode.UNKNOWN").value(1))
                .andExpect(jsonPath(f + "failureTrend", hasSize(2)));
    }
}
