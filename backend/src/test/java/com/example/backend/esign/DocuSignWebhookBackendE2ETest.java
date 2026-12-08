package com.example.backend.esign;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.SignatureRequestEntity;
import com.example.backend.entity.enums.SignatureStatus;
import com.example.backend.repository.SignatureRequestRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Lot T4 : état des signatures électroniques renvoyé par DocuSign. Avant : la route exigeait une
 * connexion (DocuSign ne pouvait pas l'appeler), sans signature, l'agence lue dans le corps ; un
 * agent pouvait déclarer « signé » un contrat que personne n'avait signé.
 */
@BackendE2ETest
class DocuSignWebhookBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-ESIGN-A";
    private static final String KEY = "clé-connect-de-test";
    private static final String WEBHOOK = "/api/v1/webhooks/docusign";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private SignatureRequestRepository requests;
    @Autowired private DocuSignWebhookController webhook;

    private Long requestId;

    @BeforeEach
    void envelopeSentForSignature() {
        ReflectionTestUtils.setField(webhook, "hmacKey", KEY);
        Dossier d =
                testDataBuilder.dossierBuilder().withOrgId(A).withLeadName("Signataire").persist();
        SignatureRequestEntity r = new SignatureRequestEntity();
        r.setOrgId(A);
        r.setDossierId(d.getId());
        r.setEnvelopeId("env-t4-1");
        r.setStatus(SignatureStatus.SENT);
        r.setSigners("[]");
        r.setSubject("Mandat exclusif");
        requestId = requests.saveAndFlush(r).getId();
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private SignatureStatus statusNow() {
        TenantContext.setOrgId(A);
        try {
            return requests.findById(requestId).orElseThrow().getStatus();
        } finally {
            TenantContext.clear();
        }
    }

    private static String sign(String body, String key) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getEncoder()
                .encodeToString(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void anAgentCanNoLongerDeclareAContractSigned() throws Exception {
        mockMvc.perform(
                        post("/api/v1/esignature/webhook")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-a", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"envelopeId\":\"env-t4-1\",\"event\":\"recipient-signed\",\"orgId\":\""
                                                + A
                                                + "\"}"))
                .andExpect(status().isNotFound());
        assertThat(statusNow()).isEqualTo(SignatureStatus.SENT);
    }

    @Test
    void docuSignConnect_signedEventsOnly_agencyFromTheEnvelope() throws Exception {
        String body =
                "{\"event\":\"recipient-signed\",\"data\":{\"envelopeId\":\"env-t4-1\"},"
                        + "\"orgId\":\"ORG-QUELCONQUE\"}";

        // Sans signature, ou mal signé : refusé, rien ne change.
        mockMvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(
                        post(WEBHOOK)
                                .header("X-DocuSign-Signature-1", sign(body, "autre-clé"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isUnauthorized());
        assertThat(statusNow()).isEqualTo(SignatureStatus.SENT);

        // Signé par DocuSign : l'enveloppe désigne l'agence (l'orgId du corps est ignoré).
        mockMvc.perform(
                        post(WEBHOOK)
                                .header("X-DocuSign-Signature-1", sign(body, KEY))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isOk());
        assertThat(statusNow()).isEqualTo(SignatureStatus.SIGNED);

        // Enveloppe inconnue : 404 (rien à mettre à jour).
        String unknown = "{\"event\":\"recipient-signed\",\"data\":{\"envelopeId\":\"inconnue\"}}";
        mockMvc.perform(
                        post(WEBHOOK)
                                .header("X-DocuSign-Signature-1", sign(unknown, KEY))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(unknown))
                .andExpect(status().isNotFound());
    }

    @Test
    void withoutAConfiguredKey_nothingIsAccepted() throws Exception {
        ReflectionTestUtils.setField(webhook, "hmacKey", "");
        String body = "{\"event\":\"recipient-signed\",\"data\":{\"envelopeId\":\"env-t4-1\"}}";
        mockMvc.perform(
                        post(WEBHOOK)
                                .header("X-DocuSign-Signature-1", sign(body, "n-importe"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isServiceUnavailable());
        assertThat(statusNow()).isEqualTo(SignatureStatus.SENT);
    }
}
