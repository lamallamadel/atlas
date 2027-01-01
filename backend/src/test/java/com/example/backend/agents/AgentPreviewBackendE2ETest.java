package com.example.backend.agents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.portal.assistant.PortalAssistantSettings;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.AuditEventRepository;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MessageRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-33, UC-AGT2 : essayer l'assistant du portail avant de l'allumer. L'administrateur et le
 * manager essaient, dans le mode et la langue choisis ; l'essai ne crée ni dossier, ni message, ni
 * consentement, et ne bouge aucun chiffre.
 *
 * <p>Cas sans objet pour cette route : rejouer deux fois (rien n'est écrit, il n'y a pas de doublon
 * possible) et « mes dossiers seulement » (la route est fermée à l'agent).
 */
@BackendE2ETest
class AgentPreviewBackendE2ETest extends BaseBackendE2ETest {

    private static final String URL = "/api/v1/agents";
    private static final String A = "ORG-AGT-ESSAI-A";
    private static final String B = "ORG-AGT-ESSAI-B";
    private static final String PLATFORM = "ORG-AGT-ESSAI-ATLAS";
    private static final String PHONE = "+212655443322";

    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private PortalAssistantSettings assistant;
    @Autowired private OrganizationRepository organizations;
    @Autowired private OrganizationSettingsRepository settings;
    @Autowired private DossierRepository dossiers;
    @Autowired private MessageRepository messages;
    @Autowired private OutboundMessageRepository outbound;
    @Autowired private ConsentementRepository consents;
    @Autowired private ActivityRepository activities;
    @Autowired private AuditEventRepository audit;

    @BeforeEach
    void agency() {
        agencies.active(A);
        agencies.active(B);
    }

    @AfterEach
    void switchOff() {
        assistant.setEnabled(false);
    }

    private Annonce annonce(String orgId, AnnonceStatus status, String title) {
        return testDataBuilder
                .annonceBuilder()
                .withOrgId(orgId)
                .withTitle(title)
                .withType(AnnonceType.SALE)
                .withStatus(status)
                .withCity("Tanger")
                .withPrice(new BigDecimal("1450000"))
                .withCurrency("MAD")
                .persist();
    }

    private static Map<String, Object> trial(String mode, String language) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("mode", mode);
        body.put("language", language);
        return body;
    }

    /** Un essai qui va jusqu'au passage de main sur cette annonce. */
    private static Map<String, Object> handoffTrial(Long annonceId) {
        Map<String, Object> body = trial("ATLAS", "fr");
        body.put("annonceId", annonceId);
        body.put("criteria", Map.of("transaction", "SALE", "city", "Tanger", "rooms", 3));
        body.put("steps", steps(annonceId));
        return body;
    }

    private static List<Map<String, Object>> steps(Long annonceId) {
        return List.of(
                Map.of("kind", "QUESTION", "annonceId", annonceId, "topic", "PRICE"),
                Map.of(
                        "kind",
                        "TEXT",
                        "annonceId",
                        annonceId,
                        "text",
                        "Le quartier est-il calme le soir ?"));
    }

    private ResultActions preview(String orgId, String key, Object body, String... roles)
            throws Exception {
        return mockMvc.perform(
                post(URL + "/" + key + "/preview")
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, "u-" + roles[0], roles))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private static ResultActions refused(ResultActions r, int status, String code)
            throws Exception {
        return r.andExpect(status().is(status))
                .andExpect(jsonPath("$.detail").value(containsString(code)));
    }

    private String screen(String orgId) throws Exception {
        return mockMvc.perform(
                        get(URL).header(TENANT_HEADER, orgId)
                                .with(asUser(orgId, "u-ADMIN", "ADMIN")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    /** Tout ce qu'un vrai passage de main, ou un réglage, laisserait dans la base. */
    private List<Long> written() {
        return List.of(
                dossiers.count(),
                messages.count(),
                outbound.count(),
                consents.count(),
                activities.count(),
                audit.count(),
                settings.count());
    }

    /**
     * CA-AGT-008 : un essai avec passage de main rend le texte que le serveur écrirait, et ne
     * laisse ni dossier, ni message, ni consentement ; les chiffres de l'écran n'ont pas bougé.
     */
    @Test
    void aTrialWithAHandoffWritesNothingAndMovesNoFigure() throws Exception {
        Annonce a = annonce(A, AnnonceStatus.PUBLISHED, "Appartement Malabata");
        String screenBefore = screen(A);
        List<Long> before = written();

        String text =
                objectMapper
                        .readTree(
                                preview(A, "portal", handoffTrial(a.getId()), "ADMIN")
                                        .andExpect(status().isOk())
                                        .andExpect(jsonPath("$.agent").value("PORTAL"))
                                        .andExpect(jsonPath("$.ai").value(false))
                                        .andExpect(
                                                jsonPath("$.handoff.publisher")
                                                        .value(containsString(A)))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .at("/handoff/text")
                        .asText();
        assertThat(text)
                .contains("au sujet de l'annonce « Appartement Malabata »")
                .contains("Le quartier est-il calme le soir ?");

        assertThat(written()).isEqualTo(before);
        assertThat(screen(A)).isEqualTo(screenBefore);

        // Le texte de l'essai est celui du vrai passage de main, mot pour mot : le visiteur qui
        // fait les mêmes choix laisse ce texte dans le dossier. L'agence allume d'abord son
        // assistant : éteint, il ne lui transmet personne (EX-AGT-039).
        assistant.setEnabled(true);
        mockMvc.perform(
                        put(URL + "/portal")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-ADMIN", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true}"))
                .andExpect(status().isOk());
        Map<String, Object> real = new LinkedHashMap<>(handoffTrial(a.getId()));
        real.remove("mode");
        real.put("name", "Visiteur Essai");
        real.put("phone", PHONE);
        real.put("consent", true);
        real.put("consentVersion", "ASSISTANT_CONTACT_V1");
        mockMvc.perform(
                        post("/api/v1/portal/assistant/handoff")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(real)))
                .andExpect(status().isCreated());
        List<Dossier> created =
                dossiers.findAll().stream().filter(d -> PHONE.equals(d.getLeadPhone())).toList();
        assertThat(created).hasSize(1);
        assertThat(created.get(0).getNotes()).contains(text);
    }

    /**
     * CA-AGT-063 : l'essai se fait dans le mode et la langue choisis. En mode domaine de l'agence,
     * il rend la clé de l'agence, et la recherche du portail limitée à cette clé ne rend que ses
     * annonces ; en mode portail commun, elle rend celles de toutes les agences.
     */
    @Test
    void theTrialRunsInTheChosenModeAndLanguage() throws Exception {
        annonce(A, AnnonceStatus.PUBLISHED, "Essai A : villa Cap Spartel");
        annonce(B, AnnonceStatus.PUBLISHED, "Essai B : riad de la médina");
        String key =
                organizations.findByOrgId(A).map(OrganizationEntity::getPublicKey).orElseThrow();

        preview(A, "portal", trial("AGENCY", "ar"), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("AGENCY"))
                .andExpect(jsonPath("$.language").value("ar"))
                .andExpect(jsonPath("$.agencyKey").value(key))
                .andExpect(jsonPath("$.agencyName").value(containsString(A)))
                .andExpect(jsonPath("$.handoff").value(nullValue()));
        preview(A, "portal", trial("ATLAS", "fr"), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("ATLAS"))
                .andExpect(jsonPath("$.language").value("fr"));

        // La recherche que l'essai lance depuis l'espace Pro, avec la session de l'agence.
        mockMvc.perform(
                        get("/api/v1/portal/annonces")
                                .param("agency", key)
                                .param("size", "50")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-ADMIN", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.content[*].title")
                                .value(hasItem("Essai A : villa Cap Spartel")))
                .andExpect(
                        jsonPath("$.content[*].title")
                                .value(not(hasItem("Essai B : riad de la médina"))));
        mockMvc.perform(
                        get("/api/v1/portal/annonces")
                                .param("q", "Essai")
                                .param("size", "50")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-ADMIN", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.content[*].title")
                                .value(hasItem("Essai A : villa Cap Spartel")))
                .andExpect(
                        jsonPath("$.content[*].title")
                                .value(hasItem("Essai B : riad de la médina")));
    }

    /**
     * EX-AGT-047 : l'essai parle comme le portail. L'arabe retiré des réglages, l'essai du domaine
     * de l'agence répond en français, même demandé en arabe ; celui du portail commun garde
     * l'arabe.
     */
    @Test
    void theTrialOnTheAgencyDomainSpeaksFrenchOnceArabicIsRemoved() throws Exception {
        mockMvc.perform(
                        put("/api/v1/agents/portal")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-ADMIN", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"settings\":{\"arabic\":false}}"))
                .andExpect(status().isOk());

        preview(A, "portal", trial("AGENCY", "ar"), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value("fr"));
        preview(A, "portal", trial("AGENCY", "fr"), "MANAGER")
                .andExpect(jsonPath("$.language").value("fr"));
        preview(A, "portal", trial("ATLAS", "ar"), "ADMIN")
                .andExpect(jsonPath("$.language").value("ar"));
    }

    /**
     * UC-AGT2 et R-AGT-25 : l'administrateur et le manager essaient ; l'agent, le comptable et le
     * propriétaire sont refusés ; l'équipe Atlas n'essaie pas, ni en accès support ni chez elle.
     */
    @Test
    void onlyTheAdminAndTheManagerTry() throws Exception {
        Annonce a = annonce(A, AnnonceStatus.PUBLISHED, "Appartement Malabata");
        List<Long> before = written();

        preview(A, "portal", handoffTrial(a.getId()), "MANAGER")
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.handoff.text").value(containsString("Appartement Malabata")));
        for (String role : List.of("AGENT", "ACCOUNTANT", "OWNER")) {
            preview(A, "portal", trial("ATLAS", "fr"), role).andExpect(status().isForbidden());
        }

        agencies.agency(PLATFORM);
        String[] atlas = {"SUPER_ADMIN", "ADMIN"};
        atlasPreview(A)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUPPORT_ACCESS_REQUIRED"));
        long auditBefore = audit.count();
        mockMvc.perform(
                        post("/api/v1/admin/support-access")
                                .header(TENANT_HEADER, PLATFORM)
                                .with(asUser(PLATFORM, "atlas-1", "SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                Map.of(
                                                        "orgId",
                                                        A,
                                                        "reason",
                                                        "Vérifier l'essai de l'assistant avec"
                                                                + " l'agence"))))
                .andExpect(status().is2xxSuccessful());
        long supportAudit = audit.count() - auditBefore;
        atlasPreview(A)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUPPORT_READ_ONLY"));
        refused(
                mockMvc.perform(
                        post(URL + "/portal/preview")
                                .header(TENANT_HEADER, PLATFORM)
                                .with(asUser(PLATFORM, "atlas-1", atlas))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(trial("ATLAS", "fr")))),
                403,
                "AGENT_PREVIEW_AGENCY_ONLY");

        // Seul l'accès support lui-même a laissé une trace ; aucun essai n'en laisse.
        List<Long> after = written();
        assertThat(after.get(5) - before.get(5)).isEqualTo(supportAudit);
        assertThat(after.subList(0, 5)).isEqualTo(before.subList(0, 5));
    }

    private ResultActions atlasPreview(String orgId) throws Exception {
        return mockMvc.perform(
                post(URL + "/portal/preview")
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(PLATFORM, "atlas-1", "SUPER_ADMIN", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(trial("ATLAS", "fr"))));
    }

    /**
     * 400, 404 et 409 : un mode, une langue ou une étape invalides, un agent IA inconnu ou sans
     * essai, l'annonce d'une autre agence ou une annonce non publiée. Aucun ne rend de texte.
     */
    @Test
    void anInvalidTrialIsRefused() throws Exception {
        Annonce own = annonce(A, AnnonceStatus.PUBLISHED, "Appartement Malabata");
        Annonce draft = annonce(A, AnnonceStatus.DRAFT, "Brouillon");
        Annonce other = annonce(B, AnnonceStatus.PUBLISHED, "Riad de la médina");
        List<Long> before = written();

        refused(preview(A, "inconnu", trial("ATLAS", "fr"), "ADMIN"), 404, "AGENT_UNKNOWN");
        for (String key : List.of("follow_up", "valuation", "syndication")) {
            refused(
                    preview(A, key, trial("ATLAS", "fr"), "ADMIN"),
                    409,
                    "AGENT_PREVIEW_UNAVAILABLE");
        }
        refused(preview(A, "portal", trial("VITRINE", "fr"), "ADMIN"), 400, "AGENT_PREVIEW");
        refused(preview(A, "portal", trial("ATLAS", "en"), "ADMIN"), 400, "AGENT_PREVIEW");
        refused(preview(A, "portal", Map.of(), "ADMIN"), 400, "AGENT_PREVIEW");

        Map<String, Object> longText = handoffTrial(own.getId());
        longText.put(
                "steps",
                List.of(Map.of("kind", "TEXT", "annonceId", own.getId(), "text", "x".repeat(601))));
        preview(A, "portal", longText, "ADMIN").andExpect(status().isBadRequest());
        Map<String, Object> unknownTopic = handoffTrial(own.getId());
        unknownTopic.put(
                "steps",
                List.of(Map.of("kind", "QUESTION", "annonceId", own.getId(), "topic", "REMISE")));
        preview(A, "portal", unknownTopic, "ADMIN").andExpect(status().isBadRequest());

        // L'annonce d'une autre agence : ce que lirait son dossier ne regarde pas celle qui essaie.
        refused(
                preview(A, "portal", handoffTrial(other.getId()), "ADMIN"),
                404,
                "ANNONCE_NOT_FOUND");
        refused(
                preview(A, "portal", handoffTrial(draft.getId()), "ADMIN"),
                404,
                "ANNONCE_NOT_FOUND");
        refused(
                preview(A, "portal", handoffTrial(987_654_321L), "ADMIN"),
                404,
                "ANNONCE_NOT_FOUND");
        preview(B, "portal", handoffTrial(other.getId()), "ADMIN").andExpect(status().isOk());

        assertThat(written()).isEqualTo(before);
    }

    /** CA-AGT-057 : module de l'assistant du portail coupé, l'essai est refusé. */
    @Test
    void aClosedModuleRefusesTheTrial() throws Exception {
        agencies.moduleOff(A, AgentKey.PORTAL.feature());
        try {
            refused(preview(A, "portal", trial("ATLAS", "fr"), "ADMIN"), 403, "FEATURE_DISABLED");
            refused(preview(A, "portal", trial("ATLAS", "fr"), "MANAGER"), 403, "FEATURE_DISABLED");
        } finally {
            agencies.moduleOn(A, AgentKey.PORTAL.feature());
        }
    }

    /**
     * L'essai est une lecture : une agence en lecture seule le garde, alors qu'allumer lui est
     * refusé (402). Une agence suspendue n'a plus d'écran, donc plus d'essai.
     */
    @Test
    void aReadOnlyAgencyStillTriesASuspendedOneDoesNot() throws Exception {
        agencies.readOnly(A);
        try {
            preview(A, "portal", trial("AGENCY", "fr"), "ADMIN").andExpect(status().isOk());
            refused(
                    mockMvc.perform(
                            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                                            URL + "/portal")
                                    .header(TENANT_HEADER, A)
                                    .with(asUser(A, "u-ADMIN", "ADMIN"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"enabled\":true}")),
                    402,
                    "SUBSCRIPTION_READ_ONLY");
        } finally {
            agencies.active(A);
        }

        OrganizationEntity org = organizations.findByOrgId(B).orElseThrow();
        org.setSuspendedAt(LocalDateTime.now());
        organizations.saveAndFlush(org);
        preview(B, "portal", trial("ATLAS", "fr"), "ADMIN")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORG_SUSPENDED"));
    }
}
