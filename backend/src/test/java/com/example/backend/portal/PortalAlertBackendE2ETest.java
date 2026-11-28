package com.example.backend.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Alertes WhatsApp du portail : consentement, déduplication, envoi des nouveautés, arrêt. */
@BackendE2ETest
class PortalAlertBackendE2ETest extends BaseBackendE2ETest {

    private static final String CITY = "Tanger-Alerte";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private PortalAlertService service;
    @Autowired private PortalAlertRepository repository;

    private ResultActions create(Map<String, Object> body) throws Exception {
        return mockMvc.perform(
                post("/api/v1/portal/alerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private static Map<String, Object> body(String phone, boolean consent) {
        return Map.of(
                "phone", phone,
                "consent", consent,
                "criteria",
                        Map.of(
                                "city",
                                CITY,
                                "transaction",
                                "SALE",
                                "category",
                                "Appartement",
                                "priceMax",
                                2000000));
    }

    private void listing(String title, long price) {
        testDataBuilder
                .annonceBuilder()
                .withTitle(title)
                .withType(AnnonceType.SALE)
                .withStatus(AnnonceStatus.PUBLISHED)
                .withCategory("Appartement")
                .withCity(CITY)
                .withPrice(new BigDecimal(price))
                .persist();
    }

    @Test
    void consentAndPhoneAreRequired() throws Exception {
        create(body("0661000111", false)).andExpect(status().isBadRequest());
        create(body("12", true)).andExpect(status().isBadRequest());
    }

    @Test
    void alert_onlyReportsListingsPublishedAfterIt_onceADay_untilStopped() throws Exception {
        listing("Appartement déjà en ligne", 1_200_000);
        String token =
                objectMapper
                        .readTree(
                                create(body("06 61 00 01 11", true))
                                        .andExpect(status().isOk())
                                        .andExpect(jsonPath("$.status").value("ACTIVE"))
                                        .andExpect(jsonPath("$.phone").value("+2126••••••11"))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("token")
                        .asText();
        // La même recherche n'est pas créée deux fois.
        create(body("+212661000111", true)).andExpect(jsonPath("$.token").value(token));

        LocalDateTime now = LocalDateTime.now();
        assertThat(service.dispatch(now)).isZero();

        listing("Appartement neuf Malabata", 1_500_000);
        listing("Appartement trop cher", 3_000_000);
        assertThat(service.dispatch(now)).isEqualTo(1);
        assertThat(repository.findByToken(token).orElseThrow().getSentCount()).isEqualTo(1);

        listing("Encore un appartement", 1_400_000);
        assertThat(service.dispatch(now.plusHours(2))).isZero();
        assertThat(service.dispatch(now.plusHours(21))).isEqualTo(1);

        mockMvc.perform(delete("/api/v1/portal/alerts/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("STOPPED"));
        listing("Après l'arrêt", 1_000_000);
        assertThat(service.dispatch(now.plusDays(3))).isZero();
    }

    @Test
    void replyingStop_onWhatsApp_stopsEveryAlertOfTheNumber() throws Exception {
        create(body("0661000222", true)).andExpect(status().isOk());
        assertThat(service.onInboundWhatsApp("212661000222", "bonjour")).isZero();
        assertThat(service.onInboundWhatsApp("212661000222", " Stop ")).isEqualTo(1);
        assertThat(repository.findByPhoneAndStatus("+212661000222", PortalAlertEntity.ACTIVE))
                .isEmpty();
    }
}
