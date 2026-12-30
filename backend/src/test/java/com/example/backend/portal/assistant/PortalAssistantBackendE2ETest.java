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
        return testDataBuilder
                .annonceBuilder()
                .withOrgId(orgId)
                .withType(AnnonceType.SALE)
                .withStatus(status)
                .withCity("Casablanca")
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
        body.put(
                "transcript",
                List.of(
                        Map.of(
                                "from",
                                "ASSISTANT",
                                "text",
                                "Bonjour, je réponds d'après la fiche."),
                        Map.of("from", "VISITOR", "text", "Le parking est-il en sous-sol ?")));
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
                .contains("achat, Maârif, Casablanca, 3 pièces ou plus, budget jusqu'à 1500000 MAD")
                .contains("Visiteur : Le parking est-il en sous-sol ?");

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
        tooLong.put("transcript", List.of(Map.of("from", "VISITOR", "text", "x".repeat(601))));
        post(tooLong, "localhost").andExpect(status().isBadRequest());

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

        mockMvc.perform(
                        get("/api/v1/portal/assistant/config")
                                .with(
                                        r -> {
                                            r.setServerName(DOMAIN_A);
                                            return r;
                                        }))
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
}
