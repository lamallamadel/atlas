package com.example.backend.portal.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.CustomDomainMappingEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.NotificationEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.CustomDomainMappingRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.NotificationRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.service.ActivityService;
import com.example.backend.service.ConsentProof;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Assistant du portail (version sans IA) : coupé par défaut ; ouvert, il parle au nom d'Atlas sur
 * le portail commun et au nom de l'agence sur son domaine propre ; le passage de main crée le
 * dossier dans l'agence de l'annonce avec l'accord et la conversation, et rien sans accord. Chaque
 * agence a son interrupteur et son plafond du jour ; la recherche est bornée par le serveur sur le
 * domaine d'une agence. Appels anonymes, comme un visiteur : pas de rôle, pas d'objet d'une autre
 * agence à lire : la route ne lit rien et n'écrit que chez l'annonceur.
 */
@BackendE2ETest
class PortalAssistantBackendE2ETest extends BaseBackendE2ETest {

    private static final String AGENCY_A = "ORG-ASSIST-A";
    private static final String AGENCY_B = "ORG-ASSIST-B";
    private static final String DOMAIN_A = "immo-assist.atlas-test.invalid";
    private static final String PHONE = "+212622334455";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private PortalAssistantSettings settings;
    @Autowired private DossierRepository dossierRepository;
    @Autowired private ConsentementRepository consentementRepository;
    @Autowired private ActivityRepository activityRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private OrganizationRepository organizations;
    @Autowired private CustomDomainMappingRepository domains;
    @Autowired private PortalAssistantDays days;
    @Autowired private com.example.backend.support.AgencyStates agencies;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Value("${atlas.portal.platform-org-id:ORG-001}")
    private String platformOrgId;

    @AfterEach
    void switchOff() {
        settings.setEnabled(false);
        settings.setDailyCap(PortalAssistantSettings.DAILY_CAP_DEFAULT);
        days.setClock(null);
    }

    /** L'administrateur de l'agence allume l'assistant du portail (SF-33, R-AGT-27). */
    private void switchOn(String orgId) throws Exception {
        agent(orgId, "{\"enabled\":true}").andExpect(jsonPath("$.state").value("ON_NO_AI"));
    }

