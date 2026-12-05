package com.example.backend.clientspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.invariants.DataInvariants;
import com.example.backend.repository.DossierRepository;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * L'espace client, requêtes réellement validées : prévenir le client sans accord enregistré ne doit
 * pas annuler la réponse de l'agent (l'envoi refusé marquerait la transaction à annuler).
 */
@BackendE2ETest
class ClientSpaceCommitBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "CS-COMMIT";

    @Autowired private DossierRepository dossiers;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void deleteTheTestAgency() {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) IN"
                                + " ('public')",
                        String.class);
        for (int pass = 0; pass < 6; pass++) {
            boolean blocked = false;
            for (String table : tables) {
                try {
                    jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", ORG);
                } catch (DataAccessException fkStillReferenced) {
                    blocked = true;
                }
            }
            if (!blocked) {
                return;
            }
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void agentActions_commit_evenWhenTheClientCannotBeMessaged() throws Exception {
        Dossier d = new Dossier();
        d.setOrgId(ORG);
        d.setCaseType("CRM_LEAD_BUY");
        d.setStatusCode("CRM_NEW");
        d.setStatus(DossierStatus.NEW);
        d.setLeadName("Nadia Commit");
        d.setLeadPhone("+212670000001");
        d.setLeadEmail("nadia@exemple.ma");
        d.setAssignedTo("cs-agent");
        d = dossiers.save(d);
        String base = "/api/v1/dossiers/" + d.getId() + "/client-space";

        String body =
                mockMvc.perform(
                                post(base + "/invitations")
                                        .header(TENANT_HEADER, ORG)
                                        .with(asUser(ORG, "cs-agent", "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"channel\":\"LINK\"}"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String url = objectMapper.readTree(body).path("link").path("url").asText();
        String token = url.substring(url.lastIndexOf('/') + 1);

        // Sans accord : l'invitation par e-mail est refusée, l'ancien lien reste valable.
        mockMvc.perform(
                        post(base + "/invitations")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "cs-agent", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"channel\":\"EMAIL\"}"))
                .andExpect(status().isUnprocessableEntity());

        LocalDateTime start =
                LocalDateTime.now().plusDays(4).withHour(9).truncatedTo(ChronoUnit.HOURS);
        mockMvc.perform(
                        post("/api/v1/portal/espace-client/appointment-requests")
                                .header(ClientSpaceController.TOKEN_HEADER, token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"start\":\""
                                                + start
                                                + "\",\"end\":\""
                                                + start.plusHours(1)
                                                + "\"}"))
                .andExpect(status().isOk());
        Long requestId =
                jdbc.queryForObject(
                        "SELECT id FROM client_appointment_request WHERE dossier_id = ?",
                        Long.class,
                        d.getId());

        mockMvc.perform(
                        post(base + "/messages")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "cs-agent", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"body\":\"Bien reçu, je vous rappelle.\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(
                        post(base + "/appointment-requests/" + requestId + "/accept")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "cs-agent", "AGENT")))
                .andExpect(status().isOk());
        mockMvc.perform(
                        post(base + "/surveys")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "cs-agent", "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.surveys.length()").value(1));

        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM client_secure_message WHERE dossier_id = ?",
                                Integer.class,
                                d.getId()))
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM client_appointment_request WHERE id = ?",
                                String.class,
                                requestId))
                .isEqualTo("ACCEPTED");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM client_auth_token WHERE dossier_id = ? AND"
                                        + " revoked_at IS NULL",
                                Integer.class,
                                d.getId()))
                .isEqualTo(1);
        assertThat(new DataInvariants(jdbc).check()).isEmpty();
    }
}
