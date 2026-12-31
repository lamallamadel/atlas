package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.MessageRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Relance, proposition de bien et avis après visite, envoyés par modèle depuis le dossier. */
@BackendE2ETest
class DossierWhatsAppTemplateBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "WA-MODELES";
    private static final String PHONE = "+212600000077";
    private static final String FOLLOW_UP = WhatsAppTemplateCatalog.FOLLOW_UP;
    private static final String PROPERTY = WhatsAppTemplateCatalog.PROPERTY;
    private static final String FEEDBACK = WhatsAppTemplateCatalog.VISIT_FEEDBACK;

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private WhatsAppProviderConfigRepository configs;
    @Autowired private WhatsAppTemplateRepository templates;
    @Autowired private OutboundMessageRepository outbound;
    @Autowired private MessageRepository messages;
    @Autowired private AnnonceDossierMatchRepository matches;

    private Dossier dossier;
    private Annonce annonce;

    @BeforeEach
    void setUp() {
        WhatsAppProviderConfig c = new WhatsAppProviderConfig();
        c.setOrgId(ORG);
        c.setApiKeyEncrypted("x");
        c.setApiSecretEncrypted("x");
        c.setWebhookSecretEncrypted("x");
        c.setPhoneNumberId("pn-modeles");
        c.setEnabled(true);
        configs.save(c);
        annonce =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle("Appartement vue mer")
                        .withType(AnnonceType.SALE)
                        .withPrice(new BigDecimal("1250000"))
                        .withCurrency("MAD")
                        .withCity("Tanger")
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .persist();
        dossier =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Salma Idrissi")
                        .withLeadPhone(PHONE)
                        .withAnnonceId(annonce.getId())
                        .persist();
    }

    private WhatsAppTemplate approved(String name, String language) {
        WhatsAppTemplate t =
                WhatsAppTemplateCatalog.versions(name).stream()
                        .filter(e -> e.language().equals(language))
                        .findFirst()
                        .orElseThrow()
                        .draft("https://atlas.test");
        t.setOrgId(ORG);
        t.setStatus(TemplateStatus.APPROVED);
        return templates.save(t);
    }

    private void consent(ConsentementType type, boolean confirmed) {
        testDataBuilder
                .consentementBuilder()
                .withOrgId(ORG)
                .withDossier(dossier)
                .withChannel(ConsentementChannel.WHATSAPP)
                .withConsentType(type)
                .withStatus(ConsentementStatus.GRANTED)
                .withMeta(
                        confirmed
                                ? Map.of(
                                        "optInTimestamp",
                                        "2026-12-01T10:00:00",
                                        "ipAddress",
                                        "10.0.0.1",
                                        "doubleOptInConfirmed",
                                        true)
                                : Map.of("source", "AGENT"))
                .persist();
    }

    private AnnonceDossierMatch match() {
        AnnonceDossierMatch m = new AnnonceDossierMatch();
        m.setOrgId(ORG);
        m.setAnnonceId(annonce.getId());
        m.setDossierId(dossier.getId());
        m.setScore(80);
        m.setStatus(AnnonceDossierMatch.STATUS_NEW);
        return matches.save(m);
    }

    private AppointmentEntity visit(AppointmentStatus status, int daysAgo) {
        LocalDateTime start = LocalDateTime.now().minusDays(daysAgo).withHour(10).withMinute(0);
        return testDataBuilder
                .appointmentBuilder()
                .withOrgId(ORG)
                .withDossier(dossier)
                .withStatus(status)
                .withTimeRange(start, start.plusHours(1))
                .persist();
    }

    private String url() {
        return "/api/v1/dossiers/" + dossier.getId() + "/whatsapp/templates";
    }

    private ResultActions send(String name, String language, Long annonceId) throws Exception {
        return send(ORG, "AGENT", name, language, annonceId);
    }

    private ResultActions send(
            String org, String role, String name, String language, Long annonceId)
            throws Exception {
        return mockMvc.perform(
                post("/api/v1/dossiers/" + dossier.getId() + "/whatsapp/templates/send")
                        .header("X-Org-Id", org)
                        .with(asUser(org, "u-" + role.toLowerCase(), role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"name\":\"%s\",\"language\":\"%s\",\"annonceId\":%s}"
                                        .formatted(name, language, annonceId)));
    }

    private ResultActions options(Long annonceId) throws Exception {
        return mockMvc.perform(
                get(url() + (annonceId == null ? "" : "?annonceId=" + annonceId))
                        .header("X-Org-Id", ORG)
                        .with(asUser(ORG, "u-agent", "AGENT")));
    }

    private List<OutboundMessageEntity> sent() {
        return outbound.findByDossierId(dossier.getId());
    }

    /** Meta refuse un envoi dont le nombre de paramètres n'est pas celui du modèle. */
    private static List<String> parameters(OutboundMessageEntity m, String language) {
        List<?> components = (List<?>) m.getPayloadJson().get("components");
        List<?> values = (List<?>) ((Map<?, ?>) components.get(0)).get("parameters");
        String text =
                WhatsAppTemplateCatalog.versions(m.getTemplateCode()).stream()
                        .filter(e -> e.language().equals(language))
                        .findFirst()
                        .orElseThrow()
                        .text();
        assertThat(values)
                .hasSize((int) Pattern.compile("\\{\\{\\d+}}").matcher(text).results().count());
        return values.stream().map(v -> (String) ((Map<?, ?>) v).get("text")).toList();
    }

    @Test
    void relance_partie_hors_de_la_fenetre_de_24h_et_visible_dans_le_fil() throws Exception {
        approved(FOLLOW_UP, "fr");
        consent(ConsentementType.MARKETING, true);

        send(FOLLOW_UP, "fr", null)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"));

        assertThat(sent()).hasSize(1);
        OutboundMessageEntity m = sent().get(0);
        assertThat(m.getTo()).isEqualTo(PHONE);
        assertThat(m.getTemplateCode()).isEqualTo(FOLLOW_UP);
        assertThat(m.getPayloadJson()).containsEntry("language", "fr");
        assertThat(parameters(m, "fr"))
                .startsWith("Salma", "Appartement vue mer", "votre conseiller");
        assertThat(
                        messages.findAll().stream()
                                .filter(x -> x.getDossier().getId().equals(dossier.getId()))
                                .toList())
                .singleElement()
                .satisfies(
                        x ->
                                assertThat(x.getContent())
                                        .startsWith("Bonjour Salma, ")
                                        .doesNotContain("{{"));

        // Même message le même jour : refusé, rien de plus.
        send(FOLLOW_UP, "fr", null).andExpect(status().isConflict());
        assertThat(sent()).hasSize(1);
    }

    @Test
    void proposition_avec_prix_et_lien_public_suivie_sur_le_bien() throws Exception {
        approved(PROPERTY, "ar");
        consent(ConsentementType.MARKETING, true);
        AnnonceDossierMatch m = match();

        send(PROPERTY, "ar", annonce.getId()).andExpect(status().isAccepted());

        assertThat(parameters(sent().get(0), "ar"))
                .contains("Salma", "Appartement vue mer", "Tanger", "1 250 000 درهم")
                .last()
                .asString()
                .endsWith("/annonces/" + annonce.getId());
        AnnonceDossierMatch after = matches.findById(m.getId()).orElseThrow();
        assertThat(after.getPitchedAt()).isNotNull();
        assertThat(after.getPitchMessageId()).isEqualTo(sent().get(0).getId());
        assertThat(after.getStatus()).isEqualTo(AnnonceDossierMatch.STATUS_SEEN);
    }

    @Test
    void proposition_refusee_sans_bien_choisi_ou_bien_non_publie() throws Exception {
        approved(PROPERTY, "fr");
        consent(ConsentementType.MARKETING, true);
        send(PROPERTY, "fr", null).andExpect(status().isConflict());
        send(PROPERTY, "fr", annonce.getId()).andExpect(status().isConflict());
        match();
        annonce.setStatus(AnnonceStatus.DRAFT);
        send(PROPERTY, "fr", annonce.getId()).andExpect(status().isConflict());
        assertThat(sent()).isEmpty();
    }

    @Test
    void avis_demande_une_seule_fois_sur_la_derniere_visite_faite() throws Exception {
        approved(FEEDBACK, "fr");
        consent(ConsentementType.TRANSACTIONNEL, false);
        // Un rendez-vous sans bien connu n'est pas une visite.
        visit(AppointmentStatus.COMPLETED, 1);
        send(FEEDBACK, "fr", null).andExpect(status().isConflict());

        AnnonceDossierMatch m = match();
        m.setVisitAppointmentId(visit(AppointmentStatus.CANCELLED, 2).getId());
        matches.save(m);
        send(FEEDBACK, "fr", null).andExpect(status().isConflict());

        m.setVisitAppointmentId(visit(AppointmentStatus.COMPLETED, 3).getId());
        matches.save(m);
        send(FEEDBACK, "fr", null).andExpect(status().isAccepted());
        send(FEEDBACK, "fr", null).andExpect(status().isConflict());
        assertThat(sent()).hasSize(1);
        assertThat(parameters(sent().get(0), "fr")).startsWith("Salma", "Appartement vue mer");
    }

    @Test
    void avis_dont_le_texte_ne_cite_plus_la_visite_en_exige_toujours_une() throws Exception {
        WhatsAppTemplate t = approved(FEEDBACK, "fr");
        t.setComponents(List.of(Map.of("type", "BODY", "text", "Votre avis nous intéresse.")));
        t.setVariables(List.of());
        templates.save(t);
        consent(ConsentementType.TRANSACTIONNEL, false);
        send(FEEDBACK, "fr", null).andExpect(status().isConflict());

        AnnonceDossierMatch m = match();
        Long visit = visit(AppointmentStatus.COMPLETED, 3).getId();
        m.setVisitAppointmentId(visit);
        matches.save(m);
        send(FEEDBACK, "fr", null).andExpect(status().isAccepted());
        assertThat(sent().get(0).getIdempotencyKey()).isEqualTo("tpl-visit-feedback-" + visit);
        send(FEEDBACK, "fr", null).andExpect(status().isConflict());
    }

    @Test
    void relance_refusee_tant_que_le_client_n_a_pas_confirme_lui_meme() throws Exception {
        approved(FOLLOW_UP, "fr");
        send(FOLLOW_UP, "fr", null).andExpect(status().isConflict());
        consent(ConsentementType.TRANSACTIONNEL, false);
        consent(ConsentementType.MARKETING, false);
        send(FOLLOW_UP, "fr", null).andExpect(status().isConflict());
        assertThat(sent()).isEmpty();
    }

    @Test
    void modele_non_approuve_ou_variables_modifiees_refuse() throws Exception {
        consent(ConsentementType.MARKETING, true);
        send(FOLLOW_UP, "fr", null).andExpect(status().isConflict());
        WhatsAppTemplate t = approved(FOLLOW_UP, "fr");
        t.setStatus(TemplateStatus.PENDING);
        templates.save(t);
        send(FOLLOW_UP, "fr", null).andExpect(status().isConflict());
        t.setStatus(TemplateStatus.APPROVED);
        t.setComponents(List.of(Map.of("type", "BODY", "text", "Bonjour {{1}}, on en est où ?")));
        templates.save(t);
        send(FOLLOW_UP, "fr", null).andExpect(status().isConflict());
        assertThat(sent()).isEmpty();
    }

    @Test
    void l_agent_voit_le_texte_retouche_par_l_agence_et_les_blocages() throws Exception {
        consent(ConsentementType.MARKETING, true);
        WhatsAppTemplate t = approved(FOLLOW_UP, "fr");
        t.setComponents(
                List.of(
                        Map.of(
                                "type",
                                "BODY",
                                "text",
                                "Salam {{1}}, « {{2}} » vous plaît ? {{3}}, {{4}}, à vous.")));
        templates.save(t);

        String path = "$[?(@.name=='%s' && @.language=='%s')].%s";
        options(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(
                        jsonPath(path, FOLLOW_UP, "fr", "blockers[0]")
                                .value(org.hamcrest.Matchers.empty()))
                .andExpect(
                        jsonPath(path, FOLLOW_UP, "fr", "text")
                                .value(
                                        org.hamcrest.Matchers.hasItem(
                                                org.hamcrest.Matchers.startsWith(
                                                        "Salam Salma, "))));
        // Avec un bien, la proposition et la relance d'Atlas sont montrées même sans être préparées.
        options(annonce.getId())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(
                        jsonPath(path, FOLLOW_UP, "ar", "blockers[0]")
                                .value(
                                        org.hamcrest.Matchers.hasItem(
                                                org.hamcrest.Matchers.containsString(
                                                        "approuvé par Meta"))));
        assertThat(sent()).isEmpty();
    }

    @Test
    void inconnu_autre_agence_ou_comptable_refuses() throws Exception {
        approved(FOLLOW_UP, "fr");
        consent(ConsentementType.MARKETING, true);
        send("atlas_ia_page", "fr", null).andExpect(status().isBadRequest());
        send(FOLLOW_UP, "en", null).andExpect(status().isBadRequest());
        send("WA-AUTRE", "AGENT", FOLLOW_UP, "fr", null).andExpect(status().isNotFound());
        send(ORG, "ACCOUNTANT", FOLLOW_UP, "fr", null).andExpect(status().isForbidden());
        assertThat(sent()).isEmpty();
    }

    @Test
    void campagne_ne_part_qu_aux_clients_qui_ont_confirme_leur_accord() throws Exception {
        approved(FOLLOW_UP, "fr");
        consent(ConsentementType.MARKETING, true);
        long willing = qualified(dossier.getId());
        Dossier silent =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Omar Tazi")
                        .withLeadPhone("+212600000088")
                        .persist();
        long other = qualified(silent.getId());
        long campaign =
                objectMapper
                        .readTree(
                                as("MANAGER", post("/api/v1/campaigns"), "{\"name\":\"Salon\"}")
                                        .andExpect(status().isCreated())
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("id")
                        .asLong();
        String url = "/api/v1/campaigns/" + campaign;
        for (long contact : new long[] {willing, other}) {
            as("MANAGER", put(url + "/contacts/" + contact), null)
                    .andExpect(status().isNoContent());
        }

        as("AGENT", get(url + "/messages/audience"), null).andExpect(status().isForbidden());
        as("MANAGER", get(url + "/messages/audience"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.ready").value(1))
                .andExpect(jsonPath("$.excluded[0].count").value(1));

        // L'accord affiché sur les inscrits est celui que la relance contrôle.
        as("AGENT", get(url + "/contacts/consents"), null)
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.confirmed").value(1));
        as("AGENT", get(url + "/contacts"), null)
                .andExpect(
                        jsonPath("$.content[?(@.id == %d)].consentConfirmed", willing).value(true))
                .andExpect(
                        jsonPath("$.content[?(@.id == %d)].consentConfirmed", other).value(false));

        String send = "{\"language\":\"fr\",\"expected\":%d}";
        as("AGENT", post(url + "/messages"), send.formatted(1)).andExpect(status().isForbidden());
        // Le nombre annoncé à l'écran ne correspond plus : rien ne part.
        as("MANAGER", post(url + "/messages"), send.formatted(2)).andExpect(status().isConflict());
        assertThat(sent()).isEmpty();
        as("MANAGER", get(url + "/messages/sends"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        as("MANAGER", post(url + "/messages"), send.formatted(1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(1));
        assertThat(sent()).hasSize(1);
        assertThat(outbound.findByDossierId(silent.getId())).isEmpty();
        // Une seule relance par jour.
        as("MANAGER", get(url + "/messages/audience"), null)
                .andExpect(jsonPath("$.ready").value(0));

        // La relance reste dans l'historique de la campagne, pour les managers.
        as("AGENT", get(url + "/messages/sends"), null).andExpect(status().isForbidden());
        as("MANAGER", get(url + "/messages/sends"), null)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].language").value("fr"))
                .andExpect(jsonPath("$[0].queued").value(1))
                .andExpect(jsonPath("$[0].refused").value(0))
                .andExpect(jsonPath("$[0].sentAt").isNotEmpty());
        as("MANAGER", get(url + "/overview"), null)
                .andExpect(jsonPath("$.contacts").value(2))
                .andExpect(jsonPath("$.lastSend.queued").value(1));
        as("AGENT", get(url + "/overview"), null).andExpect(jsonPath("$.lastSend").isEmpty());
    }

    private ResultActions as(String role, MockHttpServletRequestBuilder b, String body)
            throws Exception {
        b.header("X-Org-Id", ORG).with(asUser(ORG, "u-" + role.toLowerCase(), role));
        if (body != null) {
            b.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(b);
    }

    /** Qualifie le dossier et rend le contact créé par la conversion. */
    private long qualified(Long dossierId) throws Exception {
        for (String code : new String[] {"CRM_QUALIFYING", "CRM_QUALIFIED"}) {
            as(
                            "AGENT",
                            patch("/api/v1/dossiers/" + dossierId + "/status"),
                            "{\"statusCode\":\"" + code + "\"}")
                    .andExpect(status().isOk());
        }
        return objectMapper
                .readTree(
                        as("AGENT", get("/api/v1/dossiers/" + dossierId + "/deal"), null)
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .at("/contact/id")
                .asLong();
    }
}
