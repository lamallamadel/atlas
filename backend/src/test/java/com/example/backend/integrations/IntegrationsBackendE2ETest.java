package com.example.backend.integrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.entity.enums.OutboundMessageStatus;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/**
 * Paramètres → Intégrations : états réels (WhatsApp, flux Mubawab et Avito, agenda iCal) et
 * adresses privées lues sans connexion.
 */
@BackendE2ETest
class IntegrationsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "integrations-agence";
    private static final String OTHER = "integrations-autre";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private IntegrationFeedRepository feeds;
    @Autowired private WhatsAppProviderConfigRepository whatsAppConfigs;
    @Autowired private WhatsAppTemplateRepository templates;
    @Autowired private OutboundMessageRepository outbound;

    @AfterEach
    void cleanUp() {
        feeds.deleteAll();
        whatsAppConfigs.findByOrgId(ORG).ifPresent(whatsAppConfigs::delete);
        templateIds.forEach(templates::deleteById);
        outboundIds.forEach(outbound::deleteById);
        templateIds.clear();
        outboundIds.clear();
    }

    private final List<Long> templateIds = new java.util.ArrayList<>();
    private final List<Long> outboundIds = new java.util.ArrayList<>();

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B as(
            B b, String sub, String role) {
        return b.header(TENANT_HEADER, ORG).with(jwtAs(ORG, sub, role));
    }

    private JsonNode json(AbstractMockHttpServletRequestBuilder<?> b) throws Exception {
        return objectMapper.readTree(
                mockMvc.perform(b)
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    /** Jeton contenu dans l'adresse privée (après « /feeds/ »). */
    private static String token(String url) {
        return url.substring(url.lastIndexOf('/') + 1, url.lastIndexOf('.'));
    }

    @Test
    void nothingIsShownAsConnectedWhenNothingIsSetUp() throws Exception {
        mockMvc.perform(as(get("/api/v1/integrations"), "u-man", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.whatsapp.state").value("NOT_CONFIGURED"))
                .andExpect(jsonPath("$.whatsapp.templates[0].name").value("client_follow_up"))
                .andExpect(jsonPath("$.whatsapp.templates[0].status").value("MISSING"))
                .andExpect(jsonPath("$.mubawab.state").value("OFF"))
                .andExpect(jsonPath("$.mubawab.url").doesNotExist())
                .andExpect(jsonPath("$.avito.state").value("OFF"))
                .andExpect(jsonPath("$.calendar.state").value("OFF"));
    }

    @Test
    void whatsappStateFollowsTheConfigurationAndTheRealSends() throws Exception {
        WhatsAppProviderConfig config = new WhatsAppProviderConfig();
        config.setOrgId(ORG);
        config.setApiKeyEncrypted("x");
        config.setApiSecretEncrypted("x");
        config.setWebhookSecretEncrypted("x");
        config.setPhoneNumberId("106540352242922");
        config.setEnabled(true);
        whatsAppConfigs.save(config);
        template("visit_booking_confirmation", "ar", TemplateStatus.PENDING);
        template("visit_booking_confirmation", "fr", TemplateStatus.APPROVED);
        template("closing_condition_reminder", "fr", TemplateStatus.REJECTED);
        send(OutboundMessageStatus.SENT);
        send(OutboundMessageStatus.DELIVERED);
        send(OutboundMessageStatus.FAILED);
        testDataBuilder
                .messageBuilder()
                .withOrgId(ORG)
                .withDossier(
                        testDataBuilder.dossierBuilder().withOrgId(ORG).withLeadName("K").persist())
                .withChannel(MessageChannel.WHATSAPP)
                .withDirection(MessageDirection.INBOUND)
                .withContent("Bonjour")
                .withTimestamp(LocalDateTime.now().minusHours(2))
                .persist();

        JsonNode w = json(as(get("/api/v1/integrations"), "u-man", "MANAGER")).get("whatsapp");
        assertThat(w.get("state").asText()).isEqualTo("CONNECTED");
        assertThat(w.get("phone").asText()).isEqualTo("•••• 2922");
        assertThat(w.get("sent7d").asLong()).isEqualTo(2);
        assertThat(w.get("failed7d").asLong()).isEqualTo(1);
        assertThat(w.get("lastReceivedAt").isNull()).isFalse();
        assertThat(state(w, "visit_booking_confirmation", "fr")).isEqualTo("APPROVED");
        assertThat(state(w, "visit_booking_confirmation", "ar")).isEqualTo("PENDING");
        assertThat(state(w, "closing_condition_reminder", "fr")).isEqualTo("REJECTED");

        // Plus d'échecs que de réussites : en erreur.
        send(OutboundMessageStatus.FAILED);
        mockMvc.perform(as(get("/api/v1/integrations"), "u-man", "MANAGER"))
                .andExpect(jsonPath("$.whatsapp.state").value("ERROR"));
        config.setEnabled(false);
        whatsAppConfigs.save(config);
        mockMvc.perform(as(get("/api/v1/integrations"), "u-man", "MANAGER"))
                .andExpect(jsonPath("$.whatsapp.state").value("DISABLED"));
        // Un agent ne voit pas la configuration WhatsApp de l'agence.
        mockMvc.perform(as(get("/api/v1/integrations"), "u-agent", "PRO"))
                .andExpect(jsonPath("$.whatsapp").doesNotExist());
    }

    @Test
    void aPortalReadsThePublishedListingsAtThePrivateAddress() throws Exception {
        testDataBuilder
                .annonceBuilder()
                .withOrgId(ORG)
                .withTitle("Appartement Malabata vue mer")
                .withCity("Tanger")
                .withPrice(new BigDecimal("1450000"))
                .withStatus(AnnonceStatus.PUBLISHED)
                .withPhotos(List.of("https://cdn.example.ma/malabata.jpg"))
                .persist();
        testDataBuilder
                .annonceBuilder()
                .withOrgId(ORG)
                .withTitle("Brouillon")
                .withStatus(AnnonceStatus.DRAFT)
                .persist();
        testDataBuilder
                .annonceBuilder()
                .withOrgId(OTHER)
                .withTitle("Autre agence")
                .withStatus(AnnonceStatus.PUBLISHED)
                .persist();

        JsonNode m =
                json(as(post("/api/v1/integrations/mubawab/feed"), "u-man", "MANAGER"))
                        .get("mubawab");
        assertThat(m.get("state").asText()).isEqualTo("WAITING");
        assertThat(m.get("listings").asLong()).isEqualTo(1);
        String url = m.get("url").asText();
        assertThat(url)
                .matches("http://localhost:4200/api/v1/portal/feeds/[A-Za-z0-9_-]{43}\\.xml");
        String token = token(url);

        // Lu sans connexion ni en-tête d'agence.
        String xml =
                mockMvc.perform(get("/api/v1/portal/feeds/" + token + ".xml"))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Content-Type", "application/xml;charset=UTF-8"))
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(xml).contains("<properties>", "Appartement Malabata vue mer");
        assertThat(xml).contains("https://cdn.example.ma/malabata.jpg");
        assertThat(xml).doesNotContain("Brouillon", "Autre agence");

        JsonNode after = json(as(get("/api/v1/integrations"), "u-man", "MANAGER")).get("mubawab");
        assertThat(after.get("state").asText()).isEqualTo("ACTIVE");
        assertThat(after.get("fetchCount").asLong()).isEqualTo(1);
        // Le jeton d'un flux d'annonces ne donne pas d'agenda.
        mockMvc.perform(get("/api/v1/portal/feeds/" + token + ".ics"))
                .andExpect(status().isNotFound());

        // Remplacer l'adresse coupe l'ancienne.
        String renewed =
                json(as(post("/api/v1/integrations/mubawab/feed"), "u-man", "MANAGER"))
                        .get("mubawab")
                        .get("url")
                        .asText();
        assertThat(renewed).isNotEqualTo(url);
        mockMvc.perform(get("/api/v1/portal/feeds/" + token + ".xml"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/feeds/" + token(renewed) + ".xml"))
                .andExpect(status().isOk());

        // Avito a son propre flux, au format Avito.
        String avito =
                json(as(post("/api/v1/integrations/avito/feed"), "u-man", "MANAGER"))
                        .get("avito")
                        .get("url")
                        .asText();
        mockMvc.perform(get("/api/v1/portal/feeds/" + token(avito) + ".xml"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<adverts>")));

        mockMvc.perform(as(delete("/api/v1/integrations/mubawab/feed"), "u-man", "MANAGER"))
                .andExpect(jsonPath("$.mubawab.state").value("OFF"));
        mockMvc.perform(get("/api/v1/portal/feeds/" + token(renewed) + ".xml"))
                .andExpect(status().isNotFound());
    }

    @Test
    void anAgentSeesTheFeedStateButNeitherItsAddressNorTheRightToChangeIt() throws Exception {
        json(as(post("/api/v1/integrations/avito/feed"), "u-man", "MANAGER"));
        mockMvc.perform(as(get("/api/v1/integrations"), "u-agent", "PRO"))
                .andExpect(jsonPath("$.avito.state").value("WAITING"))
                .andExpect(jsonPath("$.avito.url").doesNotExist())
                .andExpect(jsonPath("$.avito.canManage").value(false));
        mockMvc.perform(as(post("/api/v1/integrations/avito/feed"), "u-agent", "PRO"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(delete("/api/v1/integrations/avito/feed"), "u-agent", "PRO"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post("/api/v1/integrations/zillow/feed"), "u-man", "MANAGER"))
                .andExpect(status().isNotFound());
    }

    @Test
    void eachMemberSubscribesToTheirOwnAppointments() throws Exception {
        Dossier dossier =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Karim, Alaoui")
                        .persist();
        LocalDateTime start =
                LocalDateTime.now()
                        .plusDays(10)
                        .withHour(10)
                        .withMinute(0)
                        .withSecond(0)
                        .withNano(0);
        testDataBuilder
                .appointmentBuilder()
                .withOrgId(ORG)
                .withDossier(dossier)
                .withAssignedTo("u-agent")
                .withTimeRange(start, start.plusMinutes(45))
                .withLocation("12, avenue Mohammed VI; Tanger")
                .withStatus(AppointmentStatus.SCHEDULED)
                .persist();
        testDataBuilder
                .appointmentBuilder()
                .withOrgId(ORG)
                .withDossier(dossier)
                .withAssignedTo("u-agent")
                .withTimeRange(start.plusDays(1), start.plusDays(1).plusHours(1))
                .withStatus(AppointmentStatus.CANCELLED)
                .persist();
        testDataBuilder
                .appointmentBuilder()
                .withOrgId(ORG)
                .withDossier(dossier)
                .withAssignedTo("u-colleague")
                .withTimeRange(start.plusDays(2), start.plusDays(2).plusHours(1))
                .withLocation("Chez le collègue")
                .persist();

        JsonNode cal =
                json(as(post("/api/v1/integrations/ical/feed"), "u-agent", "PRO")).get("calendar");
        assertThat(cal.get("listings").asLong()).isEqualTo(1);
        String url = cal.get("url").asText();
        assertThat(url).endsWith(".ics");

        String ics =
                mockMvc.perform(get("/api/v1/portal/feeds/" + token(url) + ".ics"))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Content-Type", "text/calendar;charset=UTF-8"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String utc =
                start.atZone(ZoneId.of("Africa/Casablanca"))
                        .withZoneSameInstant(ZoneOffset.UTC)
                        .format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'"));
        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").endsWith("END:VCALENDAR\r\n");
        assertThat(ics).contains("DTSTART:" + utc);
        assertThat(ics).contains("SUMMARY:Rendez-vous — Karim\\, Alaoui");
        assertThat(ics).contains("LOCATION:12\\, avenue Mohammed VI\\; Tanger");
        assertThat(ics).contains("STATUS:CANCELLED");
        assertThat(ics).contains("/pro/dossiers/" + dossier.getId());
        assertThat(ics).doesNotContain("Chez le collègue");
        // Aucune ligne de plus de 75 octets.
        for (String line : ics.split("\r\n")) {
            assertThat(line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length)
                    .isLessThanOrEqualTo(75);
        }

        // L'agenda d'un collègue est à lui : un autre membre a sa propre adresse.
        JsonNode other =
                json(as(get("/api/v1/integrations"), "u-colleague", "PRO")).get("calendar");
        assertThat(other.get("state").asText()).isEqualTo("OFF");
        // Le jeton d'un agenda ne donne pas les annonces.
        mockMvc.perform(get("/api/v1/portal/feeds/" + token(url) + ".xml"))
                .andExpect(status().isNotFound());
    }

    @Test
    void anUnknownOrMalformedAddressGivesNothing() throws Exception {
        mockMvc.perform(get("/api/v1/portal/feeds/" + "a".repeat(43) + ".xml"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/feeds/court.ics")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/integrations").header(TENANT_HEADER, ORG))
                .andExpect(status().isUnauthorized());
    }

    private static String state(JsonNode whatsapp, String name, String language) {
        for (JsonNode t : whatsapp.get("templates")) {
            if (name.equals(t.get("name").asText()) && language.equals(t.get("language").asText())) {
                return t.get("status").asText();
            }
        }
        return null;
    }

    private void template(String name, String language, TemplateStatus status) {
        WhatsAppTemplate t = new WhatsAppTemplate();
        t.setOrgId(ORG);
        t.setName(name);
        t.setLanguage(language);
        t.setCategory(TemplateCategory.UTILITY);
        t.setStatus(status);
        t.setTitle(name);
        templateIds.add(templates.save(t).getId());
    }

    private void send(OutboundMessageStatus status) {
        OutboundMessageEntity o = new OutboundMessageEntity();
        o.setOrgId(ORG);
        o.setChannel(MessageChannel.WHATSAPP);
        o.setTo("+212611223344");
        o.setStatus(status);
        o.setIdempotencyKey(UUID.randomUUID().toString());
        o.setAttemptCount(1);
        o.setMaxAttempts(3);
        if (status != OutboundMessageStatus.FAILED) {
            o.setSentAt(LocalDateTime.now().minusHours(1));
        }
        outboundIds.add(outbound.save(o).getId());
    }
}
