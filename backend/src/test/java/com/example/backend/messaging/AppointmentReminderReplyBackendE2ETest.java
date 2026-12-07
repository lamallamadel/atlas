package com.example.backend.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.ConversationStateEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.ConversationState;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.ConversationStateRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.service.ConversationStateManager;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * Lot T4 : le rappel de rendez-vous ouvre une conversation (« répondez OUI pour confirmer ») ; la
 * réponse du client arrive par le webhook WhatsApp signé. Avant : elle n'atteignait jamais la
 * conversation, le rendez-vous restait non confirmé.
 */
@BackendE2ETest
class AppointmentReminderReplyBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-RAPPEL-A";
    private static final String OTHER = "ORG-RAPPEL-B";
    private static final String SECRET = "secret-rappel-a";
    private static final String CLIENT = "+212661445566";
    private static final String WEBHOOK = "/api/v1/webhooks/whatsapp/inbound";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private WhatsAppProviderConfigRepository configs;
    @Autowired private AppointmentRepository appointments;
    @Autowired private ConversationStateRepository conversations;
    @Autowired private ConversationStateManager conversationStateManager;

    private int sequence;

    @BeforeEach
    void config() {
        for (String org : new String[] {ORG, OTHER}) {
            WhatsAppProviderConfig c = new WhatsAppProviderConfig();
            c.setOrgId(org);
            c.setApiKeyEncrypted("key-" + org);
            c.setApiSecretEncrypted("api-secret-" + org);
            c.setWebhookSecretEncrypted(ORG.equals(org) ? SECRET : "secret-rappel-b");
            c.setPhoneNumberId("pnid-" + org);
            c.setBusinessAccountId("waba-" + org);
            c.setEnabled(true);
            configs.save(c);
        }
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    /** Rendez-vous de l'agence avec un rappel envoyé au client (conversation en attente). */
    private AppointmentEntity remindedAppointment(String org) {
        Dossier dossier =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(org)
                        .withLeadName("Client Rappel")
                        .withLeadPhone(CLIENT)
                        .persist();
        AppointmentEntity appointment =
                testDataBuilder
                        .appointmentBuilder()
                        .withOrgId(org)
                        .withDossier(dossier)
                        .withStatus(AppointmentStatus.SCHEDULED)
                        .withTimeRange(
                                LocalDateTime.now().plusDays(1),
                                LocalDateTime.now().plusDays(1).plusHours(1))
                        .persist();
        TenantContext.setOrgId(org);
        conversationStateManager.initializeConversation(
                org, CLIENT, appointment.getId(), dossier.getId());
        TenantContext.clear();
        return appointment;
    }

    /** Message WhatsApp du client tel que Meta l'envoie : numéro sans « + », corps signé. */
    private void clientWrites(String text) throws Exception {
        String payload =
                """
                {"object":"whatsapp_business_account","entry":[{"id":"1","changes":[{"field":"messages",
                "value":{"messaging_product":"whatsapp","metadata":{"phone_number_id":"pnid-%s"},
                "contacts":[{"profile":{"name":"Client Rappel"},"wa_id":"%s"}],
                "messages":[{"from":"%s","id":"wamid.rappel-%d","timestamp":"%d","type":"text",
                "text":{"body":"%s"}}]}}]}]}
                """
                        .formatted(
                                ORG,
                                CLIENT.substring(1),
                                CLIENT.substring(1),
                                ++sequence,
                                System.currentTimeMillis() / 1000,
                                text);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature =
                "sha256="
                        + HexFormat.of()
                                .formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        mockMvc.perform(
                        withTenantHeaders(post(WEBHOOK), ORG)
                                .header("X-Hub-Signature-256", signature)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                .andExpect(status().isOk());
    }

    private AppointmentStatus statusOf(AppointmentEntity a) {
        TenantContext.setOrgId(a.getOrgId());
        try {
            return appointments.findById(a.getId()).orElseThrow().getStatus();
        } finally {
            TenantContext.clear();
        }
    }

    private ConversationState conversationOf(AppointmentEntity a) {
        return conversations
                .findActiveConversationByAppointment(a.getOrgId(), a.getId(), LocalDateTime.now())
                .map(ConversationStateEntity::getState)
                .orElseThrow();
    }

    @Test
    void clientRepliesOui_appointmentIsConfirmed_onlyInTheAgencyOfTheWebhook() throws Exception {
        AppointmentEntity mine = remindedAppointment(ORG);
        AppointmentEntity elsewhere = remindedAppointment(OTHER);

        clientWrites("Oui");

        assertThat(statusOf(mine)).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(conversationOf(mine)).isEqualTo(ConversationState.CONFIRMED);
        // Même numéro dans une autre agence : sa conversation n'est pas touchée.
        assertThat(statusOf(elsewhere)).isEqualTo(AppointmentStatus.SCHEDULED);
        assertThat(conversationOf(elsewhere)).isEqualTo(ConversationState.AWAITING_CONFIRMATION);

        // Un message suivant (« merci ») ne rouvre rien : la conversation est close.
        clientWrites("Merci, à demain");
        assertThat(statusOf(mine)).isEqualTo(AppointmentStatus.CONFIRMED);
    }

    @Test
    void clientRepliesAnnuler_appointmentIsCancelled() throws Exception {
        AppointmentEntity mine = remindedAppointment(ORG);

        clientWrites("ANNULER");

        assertThat(statusOf(mine)).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(conversationOf(mine)).isEqualTo(ConversationState.CANCELLED);
    }
}
