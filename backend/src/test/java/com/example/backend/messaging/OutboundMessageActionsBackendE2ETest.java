package com.example.backend.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.OutboundMessageStatus;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : {@code POST /api/v1/outbound/messages} et {@code /{id}/retry}. Un message sortant part
 * vers le client d'un dossier de l'agence, avec son accord.
 */
@BackendE2ETest
class OutboundMessageActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-SORTANT-A";
    private static final String B = "ORG-SORTANT-B";
    private static final String LEAD = "+212661778899";
    private static final String URL = "/api/v1/outbound/messages";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private OutboundMessageRepository outbound;
    @Autowired private AgencyStates agencyStates;

    private Dossier dossierWithConsent(String org) {
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(org)
                        .withLeadName("Client Sortant")
                        .withLeadPhone(LEAD)
                        .persist();
        testDataBuilder
                .consentementBuilder()
                .withOrgId(org)
                .withDossier(d)
                .withChannel(ConsentementChannel.SMS)
                .withConsentType(ConsentementType.MARKETING)
                .withStatus(ConsentementStatus.GRANTED)
                .withMeta(
                        Map.of(
                                "optInTimestamp",
                                "2026-12-01T10:00:00",
                                "ipAddress",
                                "196.200.0.1",
                                "doubleOptInConfirmed",
                                true))
                .persist();
        return d;
    }

    private ResultActions send(String org, String role, Map<String, Object> body) throws Exception {
        MockHttpServletRequestBuilder b =
                post(URL)
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, "user-" + org, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body));
        return mockMvc.perform(b);
    }

    private Map<String, Object> sms(Long dossierId, String to, String key) {
        Map<String, Object> m = new HashMap<>();
        if (dossierId != null) {
            m.put("dossierId", dossierId);
        }
        m.put("channel", "SMS");
        m.put("to", to);
        m.put("payloadJson", Map.of("body", "Bonjour, votre visite est confirmée."));
        if (key != null) {
            m.put("idempotencyKey", key);
        }
        return m;
    }

    private long queued(String org) {
        return outbound.findAll().stream().filter(m -> org.equals(m.getOrgId())).count();
    }

    @Test
    void agentQueuesAMessageToTheClientOfTheirDossier_once_perIdempotencyKey() throws Exception {
        Dossier d = dossierWithConsent(A);
        String id =
                send(A, "AGENT", sms(d.getId(), LEAD, "visite-1"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.status").value("QUEUED"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        // Rejoué avec la même clé : le même message, pas un second envoi.
        send(A, "AGENT", sms(d.getId(), LEAD, "visite-1")).andExpect(status().isCreated());
        assertThat(queued(A)).isEqualTo(1);
        assertThat(objectMapper.readTree(id).get("dossierId").asLong()).isEqualTo(d.getId());
    }

    @Test
    void noMessageWithoutADossier_toSomeoneElse_withoutConsent_orForAnotherAgency()
            throws Exception {
        Dossier d = dossierWithConsent(A);
        Dossier withoutConsent =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(A)
                        .withLeadName("Sans accord")
                        .withLeadPhone("+212661000001")
                        .persist();

        // Sans dossier : aucun accord vérifiable (avant : envoyé à n'importe quel numéro).
        send(A, "AGENT", sms(null, "+212600000099", null)).andExpect(status().isBadRequest());
        // Un dossier qui a donné son accord, mais un autre destinataire (avant : envoyé).
        send(A, "AGENT", sms(d.getId(), "+212600000099", null)).andExpect(status().isBadRequest());
        // Pas d'accord du client.
        send(A, "AGENT", sms(withoutConsent.getId(), "+212661000001", null))
                .andExpect(status().is4xxClientError());
        // Dossier d'une autre agence : introuvable.
        send(B, "AGENT", sms(d.getId(), LEAD, null)).andExpect(status().isNotFound());
        // Données invalides : canal ou destinataire manquant.
        send(A, "AGENT", Map.of("dossierId", d.getId(), "to", LEAD))
                .andExpect(status().isBadRequest());
        send(A, "AGENT", Map.of("dossierId", d.getId(), "channel", "SMS"))
                .andExpect(status().isBadRequest());
        // Agence en lecture seule.
        agencyStates.readOnly(A);
        send(A, "AGENT", sms(d.getId(), LEAD, null)).andExpect(status().isPaymentRequired());
        agencyStates.active(A);

        assertThat(queued(A)).isZero();
        assertThat(queued(B)).isZero();
        // Le numéro du dossier écrit autrement (06…) reste le même client.
        send(A, "AGENT", sms(d.getId(), "0661778899", null)).andExpect(status().isCreated());
    }

    @Test
    void retry_onlyAFailedMessage_ofTheAgency() throws Exception {
        Dossier d = dossierWithConsent(A);
        Long id =
                objectMapper
                        .readTree(
                                send(A, "AGENT", sms(d.getId(), LEAD, null))
                                        .andExpect(status().isCreated())
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("id")
                        .asLong();
        String retry = URL + "/" + id + "/retry";

        // Pas en échec : rien à relancer.
        mockMvc.perform(post(retry).header(TENANT_HEADER, A).with(asUser(A, "agent-a", "AGENT")))
                .andExpect(status().isBadRequest());

        OutboundMessageEntity m = outbound.findById(id).orElseThrow();
        m.setStatus(OutboundMessageStatus.FAILED);
        m.setAttemptCount(5);
        m.setErrorCode("TIMEOUT");
        outbound.saveAndFlush(m);

        // Autre agence : introuvable, et le message reste en échec.
        mockMvc.perform(post(retry).header(TENANT_HEADER, B).with(asUser(B, "agent-b", "AGENT")))
                .andExpect(status().isNotFound());
        assertThat(outbound.findById(id).orElseThrow().getStatus())
                .isEqualTo(OutboundMessageStatus.FAILED);

        mockMvc.perform(post(retry).header(TENANT_HEADER, A).with(asUser(A, "agent-a", "AGENT")))
                .andExpect(status().isOk());
        OutboundMessageEntity after = outbound.findById(id).orElseThrow();
        // Relancé : compteur d'essais remis à zéro (le test n'a pas de fournisseur, l'essai
        // immédiat échoue et repart dans la file).
        assertThat(after.getStatus()).isNotEqualTo(OutboundMessageStatus.FAILED);
        assertThat(after.getAttemptCount()).isLessThan(5);
        mockMvc.perform(
                        get(URL + "/" + id)
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-a", "AGENT")))
                .andExpect(status().isOk());
    }
}
