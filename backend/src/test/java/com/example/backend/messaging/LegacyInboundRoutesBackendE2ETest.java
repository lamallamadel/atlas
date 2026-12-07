package com.example.backend.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.AiAgentResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.service.AiAgentService;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lot T4 : anciennes routes « webhook » de messagerie (Twilio WhatsApp, e-mail, SMS) sous {@code
 * /api/webhooks/**}. Hors de la liste des webhooks publics, un fournisseur ne pouvait pas les
 * appeler ; un utilisateur connecté de n'importe quelle agence, si.
 */
@BackendE2ETest
class LegacyInboundRoutesBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-LEGACY-A";
    private static final String B = "ORG-LEGACY-B";
    private static final String PHONE = "+212661009988";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private AiAgentService aiAgentService;

    /**
     * Données réellement validées (le traitement lit l'annonce depuis un autre fil) : on nettoie.
     */
    @AfterEach
    void deleteTestAgencies() {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) IN"
                                + " ('public')",
                        String.class);
        for (int pass = 0; pass < 6; pass++) {
            boolean blocked = false;
            for (String table : tables) {
                for (String org : List.of(A, B, "agency_a_tenant")) {
                    try {
                        jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", org);
                    } catch (DataAccessException fkStillReferenced) {
                        blocked = true;
                    }
                }
            }
            if (!blocked) {
                return;
            }
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void anAgentOfAnotherAgencyCannotCreateADossierInAgencyA_norMakeAtlasSendAWhatsApp()
            throws Exception {
        Annonce annonceOfA =
                testDataBuilder.annonceBuilder().withOrgId(A).withTitle("Villa de A").persist();
        AiAgentResponse ai = new AiAgentResponse();
        ai.setAnswer("La villa est disponible, voici l'adresse…");
        AiAgentResponse.AgentIntent intent = new AiAgentResponse.AgentIntent();
        intent.setParams(Map.of("annonce_id", annonceOfA.getId()));
        ai.setIntent(intent);
        when(aiAgentService.process(any())).thenReturn(ai);

        mockMvc.perform(
                        post("/api/webhooks/whatsapp")
                                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                                .param("From", "whatsapp:" + PHONE)
                                .param("To", "whatsapp:+14155238886")
                                .param("Body", "Bonjour, la villa est dispo ?")
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "agent-b", "AGENT")))
                .andExpect(status().isNotFound());

        // Le traitement partait dans un fil séparé : on lui laisse le temps.
        Thread.sleep(1500);
        Integer created =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM dossier WHERE lead_phone = ?", Integer.class, PHONE);
        assertThat(created).as("dossier créé par une autre agence").isZero();
    }

    /**
     * Webhooks e-mail et SMS : ils ne faisaient que journaliser le contenu (adresses, numéros) et
     * répondre « traité », signature facultative, agence prise dans l'URL. Retirés.
     */
    @Test
    void emailAndSmsWebhookStubsAreGone() throws Exception {
        for (String path :
                List.of(
                        "/api/webhooks/email/" + A + "/delivery",
                        "/api/webhooks/email/" + A + "/bounce",
                        "/api/webhooks/email/" + A + "/complaint",
                        "/api/webhooks/sms/" + A + "/delivery",
                        "/api/webhooks/sms/" + A + "/aws-sns/delivery")) {
            mockMvc.perform(
                            post(path)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"messageId\":\"m-1\",\"status\":\"delivered\"}")
                                    .header(TENANT_HEADER, B)
                                    .with(asUser(B, "agent-b", "AGENT")))
                    .andExpect(status().isNotFound());
        }
    }
}
