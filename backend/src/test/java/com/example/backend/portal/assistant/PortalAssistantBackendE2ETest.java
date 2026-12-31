package com.example.backend.portal.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.CustomDomainMappingEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.CustomDomainMappingRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.service.ActivityService;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.math.BigDecimal;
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
 * Assistant du portail, lot 1 (version sans IA) : coupé par défaut ; ouvert, il parle au nom
 * d'Atlas sur le portail commun et au nom de l'agence sur son domaine propre ; le passage de main
 * crée le dossier dans l'agence de l'annonce avec l'accord et la conversation, et rien sans accord.
 * Appels anonymes, comme un visiteur. Pas de rôle, pas de module d'agence, pas d'objet d'une autre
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
    @Autowired private OrganizationRepository organizations;
    @Autowired private CustomDomainMappingRepository domains;

    @AfterEach
    void switchOff() {
        settings.setEnabled(false);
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
        mockMvc.perform(
                        put("/api/v1/agents/portal")
                                .header(TENANT_HEADER, AGENCY_A)
                                .with(asUser(AGENCY_A, "admin-assist", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ON_NO_AI"));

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
        Annonce a = annonce(AGENCY_A, AnnonceStatus.PUBLISHED);

        Map<String, Object> body = handoff(a.getId(), true);
        body.remove("steps");
        post(body, "localhost").andExpect(status().isCreated());

        assertThat(dossiers().get(0).getNotes())
                .contains("au sujet de l'annonce « Appartement Maârif »")
                .contains("Critères de sa recherche : achat, Maârif, Casablanca")
                .doesNotContain("Échanges sur cette annonce");
    }
}
