package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.support.FakeMetaTemplates;
import com.example.backend.whatsapptemplates.MetaTemplateClient;
import com.example.backend.whatsapptemplates.TemplateStatusJob;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Modèles WhatsApp de l'agence, de l'écriture à la décision de Meta (faux serveur local). Pas de
 * module dédié ; pas de dossier, donc pas de cas « mes dossiers ».
 */
@BackendE2ETest
class WhatsAppTemplateBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "WA-TPL-A";
    private static final String OTHER = "WA-TPL-B";
    private static final String URL = "/api/whatsapp/templates";
    private static final String TEXT =
            "Bonjour {{CLIENT_FIRST_NAME}}, {{AGENT_NAME}} attend vos papiers.";

    @Autowired private WhatsAppTemplateRepository templates;
    @Autowired private WhatsAppProviderConfigRepository configs;
    @Autowired private MetaTemplateClient client;
    @Autowired private TemplateStatusJob job;
    @Autowired private AgencyStates agencies;
    @PersistenceContext private EntityManager entityManager;

    private FakeMetaTemplates meta;
    private String realUrl;

    @BeforeEach
    void startMeta() throws Exception {
        meta = new FakeMetaTemplates();
        realUrl = client.baseUrl();
        client.setBaseUrl(meta.url());
    }

    @AfterEach
    void stopMeta() {
        client.setBaseUrl(realUrl);
        meta.close();
    }

    private void linked(String org, String account) {
        WhatsAppProviderConfig c = new WhatsAppProviderConfig();
        c.setOrgId(org);
        c.setApiKeyEncrypted("jeton-" + org);
        c.setApiSecretEncrypted("v");
        c.setWebhookSecretEncrypted("secret-" + org);
        c.setPhoneNumberId("pn-" + org);
        c.setBusinessAccountId(account);
        c.setEnabled(true);
        configs.save(c);
    }

    private ResultActions as(
            String org, String role, MockHttpServletRequestBuilder b, Map<String, Object> body)
            throws Exception {
        entityManager.flush();
        entityManager.clear();
        b.header("X-Org-Id", org).with(asUser(org, "tpl-" + role.toLowerCase(), role));
        if (body != null) {
            b.contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(body));
        }
        ResultActions r = mockMvc.perform(b);
        entityManager.flush();
        entityManager.clear();
        return r;
    }

    private ResultActions manager(MockHttpServletRequestBuilder b, Map<String, Object> body)
            throws Exception {
        return as(ORG, "MANAGER", b, body);
    }

    private static Map<String, Object> write(String title, String language, String text) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", title);
        m.put("category", "UTILITY");
        m.put("language", language);
        m.put("text", text);
        return m;
    }

    private long draft(String title) throws Exception {
        return json(manager(post(URL), write(title, "fr", TEXT)).andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(
                r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private WhatsAppTemplate read(long id) {
        entityManager.flush();
        entityManager.clear();
        return templates.findById(id).orElseThrow();
    }

    /** Modèle envoyé puis approuvé par Meta. */
    private long approved(String title) throws Exception {
        long id = draft(title);
        manager(post(URL + "/" + id + "/submit"), null).andExpect(status().isOk());
        decide(ORG, "waba-a", read(id).getWhatsAppTemplateId(), "APPROVED", "NONE", ORG)
                .andExpect(status().isOk());
        assertThat(read(id).getStatus()).isEqualTo(TemplateStatus.APPROVED);
        return id;
    }

    /** Décision de Meta : signée avec la clé de {@code signer}, sans numéro dans le message. */
    private ResultActions decide(
            String org, String account, String metaId, String event, String reason, String signer)
            throws Exception {
        String payload =
                """
                {"object":"whatsapp_business_account","entry":[{"id":"%s","changes":[{
                "field":"message_template_status_update","value":{"event":"%s",
                "message_template_id":%s,"message_template_name":"x",
                "message_template_language":"fr","reason":"%s"}}]}]}
                """
                        .formatted(account, event, metaId, reason);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(
                new SecretKeySpec(
                        ("secret-" + signer).getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        entityManager.flush();
        entityManager.clear();
        ResultActions r =
                mockMvc.perform(
                        post("/api/v1/webhooks/whatsapp/inbound")
                                .header(
                                        "X-Hub-Signature-256",
                                        "sha256="
                                                + HexFormat.of()
                                                        .formatHex(
                                                                mac.doFinal(
                                                                        payload.getBytes(
                                                                                StandardCharsets
                                                                                        .UTF_8))))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload));
        entityManager.flush();
        entityManager.clear();
        return r;
    }

    @Test
    void aManagerWritesATemplate_metaReceivesItNumberedWithExamples() throws Exception {
        linked(ORG, "waba-a");
        long id = draft("Papiers à fournir");
        assertThat(read(id).getName()).isEqualTo("papiers_a_fournir");

        manager(post(URL + "/" + id + "/submit"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.text").value(TEXT));

        assertThat(meta.calls).hasSize(1);
        FakeMetaTemplates.Call call = meta.calls.get(0);
        assertThat(call.path()).isEqualTo("/waba-a/message_templates");
        assertThat(call.authorization()).isEqualTo("Bearer jeton-" + ORG);
        assertThat(call.body().get("category").asText()).isEqualTo("UTILITY");
        assertThat(call.body().at("/components/0/text").asText())
                .isEqualTo("Bonjour {{1}}, {{2}} attend vos papiers.");
        assertThat(call.body().at("/components/0/example/body_text/0").size()).isEqualTo(2);

        // Deuxième clic : rien ne repart.
        manager(post(URL + "/" + id + "/submit"), null).andExpect(status().isConflict());
        assertThat(meta.calls).hasSize(1);
        manager(put(URL + "/" + id), write("Papiers", "fr", TEXT)).andExpect(status().isConflict());
    }

    @Test
    void withoutALinkedAccountNothingIsEverPending() throws Exception {
        long id = draft("Pas relié");
        manager(get(URL), null).andExpect(jsonPath("$.connection").value("NOT_CONNECTED"));
        manager(post(URL + "/" + id + "/submit"), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("pas relié")));
        linked(ORG, null);
        manager(get(URL), null).andExpect(jsonPath("$.connection").value("ACCOUNT_ID_MISSING"));
        manager(post(URL + "/" + id + "/submit"), null).andExpect(status().isConflict());

        assertThat(read(id).getStatus()).isEqualTo(TemplateStatus.DRAFT);
        assertThat(read(id).getWhatsAppTemplateId()).isNull();
        assertThat(meta.calls).isEmpty();
    }

    @Test
    void metaRefusesTheRequest_theDraftStays() throws Exception {
        linked(ORG, "waba-a");
        long id = draft("Refusé");
        meta.refusal = "{\"error\":{\"code\":100,\"error_subcode\":2388024}}";
        manager(post(URL + "/" + id + "/submit"), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("porte déjà ce nom")));
        assertThat(templates.findById(id).orElseThrow().getWhatsAppTemplateId()).isNull();
    }

    @Test
    void metasSignedDecisionIsApplied_onlyForItsAgency() throws Exception {
        linked(ORG, "waba-a");
        linked(OTHER, "waba-b");
        long id = draft("Décision");
        manager(post(URL + "/" + id + "/submit"), null).andExpect(status().isOk());
        String metaId = read(id).getWhatsAppTemplateId();

        // Signée par une autre agence, ou venant d'un autre compte : rien ne change.
        decide(ORG, "waba-a", metaId, "APPROVED", "NONE", OTHER);
        assertThat(read(id).getStatus()).isEqualTo(TemplateStatus.PENDING);
        decide(ORG, "waba-b", metaId, "APPROVED", "NONE", OTHER);
        assertThat(read(id).getStatus()).isEqualTo(TemplateStatus.PENDING);

        decide(ORG, "waba-a", metaId, "REJECTED", "PROMOTIONAL", ORG).andExpect(status().isOk());
        assertThat(read(id).getStatus()).isEqualTo(TemplateStatus.REJECTED);
        assertThat(read(id).getRejectionReason()).isEqualTo("PROMOTIONAL");

        // Corrigé et renvoyé : le même modèle est modifié chez Meta, pas recréé.
        manager(put(URL + "/" + id), write("Décision", "fr", "Salam {{CLIENT_NAME}}, à bientôt."))
                .andExpect(status().isOk());
        manager(post(URL + "/" + id + "/submit"), null)
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.rejectionReason").doesNotExist());
        assertThat(meta.writes().getLast().path()).isEqualTo("/" + metaId);
    }

    @Test
    void anApprovedTextStaysInServiceUntilTheNewOneIsSent() throws Exception {
        linked(ORG, "waba-a");
        long id = approved("En service");
        String retouched = "Bonjour {{CLIENT_FIRST_NAME}}, vos papiers manquent encore.";
        manager(put(URL + "/" + id), write("En service", "fr", retouched))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.text").value(TEXT))
                .andExpect(jsonPath("$.draft").value(retouched));

        manager(post(URL + "/" + id + "/submit"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.text").value(retouched))
                .andExpect(jsonPath("$.draft").doesNotExist());

        // L'usage d'un modèle connu de Meta ne change plus.
        decide(ORG, "waba-a", read(id).getWhatsAppTemplateId(), "APPROVED", "NONE", ORG);
        Map<String, Object> marketing = write("En service", "fr", TEXT);
        marketing.put("category", "MARKETING");
        manager(put(URL + "/" + id), marketing).andExpect(status().isConflict());
        assertThat(read(id).getCategory()).isEqualTo(TemplateCategory.UTILITY);
        // Rien de nouveau à envoyer.
        manager(post(URL + "/" + id + "/submit"), null).andExpect(status().isConflict());
    }

    @Test
    void refreshAndTheHourlyJobReadMetasAnswer() throws Exception {
        linked(ORG, "waba-a");
        long id = draft("Relu");
        manager(post(URL + "/" + id + "/submit"), null).andExpect(status().isOk());
        String metaId = read(id).getWhatsAppTemplateId();
        manager(post(URL + "/refresh"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templates[0].status").value("PENDING"));

        meta.decide(metaId, "APPROVED", null);
        entityManager.flush();
        job.refreshPending();
        assertThat(read(id).getStatus()).isEqualTo(TemplateStatus.APPROVED);

        meta.decide(metaId, "PAUSED", null);
        manager(post(URL + "/refresh"), null)
                .andExpect(jsonPath("$.templates[0].status").value("PAUSED"));
        // Effacé chez Meta : il redevient un brouillon à envoyer.
        meta.known.clear();
        manager(post(URL + "/refresh"), null)
                .andExpect(jsonPath("$.templates[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.templates[0].sentToMeta").value(false));
    }

    @Test
    void withdrawnThenRestored_andOnlyAnUnsentDraftIsDeleted() throws Exception {
        linked(ORG, "waba-a");
        long id = approved("À retirer");
        manager(delete(URL + "/" + id), null).andExpect(status().isConflict());
        manager(post(URL + "/" + id + "/withdraw"), null)
                .andExpect(jsonPath("$.status").value("INACTIVE"));
        meta.decide(read(id).getWhatsAppTemplateId(), "APPROVED", null);
        manager(post(URL + "/" + id + "/restore"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        long draft = draft("Brouillon");
        manager(delete(URL + "/" + draft), null).andExpect(status().isNoContent());
        assertThat(templates.findById(draft)).isEmpty();
    }

    @Test
    void textsMetaWouldRefuseAreExplained() throws Exception {
        long before = templates.count();
        for (String text :
                new String[] {
                    "",
                    "{{CLIENT_FIRST_NAME}}, bonjour",
                    "Bonjour {{CLIENT_FIRST_NAME}}.",
                    "Bonjour {{1}} à vous",
                    "Bonjour {{INCONNU}} à vous",
                    "Bonjour {{BOOKING_LINK}} à vous",
                    "x".repeat(1025)
                }) {
            manager(post(URL), write("Texte", "fr", text)).andExpect(status().isBadRequest());
        }
        manager(post(URL), write(" ", "fr", TEXT)).andExpect(status().isBadRequest());
        manager(post(URL), write("Texte", "en", TEXT)).andExpect(status().isBadRequest());
        Map<String, Object> noUse = write("Texte", "fr", TEXT);
        noUse.remove("category");
        manager(post(URL), noUse).andExpect(status().isBadRequest());
        assertThat(templates.count()).isEqualTo(before);
    }

    @Test
    void theOtherLanguageSharesNameAndUse() throws Exception {
        long id = draft("Bilingue");
        Map<String, Object> ar =
                write(null, "ar", "مرحبا {{CLIENT_FIRST_NAME}}، ننتظر وثائقكم من فضلكم.");
        ar.put("translationOf", id);
        JsonNode created = json(manager(post(URL), ar).andExpect(status().isCreated()));
        assertThat(created.get("name").asText()).isEqualTo("bilingue");
        assertThat(created.get("title").asText()).isEqualTo("Bilingue");
        manager(post(URL), ar).andExpect(status().isConflict());

        // Même titre : autre nom technique, jamais un mélange.
        assertThat(read(draft("Bilingue")).getName()).isEqualTo("bilingue_2");
    }

    @Test
    void anAutomaticTemplateKeepsItsParts() throws Exception {
        JsonNode fr =
                json(
                                manager(
                                                post(URL + "/prepare"),
                                                Map.of("name", "lead_acknowledgement"))
                                        .andExpect(status().isOk()))
                        .get(0);
        long id = fr.get("id").asLong();
        assertThat(fr.get("automatic").asBoolean()).isTrue();
        manager(put(URL + "/" + id), write(null, "fr", TEXT))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("gardez les mêmes parties")));
        manager(
                        put(URL + "/" + id),
                        write(
                                null,
                                "fr",
                                "Salam {{CLIENT_FIRST_NAME}}, « {{PROJECT}} » : {{AGENCY_NAME}} vous"
                                        + " rappelle."))
                .andExpect(status().isOk());
    }

    @Test
    void agentsAccountantsAndOtherAgenciesAreRefused() throws Exception {
        long id = draft("Réservé");
        for (String role : new String[] {"AGENT", "ACCOUNTANT"}) {
            as(ORG, role, get(URL), null).andExpect(status().isForbidden());
            as(ORG, role, post(URL), write("x", "fr", TEXT)).andExpect(status().isForbidden());
            as(ORG, role, put(URL + "/" + id), write("x", "fr", TEXT))
                    .andExpect(status().isForbidden());
            for (String action : new String[] {"/submit", "/withdraw", "/restore"}) {
                as(ORG, role, post(URL + "/" + id + action), null)
                        .andExpect(status().isForbidden());
            }
            as(ORG, role, post(URL + "/refresh"), null).andExpect(status().isForbidden());
            as(ORG, role, delete(URL + "/" + id), null).andExpect(status().isForbidden());
        }
        as(OTHER, "ADMIN", put(URL + "/" + id), write("x", "fr", TEXT))
                .andExpect(status().isNotFound());
        for (String action : new String[] {"/submit", "/withdraw", "/restore"}) {
            as(OTHER, "ADMIN", post(URL + "/" + id + action), null)
                    .andExpect(status().isNotFound());
        }
        as(OTHER, "ADMIN", delete(URL + "/" + id), null).andExpect(status().isNotFound());
        as(OTHER, "ADMIN", get(URL), null).andExpect(jsonPath("$.templates.length()").value(0));
        Map<String, Object> stolen = write(null, "ar", "مرحبا {{CLIENT_FIRST_NAME}}، شكرا لكم.");
        stolen.put("translationOf", id);
        as(OTHER, "ADMIN", post(URL), stolen).andExpect(status().isNotFound());
        assertThat(read(id).getStatus()).isEqualTo(TemplateStatus.DRAFT);
    }

    @Test
    void readOnlyAgencyKeepsReadingButCannotWrite() throws Exception {
        long id = draft("Lecture seule");
        agencies.readOnly(ORG);
        manager(post(URL + "/" + id + "/submit"), null).andExpect(status().isPaymentRequired());
        manager(get(URL), null).andExpect(status().isOk());
    }
}
