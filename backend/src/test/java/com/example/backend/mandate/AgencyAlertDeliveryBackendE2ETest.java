package com.example.backend.mandate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.util.TenantContext;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Une alerte part après la transaction, dans un autre fil sans agence courante : elle doit quand
 * même être enregistrée, avec sa ligne d'audit au nom de l'agence.
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AgencyAlertDeliveryBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-ALERTE-ENVOI";

    @Autowired private AgencyAlertSender sender;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private TeamDirectoryService team;

    @AfterEach
    void erase() {
        jdbc.update("DELETE FROM audit_event WHERE org_id = ?", ORG);
        jdbc.update("DELETE FROM notification WHERE org_id = ?", ORG);
    }

    private long count(String table) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE org_id = ?", Long.class, ORG);
    }

    @Test
    void anAlertSentOutsideARequestReachesTheManager() throws Exception {
        when(team.teams(any()))
                .thenReturn(
                        Map.of(
                                ORG,
                                new TeamDirectoryService.Team(
                                        List.of(
                                                new TeamMemberResponse(
                                                        "chef", "Chef", null, "MANAGER", true)),
                                        true)));
        TenantContext.clear();

        sender.onAlert(AgencyAlert.of(ORG, "Passage à valider", "Un agent demande", "/pro/validations"));

        for (int i = 0; i < 50 && count("audit_event") == 0; i++) {
            Thread.sleep(100);
        }
        assertThat(
                        jdbc.queryForList(
                                "SELECT recipient FROM notification WHERE org_id = ?",
                                String.class,
                                ORG))
                .containsExactly("chef");
        assertThat(count("audit_event")).isEqualTo(1);
    }
}