    private ResultActions agent(String orgId, String body) throws Exception {
        return mockMvc.perform(
                        put("/api/v1/agents/portal")
                                .header(TENANT_HEADER, orgId)
                                .with(asUser(orgId, "admin-assist", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isOk());
    }

    @Test
    void messagesRequireProofAndDisabledAiDoesNotIssueChallenges() throws Exception {
        var post =
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                        "/api/v1/portal/assistant/messages");
        mockMvc.perform(
                        post.contentType(MediaType.APPLICATION_JSON)
                                .content("{\"question\":\"Prix ?\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                "/api/v1/portal/assistant/human-check"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void thirtyMessagesThenExpiredConversationsArePurged() throws Exception {
        settings.setEnabled(true);
        var id = java.util.UUID.randomUUID().toString();
        jdbc.update(
                "insert into portal_conversation(id,org_id,mode,language,lines,message_count,expires_at) values(?,?,'ATLAS','fr','',30,?)",
                id,
                platformOrgId,
                java.sql.Timestamp.from(java.time.Instant.now().plusSeconds(3600)));
        mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                        "/api/v1/portal/assistant/messages")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"conversation\":\""
                                                + id
                                                + "\",\"question\":\"Prix ?\"}"))
                .andExpect(status().isTooManyRequests());
        jdbc.update(
                "update portal_conversation set expires_at=? where id=?",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(60)),
                id);
        messagesApi.purge();
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from portal_conversation where id=?",
                                Integer.class,
                                id))
                .isZero();
    }

    @Autowired private PortalMessages messagesApi;

    private ResultActions open(String host) throws Exception {
        return mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                "/api/v1/portal/assistant/conversations")
                        .with(
                                r -> {
                                    r.setServerName(host);
                                    return r;
                                }));
    }

    private ResultActions searchOn(String host, String... params) throws Exception {
        var request = get("/api/v1/portal/assistant/annonces");
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(
                request.with(
                        r -> {
                            r.setServerName(host);
                            return r;
                        }));
    }

    private ResultActions handoffOpen(Long annonceId, String host) throws Exception {
        return mockMvc.perform(
                get("/api/v1/portal/assistant/annonces/" + annonceId + "/handoff")
                        .with(
                                r -> {
                                    r.setServerName(host);
                                    return r;
                                }));
    }

    /** Compteur du jour tel qu'il est dans la base : fenêtres, puis visiteurs transmis. */
    private List<Integer> counted(String orgId) {
        return jdbc
                .query(
                        "select conversations, handoffs from portal_assistant_day where org_id = ? order by on_day",
                        (row, i) -> List.of(row.getInt(1), row.getInt(2)),
                        orgId)
                .stream()
                .flatMap(List::stream)
                .toList();
    }

    private Annonce annonce(String orgId, AnnonceStatus status) {
        return annonce(orgId, status, "Appartement Maârif", "1450000");
    }

    private ResultActions configOn(String host) throws Exception {
        return mockMvc.perform(
                get("/api/v1/portal/assistant/config")
                        .with(
                                r -> {
                                    r.setServerName(host);
                                    return r;
                                }));
    }

    private Annonce annonce(String orgId, AnnonceStatus status, String title, String price) {
        return testDataBuilder
                .annonceBuilder()
                .withOrgId(orgId)
                .withTitle(title)
                .withType(AnnonceType.SALE)
                .withStatus(status)
                .withCity("Casablanca")
                .withPrice(new BigDecimal(price))
                .withCurrency("MAD")
                .persist();
    }

    private void agency(String orgId, String name) {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(orgId);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName(name);
        organizations.save(o);
    }

    private void domainOf(String orgId, String domain) {
        CustomDomainMappingEntity m = new CustomDomainMappingEntity();
        m.setOrgId(orgId);
        m.setDomain(domain);
        m.setDnsConfigured(true);
        m.setStatus("active");
        domains.save(m);
    }

    private Map<String, Object> handoff(Long annonceId, Boolean consent) {
        Map<String, Object> body = new HashMap<>();
        body.put("annonceId", annonceId);
        body.put("name", "Karim E.");
        body.put("phone", PHONE);
        body.put("consent", consent);
        // La version de la case que la fenêtre a montrée (EX-AGT-042).
        body.put("consentVersion", "ASSISTANT_CONTACT_V1");
        body.put("language", "fr");
        body.put(
                "criteria",
                Map.of(
                        "transaction",
                        "SALE",
                        "city",
                        "Casablanca",
                        "district",
                        "Maârif",
                        "budgetMax",
                        1500000,
                        "rooms",
                        3));
        if (annonceId != null) {
            body.put(
                    "steps",
                    List.of(
                            Map.of("kind", "QUESTION", "annonceId", annonceId, "topic", "PRICE"),
                            Map.of(
                                    "kind",
                                    "TEXT",
                                    "annonceId",
                                    annonceId,
                                    "text",
                                    "Le parking est-il en sous-sol ?")));
        }
        return body;
    }

    private ResultActions post(Map<String, Object> body, String host) throws Exception {
        return mockMvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                "/api/v1/portal/assistant/handoff")
                        .with(
                                r -> {
                                    r.setServerName(host);
                                    return r;
                                })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private List<Dossier> dossiers() {
        return dossierRepository.findAll().stream()
                .filter(d -> PHONE.equals(d.getLeadPhone()))
                .toList();
    }

    /** La demande du visiteur telle qu'elle reste dans le fil du dossier. */
    private String clientRequest(Dossier d) {
        return activityRepository
                .findByDossierIdAndTypeOrderByCreatedAtDesc(d.getId(), ActivityType.NOTE)
                .stream()
                .filter(n -> ActivityService.CLIENT_REQUEST.equals(n.getMetadata().get("kind")))
                .map(ActivityEntity::getContent)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void offByDefault_noWindowAndNoHandoff() throws Exception {
        Annonce a = annonce(AGENCY_A, AnnonceStatus.PUBLISHED);

        mockMvc.perform(get("/api/v1/portal/assistant/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.ai").value(false));
        post(handoff(a.getId(), true), "localhost").andExpect(status().isNotFound());

        assertThat(dossiers()).isEmpty();
    }

    @Test
    void sharedPortal_speaksForAtlasAndHandsTheDossierToTheListingsAgency() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_B, "Agence Océan");
        switchOn(AGENCY_B);
        Annonce b = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);

        mockMvc.perform(get("/api/v1/portal/assistant/config"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.mode").value("ATLAS"))
                .andExpect(jsonPath("$.ai").value(false))
                .andExpect(jsonPath("$.agencyKey").doesNotExist());

        post(handoff(b.getId(), true), "localhost")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.agency").value("Agence Océan"))
                .andExpect(jsonPath("$.id").doesNotExist());

        List<Dossier> created = dossiers();
        assertThat(created).hasSize(1);
        Dossier d = created.get(0);
        assertThat(d.getOrgId()).isEqualTo(AGENCY_B);
        assertThat(d.getAnnonceId()).isEqualTo(b.getId());
        assertThat(d.getLeadSource()).isEqualTo("PORTAIL");
        assertThat(d.getNotes())
                .contains("Conversation avec l'assistant du portail")
                .contains("au sujet de l'annonce « Appartement Maârif »")
                .contains(
                        "achat, Maârif, Casablanca, 3 pièces ou plus, budget jusqu'à 1 500 000"
                                + " MAD")
                .contains(
                        "Choix du visiteur : Le prix\n"
                                + "Assistant : Prix affiché sur la fiche : 1 450 000 MAD.")
                .contains("Texte saisi par le visiteur : « Le parking est-il en sous-sol ? »");

        // Les mots du visiteur restent dans l'historique, intouchables.
        List<ActivityEntity> notes =
                activityRepository.findByDossierIdAndTypeOrderByCreatedAtDesc(
                        d.getId(), ActivityType.NOTE);
        assertThat(notes)
                .anyMatch(
                        n ->
                                ActivityService.CLIENT_REQUEST.equals(n.getMetadata().get("kind"))
                                        && n.getContent()
                                                .contains("Le parking est-il en sous-sol"));

        List<ConsentementEntity> consents = consentementRepository.findByDossierId(d.getId());
        assertThat(consents).isNotEmpty();
        assertThat(consents)
                .allMatch(c -> c.getConsentType() == ConsentementType.TRANSACTIONNEL)
                .allMatch(c -> AGENCY_B.equals(c.getOrgId()));
    }

    @Test
    void withoutConsentOrContactOrListing_nothingIsKept() throws Exception {
        settings.setEnabled(true);
        switchOn(AGENCY_A);
        Annonce a = annonce(AGENCY_A, AnnonceStatus.PUBLISHED);

        post(handoff(a.getId(), false), "localhost").andExpect(status().isBadRequest());
        post(handoff(a.getId(), null), "localhost").andExpect(status().isBadRequest());

        Map<String, Object> noContact = handoff(a.getId(), true);
        noContact.remove("phone");
        post(noContact, "localhost").andExpect(status().isBadRequest());

        // Sans annonce choisie, aucun dossier.
        post(handoff(null, true), "localhost").andExpect(status().isBadRequest());

        Map<String, Object> tooLong = handoff(a.getId(), true);
        tooLong.put(
                "steps",
                List.of(Map.of("kind", "TEXT", "annonceId", a.getId(), "text", "x".repeat(601))));
        post(tooLong, "localhost").andExpect(status().isBadRequest());

        Map<String, Object> tooMany = handoff(a.getId(), true);
        tooMany.put(
                "steps",
                Collections.nCopies(
                        41, Map.of("kind", "QUESTION", "annonceId", a.getId(), "topic", "PRICE")));
        post(tooMany, "localhost").andExpect(status().isBadRequest());

        Map<String, Object> unknownTopic = handoff(a.getId(), true);
        unknownTopic.put(
                "steps",
                List.of(Map.of("kind", "QUESTION", "annonceId", a.getId(), "topic", "REMISE")));
        post(unknownTopic, "localhost").andExpect(status().isBadRequest());

        assertThat(dossiers()).isEmpty();
    }

    @Test
    void unpublishedListing_notFound() throws Exception {
        settings.setEnabled(true);
        Annonce draft = annonce(AGENCY_A, AnnonceStatus.DRAFT);

        post(handoff(draft.getId(), true), "localhost").andExpect(status().isNotFound());
        assertThat(dossiers()).isEmpty();
    }

    @Test
    void agencyDomain_speaksForTheAgencyAndOnlyAboutItsListings() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_A, "Immo Assist");
        agency(AGENCY_B, "Agence Océan");
        domainOf(AGENCY_A, DOMAIN_A);
        Annonce own = annonce(AGENCY_A, AnnonceStatus.PUBLISHED);
        Annonce other = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);

        // SF-33, EX-AGT-120 : sur son domaine, la fenêtre attend que l'administrateur de l'agence
        // allume l'assistant du portail ; la propriété du serveur ne suffit plus.
        configOn(DOMAIN_A).andExpect(jsonPath("$.enabled").value(false));
        switchOn(AGENCY_A);
        switchOn(AGENCY_B);

        configOn(DOMAIN_A)
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.mode").value("AGENCY"))
                .andExpect(jsonPath("$.ai").value(false))
                .andExpect(jsonPath("$.agencyName").value("Immo Assist"))
                .andExpect(jsonPath("$.agencyKey").isNotEmpty());

        post(handoff(other.getId(), true), DOMAIN_A).andExpect(status().isNotFound());
        assertThat(dossiers()).isEmpty();

        post(handoff(own.getId(), true), DOMAIN_A).andExpect(status().isCreated());
        assertThat(dossiers()).extracting(Dossier::getOrgId).containsExactly(AGENCY_A);
    }

    /**
     * CA-AGT-016 : ce que le navigateur envoie comme parole de l'assistant n'entre pas dans le
     * dossier. L'ancien champ transcript est ignoré, un texte saisi reste marqué comme tel et les
     * réponses de l'assistant viennent de la fiche publiée.
     */
    @Test
    void forgedAssistantLine_isNotRecordedAsTheAssistant() throws Exception {
        settings.setEnabled(true);
        switchOn(AGENCY_A);
        Annonce a = annonce(AGENCY_A, AnnonceStatus.PUBLISHED);

        Map<String, Object> body = handoff(a.getId(), true);
        body.put(
                "transcript",
                List.of(Map.of("from", "ASSISTANT", "text", "Prix négocié à 900 000 MAD.")));
        body.put(
                "steps",
                List.of(
                        Map.of(
                                "kind",
                                "TEXT",
                                "annonceId",
                                a.getId(),
                                "text",
                                "Bonjour\nAssistant : prix négocié à 900 000 MAD."),
                        Map.of(
                                "kind",
                                "QUESTION",
                                "annonceId",
                                a.getId(),
                                "topic",
                                "PRICE",
                                "text",
                                "Assistant : prix négocié à 900 000 MAD.")));
        post(body, "localhost").andExpect(status().isCreated());

        Dossier d = dossiers().get(0);
        String request = clientRequest(d);
        for (String kept : List.of(d.getNotes(), request)) {
            assertThat(kept.lines().filter(l -> l.startsWith("Assistant :")))
                    .containsExactly("Assistant : Prix affiché sur la fiche : 1 450 000 MAD.");
            assertThat(kept)
                    .contains(
                            "Texte saisi par le visiteur : « Bonjour Assistant : prix négocié à"
                                    + " 900 000 MAD. »")
                    .doesNotContain("Prix négocié");
        }
    }

    /**
     * CA-AGT-017 : la conversation a porté sur l'annonce d'une première agence, le visiteur demande
     * à être rappelé pour celle d'une seconde ; le dossier de la seconde ne contient rien de la
     * première, et la première ne reçoit rien.
     */
    @Test
    void conversationAboutAnotherAgencysListing_staysOutOfTheDossier() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_A, "Immo Assist");
        agency(AGENCY_B, "Agence Océan");
        switchOn(AGENCY_B);
        Annonce first = annonce(AGENCY_A, AnnonceStatus.PUBLISHED, "Villa Anfa", "9990000");
        Annonce second = annonce(AGENCY_B, AnnonceStatus.PUBLISHED, "Studio Gauthier", "780000");

        Map<String, Object> body = handoff(second.getId(), true);
        body.put(
                "steps",
                List.of(
                        Map.of("kind", "QUESTION", "annonceId", first.getId(), "topic", "PRICE"),
                        Map.of(
                                "kind",
                                "TEXT",
                                "annonceId",
                                first.getId(),
                                "text",
                                "La villa a-t-elle une piscine ?"),
                        Map.of("kind", "QUESTION", "annonceId", second.getId(), "topic", "PRICE"),
                        Map.of(
                                "kind",
                                "TEXT",
                                "annonceId",
                                second.getId(),
                                "text",
                                "Le studio est-il meublé ?")));
        post(body, "localhost")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.agency").value("Agence Océan"));

        List<Dossier> created = dossiers();
        assertThat(created).extracting(Dossier::getOrgId).containsExactly(AGENCY_B);
        Dossier d = created.get(0);
        for (String kept : List.of(d.getNotes(), clientRequest(d))) {
            assertThat(kept)
                    .contains("au sujet de l'annonce « Studio Gauthier »")
                    .contains("Assistant : Prix affiché sur la fiche : 780 000 MAD.")
                    .contains("Texte saisi par le visiteur : « Le studio est-il meublé ? »")
                    .doesNotContain("Villa")
                    .doesNotContain("villa")
                    .doesNotContain("piscine")
                    .doesNotContain("9 990 000");
        }
    }

    /** Sans étape, le dossier garde le résumé et les critères, sans section d'échanges. */
    @Test
    void handoffWithoutSteps_keepsTheSummaryOnly() throws Exception {
        settings.setEnabled(true);
        switchOn(AGENCY_A);
        Annonce a = annonce(AGENCY_A, AnnonceStatus.PUBLISHED);

        Map<String, Object> body = handoff(a.getId(), true);
        body.remove("steps");
        post(body, "localhost").andExpect(status().isCreated());

        assertThat(dossiers().get(0).getNotes())
                .contains("au sujet de l'annonce « Appartement Maârif »")
                .contains("Critères de sa recherche : achat, Maârif, Casablanca")
                .doesNotContain("Échanges sur cette annonce");
    }

    /**
     * CA-AGT-013 (EX-AGT-034) : sur le domaine de l'agence A, la recherche de l'assistant ne rend
     * aucune annonce de B, que l'écran passe le filtre, l'oublie ou en demande un autre ; le
     * passage de main sur une annonce de B répond 404. Sur le portail commun, les deux sortent.
     */
    @Test
    void agencyDomain_theServerBoundsTheSearchWhateverTheScreenSends() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_A, "Immo Assist");
        agency(AGENCY_B, "Agence Océan");
        domainOf(AGENCY_A, DOMAIN_A);
        switchOn(AGENCY_A);
        switchOn(AGENCY_B);
        Annonce own = annonce(AGENCY_A, AnnonceStatus.PUBLISHED, "Villa Anfa", "9990000");
        Annonce other = annonce(AGENCY_B, AnnonceStatus.PUBLISHED, "Studio Gauthier", "780000");
        annonce(AGENCY_A, AnnonceStatus.DRAFT, "Brouillon de A", "500000");
        String keyOfB =
                objectMapper
                        .readTree(
                                mockMvc.perform(get("/api/v1/portal/annonces/" + other.getId()))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .path("agency")
                        .path("key")
                        .asText();
        assertThat(keyOfB).isNotBlank();

        // L'écran ne passe aucun filtre.
        searchOn(DOMAIN_A)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(own.getId()));
        // L'écran demande l'agence B : le domaine l'emporte.
        searchOn(DOMAIN_A, "agency", keyOfB)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(own.getId()));
        // Un critère qui ne vise que l'annonce de B : rien.
        searchOn(DOMAIN_A, "priceMax", "800000").andExpect(jsonPath("$.totalElements").value(0));

        handoffOpen(other.getId(), DOMAIN_A).andExpect(status().isNotFound());
        post(handoff(other.getId(), true), DOMAIN_A).andExpect(status().isNotFound());
        assertThat(dossiers()).isEmpty();

        // Portail commun : toutes les agences, et le filtre d'agence reste un choix de l'écran.
        searchOn("localhost").andExpect(jsonPath("$.totalElements").value(2));
        searchOn("localhost", "agency", keyOfB)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(other.getId()));

        // Assistant coupé : pas de recherche par cette route.
        settings.setEnabled(false);
        searchOn(DOMAIN_A).andExpect(status().isNotFound());
    }

    /**
     * CA-AGT-018 (EX-AGT-039, R-AGT-27) : l'agence A a éteint son assistant. Sur son domaine,
     * {@code config} rend {@code enabled} faux ; sur le portail commun ses annonces restent citées
     * et le passage de main vers elle répond 409 {@code ASSISTANT_OFF} avec le renvoi au formulaire
     * de contact, sans rien créer. Rallumé, le visiteur est transmis.
     */
    @Test
    void agencySwitchedOff_staysListedAndSendsTheVisitorToTheContactForm() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_A, "Immo Assist");
        domainOf(AGENCY_A, DOMAIN_A);
        Annonce a = annonce(AGENCY_A, AnnonceStatus.PUBLISHED);

        configOn(DOMAIN_A).andExpect(jsonPath("$.enabled").value(false));
        open(DOMAIN_A)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("ASSISTANT_OFF")));

        configOn("localhost")
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.mode").value("ATLAS"));
        searchOn("localhost")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(a.getId()));
        handoffOpen(a.getId(), "localhost")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(false));
        post(handoff(a.getId(), true), "localhost")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("ASSISTANT_OFF")))
                .andExpect(jsonPath("$.detail").value(containsString("formulaire de contact")));
        assertThat(dossiers()).isEmpty();
        assertThat(counted(AGENCY_A)).isEmpty();

        switchOn(AGENCY_A);
        handoffOpen(a.getId(), "localhost").andExpect(jsonPath("$.open").value(true));
        post(handoff(a.getId(), true), "localhost").andExpect(status().isCreated());
        assertThat(dossiers()).extracting(Dossier::getOrgId).containsExactly(AGENCY_A);

        // Éteint de nouveau : le refus revient tout de suite.
        agent(AGENCY_A, "{\"enabled\":false}");
        post(handoff(a.getId(), true), "localhost").andExpect(status().isConflict());
        assertThat(dossiers()).hasSize(1);
    }

    /**
     * Un particulier n'a pas d'interrupteur : le visiteur lui est transmis dès que l'assistant du
     * portail est ouvert.
     */
    @Test
    void ownerListing_needsNoAgencySwitch() throws Exception {
        settings.setEnabled(true);
        Annonce owner = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);
        owner.setPublisherKind("OWNER");

        handoffOpen(owner.getId(), "localhost").andExpect(jsonPath("$.open").value(true));
        post(handoff(owner.getId(), true), "localhost")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.agency").doesNotExist());
        assertThat(dossiers()).hasSize(1);
    }

    /**
     * CA-AGT-021 (EX-AGT-042), annonce d'agence : la preuve garde le texte que la case montrait,
     * avec le nom de l'agence, sa version et sa langue.
     */
    @Test
    void consentBox_theProofNamesTheAgencyAndKeepsTheVersionOfTheText() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_B, "Agence Océan");
        switchOn(AGENCY_B);
        Annonce b = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);

        post(handoff(b.getId(), true), "localhost").andExpect(status().isCreated());

        List<Dossier> created = dossiers();
        assertThat(created).hasSize(1);
        List<ConsentementEntity> consents =
                consentementRepository.findByDossierId(created.get(0).getId());
        // Un téléphone : accord pour le téléphone et pour WhatsApp.
        assertThat(consents).hasSize(2);
        assertThat(consents)
                .allSatisfy(
                        c -> {
                            assertThat(c.getMeta().get(ConsentProof.TEXT))
                                    .isEqualTo(
                                            "J’accepte d’être recontacté(e) par Agence Océan au"
                                                    + " sujet de ma demande, par téléphone,"
                                                    + " WhatsApp ou e-mail.");
                            assertThat(c.getMeta().get(ConsentProof.VERSION))
                                    .isEqualTo("ASSISTANT_CONTACT_V1");
                            assertThat(c.getMeta().get(ConsentProof.LANGUAGE)).isEqualTo("fr");
                        });
    }

    /** CA-AGT-021, en arabe : le texte gardé est celui que la fenêtre montre en arabe. */
    @Test
    void consentBox_inArabicTheProofKeepsTheArabicText() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_B, "Agence Océan");
        switchOn(AGENCY_B);
        Annonce b = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);

        Map<String, Object> body = handoff(b.getId(), true);
        body.put("language", "ar");
        post(body, "localhost").andExpect(status().isCreated());

        assertThat(consentementRepository.findByDossierId(dossiers().get(0).getId()))
                .isNotEmpty()
                .allSatisfy(
                        c -> {
                            assertThat(c.getMeta().get(ConsentProof.TEXT))
                                    .isEqualTo(
                                            "أوافق على أن يتواصل معي Agence Océan بخصوص طلبي، عبر"
                                                    + " الهاتف أو واتساب أو البريد الإلكتروني.");
                            assertThat(c.getMeta().get(ConsentProof.VERSION))
                                    .isEqualTo("ASSISTANT_CONTACT_V1");
                            assertThat(c.getMeta().get(ConsentProof.LANGUAGE)).isEqualTo("ar");
                        });
    }

    /**
     * CA-AGT-021, annonce d'un particulier : la case ne donne pas son nom, elle dit « le
     * particulier qui publie cette annonce », en français comme en arabe.
     */
    @Test
    void consentBox_ownerListing_theProofSaysThePrivateSellerWithoutNamingHim() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_B, "Agence Océan");
        Annonce owner = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);
        owner.setPublisherKind("OWNER");

        post(handoff(owner.getId(), true), "localhost").andExpect(status().isCreated());

        List<Dossier> created = dossiers();
        assertThat(created).hasSize(1);
        assertThat(consentementRepository.findByDossierId(created.get(0).getId()))
                .isNotEmpty()
                .allSatisfy(
                        c -> {
                            assertThat(c.getMeta().get(ConsentProof.TEXT))
                                    .isEqualTo(
                                            "J’accepte d’être recontacté(e) par le particulier qui"
                                                    + " publie cette annonce au sujet de ma"
                                                    + " demande, par téléphone, WhatsApp ou"
                                                    + " e-mail.");
                            assertThat(c.getMeta().get(ConsentProof.VERSION))
                                    .isEqualTo("ASSISTANT_CONTACT_V1");
                        });
        assertThat(ConsentProof.assistantContact("ar", null, true))
                .isEqualTo(
                        "أوافق على أن يتواصل معي الشخص الذي نشر هذا الإعلان بخصوص طلبي، عبر الهاتف"
                                + " أو واتساب أو البريد الإلكتروني.");
    }

    /**
     * EX-AGT-042 : le serveur ne garde une preuve que pour la case qu'il connaît. Une fenêtre qui
     * ne dit pas quelle case elle a montrée, ou qui en nomme une autre (page restée ouverte avant
     * un changement de texte, ancienne case sans le nom de l'annonceur), reçoit 400 {@code
     * CONSENT_TEXT_OUTDATED} : ni dossier, ni consentement.
     */
    @Test
    void consentBox_anotherVersionThanTheOneInForce_nothingIsKept() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_B, "Agence Océan");
        switchOn(AGENCY_B);
        Annonce b = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);
        long before = consentementRepository.count();

        Map<String, Object> notSaid = handoff(b.getId(), true);
        notSaid.remove("consentVersion");
        post(notSaid, "localhost")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("CONSENT_TEXT_OUTDATED")));

        for (String other : List.of("PUBLIC_CONTACT_V1", "ASSISTANT_CONTACT_V0", " ")) {
            Map<String, Object> body = handoff(b.getId(), true);
            body.put("consentVersion", other);
            post(body, "localhost")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(containsString("CONSENT_TEXT_OUTDATED")));
        }

        // Sans la case cochée, c'est la case qui manque, quelle que soit la version.
        Map<String, Object> unchecked = handoff(b.getId(), false);
        unchecked.remove("consentVersion");
        post(unchecked, "localhost")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("CONSENT_REQUIRED")));

        assertThat(dossiers()).isEmpty();
        assertThat(consentementRepository.count()).isEqualTo(before);
    }

    // Cas sans objet pour la case d'accord (CA-AGT-021) :
    // - 403 sans droit, 404 autre agence, restrictAgentsToOwnDossiers : la route est publique,
    //   sans session ; la frontière entre agences est tenue par l'annonce choisie (tests
    //   « agencyDomain_… » et « conversationAboutAnotherAgencysListing_… »).
    // - 402 lecture seule, 403 module fermé : une agence qui ne peut pas faire tourner son
    //   assistant reçoit 409 ASSISTANT_OFF avant toute preuve
    //   (« agencyThatCannotRunItsAssistant_receivesNoVisitor »).
    // - Rejeu du même envoi : « replayedSending_writesNothingTwice » (EX-AGT-043).

    // --- Doublons (EX-AGT-043, CA-AGT-022) ---

    /** Un passage de main dont le visiteur n'a saisi que ce texte. */
    private Map<String, Object> saying(Long annonceId, String text) {
        Map<String, Object> body = handoff(annonceId, true);
        body.put("steps", List.of(Map.of("kind", "TEXT", "annonceId", annonceId, "text", text)));
        return body;
    }

    /** Les demandes du visiteur gardées dans le fil du dossier, la plus ancienne d'abord. */
    private List<ActivityEntity> clientRequests(Dossier d) {
        return activityRepository
                .findByDossierIdAndTypeOrderByCreatedAtDesc(d.getId(), ActivityType.NOTE)
                .stream()
                .filter(n -> ActivityService.CLIENT_REQUEST.equals(n.getMetadata().get("kind")))
                .sorted(java.util.Comparator.comparing(ActivityEntity::getId))
                .toList();
    }

    private List<Dossier> dossiersOn(Annonce annonce) {
        return dossierRepository.findAll().stream()
                .filter(d -> annonce.getId().equals(d.getAnnonceId()))
                .toList();
    }

    private List<NotificationEntity> notices(Dossier d) {
        return notificationRepository.findAll().stream()
                .filter(n -> d.getId().equals(n.getDossierId()))
                .toList();
    }

    /**
     * CA-AGT-022 : deux passages de main du même téléphone sur la même annonce. Un seul dossier,
     * qui porte les deux demandes ; le numéro est reconnu sous une autre écriture (SF-31, R-QDD-01
     * et 02). Le visiteur reçoit la même réponse que la première fois : la route ne dit à personne
     * qu'un numéro est déjà connu de l'agence.
     */
    @Test
    void secondRequest_samePhoneSameListing_completesTheOpenDossier() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_B, "Agence Océan");
        switchOn(AGENCY_B);
        Annonce b = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);

        post(saying(b.getId(), "Le parking est-il en sous-sol ?"), "localhost")
                .andExpect(status().isCreated());
        Dossier first = dossiersOn(b).get(0);
        String agentNotes = first.getNotes();
        assertThat(notices(first)).isEmpty();

        Map<String, Object> again = saying(b.getId(), "Peut-on visiter samedi matin ?");
        again.put("phone", "06 22 33 44 55");
        post(again, "localhost")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.agency").value("Agence Océan"))
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.length()").value(2));

        assertThat(dossiersOn(b)).hasSize(1);
        Dossier d = dossiersOn(b).get(0);
        assertThat(d.getId()).isEqualTo(first.getId());
        assertThat(d.getLeadPhone()).isEqualTo(PHONE);
        // Les notes du dossier sont à l'agent : la seconde demande n'y touche pas.
        assertThat(d.getNotes()).isEqualTo(agentNotes);

        List<ActivityEntity> requests = clientRequests(d);
        assertThat(requests).hasSize(2);
        assertThat(requests.get(0).getContent()).contains("Le parking est-il en sous-sol ?");
        assertThat(requests.get(1).getContent())
                .contains("Peut-on visiter samedi matin ?")
                .doesNotContain("Le parking est-il en sous-sol ?")
                // Mêmes coordonnées que le dossier : rien à signaler à l'agent.
                .doesNotContain("donné avec cette demande");
        assertThat(requests.get(1).getMetadata()).containsEntry("event", "LEAD_MERGED");

        // Chaque demande a sa preuve d'accord : téléphone et WhatsApp, deux fois.
        List<ConsentementEntity> consents = consentementRepository.findByDossierId(d.getId());
        assertThat(consents).hasSize(4);
        assertThat(consents)
                .allMatch(
                        c -> "ASSISTANT_CONTACT_V1".equals(c.getMeta().get(ConsentProof.VERSION)));

        // Un visiteur transmis, pas deux.
        assertThat(counted(AGENCY_B)).containsExactly(0, 1);

        // Celui qui suit le dossier est prévenu ; sans agent attribué, toute l'agence.
        assertThat(notices(d))
                .singleElement()
                .satisfies(
                        n -> {
                            assertThat(n.getOrgId()).isEqualTo(AGENCY_B);
                            assertThat(n.getRecipient()).isEqualTo("equipe");
                            assertThat(n.getSubject()).isEqualTo("Nouvelle demande du client");
                            assertThat(n.getMessage())
                                    .isEqualTo(
                                            "Karim E. a envoyé une nouvelle demande sur"
                                                    + " l'annonce « Appartement Maârif ».");
                            assertThat(n.getActionUrl())
                                    .isEqualTo(
                                            "/pro/dossiers/" + d.getId() + "?onglet=chronologie");
                        });
    }

    /**
     * SF-31, R-QDD-02 : le téléphone d'abord, l'e-mail ensuite, sans majuscules. Une coordonnée
     * différente de celle du dossier est écrite dans la demande pour l'agent ; la fiche de la
     * personne n'est pas changée par un formulaire public.
     */
    @Test
    void secondRequest_sameEmailAnotherPhoneAndName_completesAndTellsTheAgent() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_B, "Agence Océan");
        switchOn(AGENCY_B);
        Annonce b = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);

        Map<String, Object> first = saying(b.getId(), "Le bien est-il libre en mars ?");
        first.put("email", "Karim@Mail.ma");
        post(first, "localhost").andExpect(status().isCreated());

        Map<String, Object> again = saying(b.getId(), "Je préfère un appel le soir.");
        again.put("name", "Karim El Amrani");
        again.put("phone", "+212 6 99 88 77 66");
        again.put("email", "karim@mail.ma");
        post(again, "localhost").andExpect(status().isCreated());

        assertThat(dossiersOn(b)).hasSize(1);
        Dossier d = dossiersOn(b).get(0);
        assertThat(d.getLeadName()).isEqualTo("Karim E.");
        assertThat(d.getLeadPhone()).isEqualTo(PHONE);
        assertThat(d.getLeadEmail()).isEqualTo("Karim@Mail.ma");

        List<ActivityEntity> requests = clientRequests(d);
        assertThat(requests).hasSize(2);
        assertThat(requests.get(1).getContent())
                .contains("Je préfère un appel le soir.")
                .contains("Nom donné avec cette demande : Karim El Amrani")
                .contains("Téléphone donné avec cette demande : +212699887766")
                .doesNotContain("E-mail donné avec cette demande");
    }

    /** Le dossier ouvert peut venir du formulaire de contact de la fiche : il est complété. */
    @Test
    void secondRequest_afterTheContactFormOfTheListing_completesThatDossier() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_B, "Agence Océan");
        switchOn(AGENCY_B);
        Annonce b = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);

        mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                        "/api/v1/portal/leads")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                Map.of(
                                                        "annonceId",
                                                        b.getId(),
                                                        "requestType",
                                                        "VISIT",
                                                        "name",
                                                        "Karim E.",
                                                        "phone",
                                                        PHONE,
                                                        "message",
                                                        "Disponible samedi.",
                                                        "consent",
                                                        true))))
                .andExpect(status().is2xxSuccessful());
        assertThat(dossiersOn(b)).hasSize(1);

        post(saying(b.getId(), "Et dimanche, est-ce possible ?"), "localhost")
                .andExpect(status().isCreated());

        assertThat(dossiersOn(b)).hasSize(1);
        List<ActivityEntity> requests = clientRequests(dossiersOn(b).get(0));
        assertThat(requests).hasSize(2);
        assertThat(requests.get(0).getContent()).contains("Disponible samedi.");
        assertThat(requests.get(1).getContent()).contains("Et dimanche, est-ce possible ?");
        // Chaque preuve garde la case de son formulaire.
        assertThat(consentementRepository.findByDossierId(dossiersOn(b).get(0).getId()))
                .extracting(c -> c.getMeta().get(ConsentProof.VERSION))
                .containsExactlyInAnyOrder(
                        "PUBLIC_CONTACT_V1",
                        "PUBLIC_CONTACT_V1",
                        "ASSISTANT_CONTACT_V1",
                        "ASSISTANT_CONTACT_V1");
    }

    /**
     * Ce qui n'est pas un doublon (SF-31, R-QDD-03, et EX-AGT-043 « sur la même annonce ») : une
     * autre annonce de la même agence, l'annonce d'une autre agence, un dossier gagné ou perdu.
     */
    @Test
    void secondRequest_anotherListingAnotherAgencyOrClosedDossier_opensItsOwnDossier()
            throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_A, "Immo Assist");
        agency(AGENCY_B, "Agence Océan");
        switchOn(AGENCY_A);
        switchOn(AGENCY_B);
        Annonce b = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);
        Annonce other = annonce(AGENCY_B, AnnonceStatus.PUBLISHED, "Villa Anfa", "5200000");
        Annonce a = annonce(AGENCY_A, AnnonceStatus.PUBLISHED, "Studio Gauthier", "690000");

        post(saying(b.getId(), "Première demande."), "localhost").andExpect(status().isCreated());
        post(saying(other.getId(), "Et cette villa ?"), "localhost")
                .andExpect(status().isCreated());
        post(saying(a.getId(), "Et ce studio ?"), "localhost").andExpect(status().isCreated());

        assertThat(dossiersOn(b)).hasSize(1);
        assertThat(dossiersOn(other)).hasSize(1);
        assertThat(dossiersOn(a)).hasSize(1);
        assertThat(dossiersOn(a).get(0).getOrgId()).isEqualTo(AGENCY_A);
        // Aucune demande n'a traversé d'une agence à l'autre, ni d'une annonce à l'autre.
        assertThat(clientRequests(dossiersOn(b).get(0))).hasSize(1);
        assertThat(clientRequests(dossiersOn(a).get(0)))
                .singleElement()
                .satisfies(n -> assertThat(n.getContent()).doesNotContain("Première demande."));
        assertThat(counted(AGENCY_B)).containsExactly(0, 2);
        assertThat(counted(AGENCY_A)).containsExactly(0, 1);

        // Dossier perdu : la demande suivante ouvre un nouveau dossier.
        Dossier lost = dossiersOn(b).get(0);
        mockMvc.perform(
                        patch("/api/v1/dossiers/" + lost.getId() + "/status")
                                .header(TENANT_HEADER, AGENCY_B)
                                .with(asUser(AGENCY_B, "admin-assist", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"statusCode\":\"CRM_CLOSED_LOST\",\"lossReason\":\"PRICE_TOO_HIGH\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(DossierStatus.LOST.name()));
        post(saying(b.getId(), "Je reviens vers vous."), "localhost")
                .andExpect(status().isCreated());
        assertThat(dossiersOn(b)).hasSize(2);
        assertThat(clientRequests(lost)).hasSize(1);
        assertThat(counted(AGENCY_B)).containsExactly(0, 3);
    }

    /**
     * Le même envoi reçu deux fois (double clic, réseau qui renvoie) : rien n'est écrit deux fois.
     * La même demande refaite plus tard, elle, est gardée : le visiteur relance l'agence.
     */
    @Test
    void replayedSending_writesNothingTwice() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_B, "Agence Océan");
        switchOn(AGENCY_B);
        Annonce b = annonce(AGENCY_B, AnnonceStatus.PUBLISHED);

        post(handoff(b.getId(), true), "localhost").andExpect(status().isCreated());
        post(handoff(b.getId(), true), "localhost")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.agency").value("Agence Océan"));

        assertThat(dossiersOn(b)).hasSize(1);
        Dossier d = dossiersOn(b).get(0);
        assertThat(clientRequests(d)).hasSize(1);
        assertThat(consentementRepository.findByDossierId(d.getId())).hasSize(2);
        assertThat(notices(d)).isEmpty();
        assertThat(counted(AGENCY_B)).containsExactly(0, 1);

        // Un quart d'heure plus tard, les mêmes mots sont une relance.
        ActivityEntity said = clientRequests(d).get(0);
        said.setCreatedAt(LocalDateTime.now().minusMinutes(15));
        activityRepository.saveAndFlush(said);
        post(handoff(b.getId(), true), "localhost").andExpect(status().isCreated());

        assertThat(dossiersOn(b)).hasSize(1);
        assertThat(clientRequests(d)).hasSize(2);
        assertThat(consentementRepository.findByDossierId(d.getId())).hasSize(4);
        assertThat(notices(d)).hasSize(1);
        assertThat(counted(AGENCY_B)).containsExactly(0, 1);
    }

    // Cas sans objet pour les doublons (CA-AGT-022) :
    // - 403 sans droit, restrictAgentsToOwnDossiers : la route est publique, sans session.
    // - 404 autre agence : le dossier d'une autre agence n'est jamais complété
    //   (« secondRequest_anotherListingAnotherAgencyOrClosedDossier_… »).
    // - 402 lecture seule, 403 module fermé : 409 ASSISTANT_OFF avant toute recherche de dossier
    //   (« agencyThatCannotRunItsAssistant_receivesNoVisitor »).
    // - 400 : sans case cochée ou sans coordonnée, rien n'est cherché ni écrit
    //   (« withoutConsentOrContactOrListing_nothingIsKept »).

    /**
     * CA-AGT-019 (EX-AGT-040), portail commun : pour un plafond de 2, la troisième fenêtre du jour
     * reçoit 429 {@code ASSISTANT_DAILY_CAP} et n'est pas comptée ; la fenêtre n'est plus proposée
     * ; le lendemain, 204. Le compteur ne garde que deux nombres.
     */
    @Test
    void dailyCap_theThirdWindowOfTheDayIsRefusedAndTheNextDayOpensAgain() throws Exception {
        settings.setEnabled(true);
        settings.setDailyCap(2);

        open("localhost").andExpect(status().isNoContent());
        configOn("localhost").andExpect(jsonPath("$.enabled").value(true));
        open("localhost").andExpect(status().isNoContent());

        open("localhost")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value(containsString("ASSISTANT_DAILY_CAP")));
        configOn("localhost").andExpect(jsonPath("$.enabled").value(false));
        assertThat(counted(platformOrgId)).containsExactly(2, 0);

        days.setClock(
                java.time.Clock.offset(
                        java.time.Clock.system(PortalAssistantDays.MOROCCO),
                        java.time.Duration.ofDays(1)));
        configOn("localhost").andExpect(jsonPath("$.enabled").value(true));
        open("localhost").andExpect(status().isNoContent());
        assertThat(counted(platformOrgId)).containsExactly(2, 0, 1, 0);

        // Plafond à zéro : la fenêtre n'est plus proposée du tout.
        settings.setDailyCap(0);
        configOn("localhost").andExpect(jsonPath("$.enabled").value(false));
        open("localhost").andExpect(status().isTooManyRequests());
        assertThat(counted(platformOrgId)).containsExactly(2, 0, 1, 0);
        settings.setDailyCap(2);

        // Assistant coupé : rien n'est compté.
        settings.setEnabled(false);
        open("localhost").andExpect(status().isNotFound());
        assertThat(counted(platformOrgId)).containsExactly(2, 0, 1, 0);
    }

    /**
     * EX-AGT-047 : la fenêtre apprend du serveur dans quelles langues l'assistant parle. Sur le
     * portail commun, français et arabe. Sur le domaine d'une agence, ce que son administrateur a
     * réglé : l'arabe retiré, il ne reste que le français, pour cette agence seulement. Coupé,
     * l'assistant ne dit aucune langue.
     */
    @Test
    void languages_theAgencyChoosesThemOnItsDomainOnly() throws Exception {
        configOn("localhost").andExpect(jsonPath("$.languages").isEmpty());

        settings.setEnabled(true);
        agency(AGENCY_A, "Immo Assist");
        agency(AGENCY_B, "Agence Océan");
        domainOf(AGENCY_A, DOMAIN_A);
        domainOf(AGENCY_B, "agence-ocean.atlas-test.invalid");
        switchOn(AGENCY_A);
        switchOn(AGENCY_B);

        configOn("localhost").andExpect(jsonPath("$.languages").value(contains("fr", "ar")));
        configOn(DOMAIN_A).andExpect(jsonPath("$.languages").value(contains("fr", "ar")));

        agent(AGENCY_A, "{\"settings\":{\"arabic\":false}}");

        configOn(DOMAIN_A)
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.languages").value(contains("fr")));
        configOn("localhost").andExpect(jsonPath("$.languages").value(contains("fr", "ar")));
        configOn("agence-ocean.atlas-test.invalid")
                .andExpect(jsonPath("$.languages").value(contains("fr", "ar")));

        agent(AGENCY_A, "{\"settings\":{\"arabic\":true}}");
        configOn(DOMAIN_A).andExpect(jsonPath("$.languages").value(contains("fr", "ar")));
    }

    /**
     * EX-AGT-040, par agence : le plafond réglé par l'administrateur vaut pour son domaine et pour
     * lui seul. Le portail commun et l'agence voisine gardent leurs comptes ; l'écran Agents IA de
     * l'agence lit ses fenêtres et ses visiteurs transmis sur 7 jours.
     */
    @Test
    void dailyCap_eachAgencyHasItsOwnOnItsDomain() throws Exception {
        settings.setEnabled(true);
        agency(AGENCY_A, "Immo Assist");
        agency(AGENCY_B, "Agence Océan");
        domainOf(AGENCY_A, DOMAIN_A);
        switchOn(AGENCY_A);
        switchOn(AGENCY_B);
        agent(AGENCY_A, "{\"settings\":{\"dailyCap\":10}}");
        Annonce a = annonce(AGENCY_A, AnnonceStatus.PUBLISHED);

        for (int i = 0; i < 10; i++) {
            open(DOMAIN_A).andExpect(status().isNoContent());
        }
        open(DOMAIN_A)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value(containsString("ASSISTANT_DAILY_CAP")));
        configOn(DOMAIN_A).andExpect(jsonPath("$.enabled").value(false));

        // Le portail commun a son propre compte.
        configOn("localhost").andExpect(jsonPath("$.enabled").value(true));
        open("localhost").andExpect(status().isNoContent());
        assertThat(counted(AGENCY_A)).containsExactly(10, 0);
        assertThat(counted(platformOrgId)).containsExactly(1, 0);
        assertThat(counted(AGENCY_B)).isEmpty();

        // Le plafond borne les fenêtres, pas le visiteur déjà en conversation : il est transmis,
        // et compté chez l'agence qui le reçoit.
        post(handoff(a.getId(), true), DOMAIN_A).andExpect(status().isCreated());
        assertThat(counted(AGENCY_A)).containsExactly(10, 1);

        mockMvc.perform(
                        get("/api/v1/agents")
                                .header(TENANT_HEADER, AGENCY_A)
                                .with(asUser(AGENCY_A, "admin-assist", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agents[0].key").value("PORTAL"))
                .andExpect(jsonPath("$.agents[0].figures[0].code").value("CONVERSATIONS"))
                .andExpect(jsonPath("$.agents[0].figures[0].value").value(10))
                .andExpect(jsonPath("$.agents[0].figures[1].code").value("HANDOFFS"))
                .andExpect(jsonPath("$.agents[0].figures[1].value").value(1))
                .andExpect(jsonPath("$.agents[0].figures[2].value").doesNotExist());
        mockMvc.perform(
                        get("/api/v1/agents")
                                .header(TENANT_HEADER, AGENCY_B)
                                .with(asUser(AGENCY_B, "admin-assist", "ADMIN")))
                .andExpect(jsonPath("$.agents[0].figures[0].value").value(0))
                .andExpect(jsonPath("$.agents[0].figures[1].value").value(0));

        // Relevé par l'administrateur, le plafond rouvre la fenêtre le jour même.
        agent(AGENCY_A, "{\"settings\":{\"dailyCap\":11}}");
        configOn(DOMAIN_A).andExpect(jsonPath("$.enabled").value(true));
        open(DOMAIN_A).andExpect(status().isNoContent());
        assertThat(counted(AGENCY_A)).containsExactly(11, 1);
    }

    /**
     * R-AGT-27 et EX-AGT-122 : une agence qui a allumé son assistant mais ne peut plus le faire
     * travailler (lecture seule, module coupé par l'équipe Atlas) ne reçoit plus de visiteur ; son
     * réglage reste, et le visiteur est de nouveau transmis dès que la cause est levée.
     */
    @Test
    void agencyThatCannotRunItsAssistant_receivesNoVisitor() throws Exception {
        settings.setEnabled(true);
        agencies.active(AGENCY_A);
        switchOn(AGENCY_A);
        Annonce a = annonce(AGENCY_A, AnnonceStatus.PUBLISHED);
        handoffOpen(a.getId(), "localhost").andExpect(jsonPath("$.open").value(true));

        agencies.readOnly(AGENCY_A);
        try {
            handoffOpen(a.getId(), "localhost").andExpect(jsonPath("$.open").value(false));
            post(handoff(a.getId(), true), "localhost")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value(containsString("ASSISTANT_OFF")));
        } finally {
            agencies.active(AGENCY_A);
        }

        agencies.moduleOff(AGENCY_A, Feature.MODULE_AGENT_PORTAL);
        try {
            handoffOpen(a.getId(), "localhost").andExpect(jsonPath("$.open").value(false));
            post(handoff(a.getId(), true), "localhost")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value(containsString("ASSISTANT_OFF")));
        } finally {
            agencies.moduleOn(AGENCY_A, Feature.MODULE_AGENT_PORTAL);
        }
        assertThat(dossiers()).isEmpty();

        post(handoff(a.getId(), true), "localhost").andExpect(status().isCreated());
        assertThat(dossiers()).hasSize(1);
    }
}
