package com.example.backend.messagequota;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.support.AgencyStates;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Messages inclus (compte Atlas) : mode posé par l'équipe Atlas, compteur du mois, alertes,
 * blocage au-delà du quota, pack. Hors transaction de test : le compteur s'écrit dans sa propre
 * transaction, comme en production ; les lignes sont effacées après chaque test.
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MessageQuotaBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "quota-agence";
    private static final String PLATFORM = "quota-plateforme";

    @Autowired private MessageQuotaService quota;
    @Autowired private MessageQuotaUsageRepository usages;
    @Autowired private WhatsAppProviderConfigRepository whatsappConfigs;

    @Autowired private AgencyStates agencies;

    @BeforeEach
    void setUp() {
        agencies.agency(ORG);
        WhatsAppProviderConfig c = new WhatsAppProviderConfig();
        c.setOrgId(ORG);
        c.setApiKeyEncrypted("key");
        c.setApiSecretEncrypted("secret");
        c.setWebhookSecretEncrypted("webhook");
        c.setPhoneNumberId("pnid-quota");
        c.setEnabled(true);
        whatsappConfigs.save(c);
    }

    @AfterEach
    void tearDown() {
        usages.findByOrgIdAndPeriod(ORG, quota.period()).ifPresent(usages::delete);
        whatsappConfigs.findByOrgId(ORG).ifPresent(whatsappConfigs::delete);
    }

    private ResultActions platform(MockHttpServletRequestBuilder b) throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, PLATFORM).with(jwtAs(PLATFORM, "super-1", "SUPER_ADMIN")));
    }

    private ResultActions agency(MockHttpServletRequestBuilder b, String role) throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, ORG).with(jwtAs(ORG, "u-" + role.toLowerCase(), role)));
    }

    @Test
    void theAgencysOwnAccountIsNotCountedUntilAtlasSwitchesItToItsAccount() throws Exception {
        agency(get("/api/v1/message-quota"), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.whatsappMode").value("AGENCY"))
                .andExpect(jsonPath("$.counted").value(false))
                .andExpect(jsonPath("$.includedUnits").value(300))
                .andExpect(jsonPath("$.smsUnits").value(10));

        // L'agence ne pose ni le mode ni les packs.
        agency(
                        put("/api/v1/admin/message-quota/" + ORG + "/mode")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"whatsapp\":\"ATLAS\"}"),
                        "ADMIN")
                .andExpect(status().isForbidden());

        platform(
                        put("/api/v1/admin/message-quota/" + ORG + "/mode")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"whatsapp\":\"ATLAS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.whatsappMode").value("ATLAS"))
                .andExpect(jsonPath("$.counted").value(true));
        assertThat(whatsappConfigs.findByOrgId(ORG).orElseThrow().getBillingMode())
                .isEqualTo(MessageBillingMode.ATLAS);

        platform(
                        put("/api/v1/admin/message-quota/sans-compte/mode")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"whatsapp\":\"ATLAS\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void theMonthlyQuotaWarnsAt80PercentThenBlocksUntilAPackIsAdded() throws Exception {
        quota.record(ORG, 239);
        assertThat(usages.findByOrgIdAndPeriod(ORG, quota.period()).orElseThrow().getAlertLevel())
                .isZero();
        quota.record(ORG, 1);
        assertThat(usages.findByOrgIdAndPeriod(ORG, quota.period()).orElseThrow().getAlertLevel())
                .isEqualTo(80);

        assertThat(quota.allows(ORG, 60)).isTrue();
        assertThat(quota.allows(ORG, 61)).isFalse();
        quota.record(ORG, 60);
        assertThat(usages.findByOrgIdAndPeriod(ORG, quota.period()).orElseThrow().getAlertLevel())
                .isEqualTo(100);
        assertThat(quota.allows(ORG, MessageQuotaService.WHATSAPP_TEMPLATE_UNITS)).isFalse();
        assertThat(quota.allows(ORG, MessageQuotaService.SMS_UNITS)).isFalse();

        agency(get("/api/v1/message-quota"), "PRO")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedUnits").value(300))
                .andExpect(jsonPath("$.remainingUnits").value(0));

        platform(
                        post("/api/v1/admin/message-quota/" + ORG + "/packs")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"count\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.packUnits").value(500))
                .andExpect(jsonPath("$.remainingUnits").value(500));
        assertThat(quota.allows(ORG, MessageQuotaService.SMS_UNITS)).isTrue();
        platform(
                        post("/api/v1/admin/message-quota/" + ORG + "/packs")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"count\":0}"))
                .andExpect(status().isBadRequest());
    }
}
