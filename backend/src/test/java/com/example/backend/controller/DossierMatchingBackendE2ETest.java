package com.example.backend.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.BrainClientService;
import com.example.backend.brain.dto.MatchResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.utils.OpenSlot;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Critères de recherche d'un dossier et biens correspondants (brain simulé). */
@BackendE2ETest
@WithMockUser(roles = {"PRO"})
class DossierMatchingBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG1 = "ORG1";
    private static final String ORG2 = "ORG2";
    private static final String CRITERIA =
            """
            {"transactionTypes":["SALE"],"cities":["Tanger"],"budgetMax":1200000,
             "surfaceMin":80,"furnished":true,"equipments":["piscine"],"acceptedConditions":["neuf"]}
            """;

    @Autowired private DossierRepository dossierRepository;
    @Autowired private AnnonceRepository annonceRepository;
    @Autowired private com.example.backend.service.ReverseMatchingService reverseMatching;
    @MockitoBean private BrainClientService brainClientService;
    @Autowired private jakarta.persistence.EntityManager em;

    private Long dossierId;
    private Long annonceId;

    @BeforeEach
    void setUp() {
        dossierRepository.deleteAll();
        annonceRepository.deleteAll();
        Dossier d = new Dossier();
        d.setOrgId(ORG1);
        d.setLeadPhone("+212600000000");
        d.setLeadName("Acheteur");
        d.setStatus(DossierStatus.NEW);
        dossierId = dossierRepository.save(d).getId();

        Annonce a = new Annonce();
        a.setOrgId(ORG1);
        a.setTitle("Appartement vue mer");
        a.setCity("Tanger");
        a.setType(AnnonceType.SALE);
        a.setStatus(AnnonceStatus.ACTIVE);
        a.setPrice(new BigDecimal("1000000"));
        a.setSurface(95.0);
        annonceId = annonceRepository.save(a).getId();
    }

    private String base() {
        return "/api/v1/dossiers/" + dossierId;
    }

    private void saveCriteria() throws Exception {
        mockMvc.perform(
                        withTenantHeaders(put(base() + "/search-criteria"), ORG1)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CRITERIA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cities[0]").value("Tanger"));
    }

    @Test
    void criteres_enregistres_puis_relus() throws Exception {
        mockMvc.perform(withTenantHeaders(get(base() + "/search-criteria"), ORG1))
                .andExpect(status().isNoContent());
        saveCriteria();
        mockMvc.perform(withTenantHeaders(get(base() + "/search-criteria"), ORG1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.budgetMax").value(1200000))
                .andExpect(jsonPath("$.furnished").value(true))
                .andExpect(jsonPath("$.acceptedConditions[0]").value("neuf"));
    }

    @Test
    void criteres_invalides() throws Exception {
        mockMvc.perform(
                        withTenantHeaders(put(base() + "/search-criteria"), ORG1)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"budgetMin\":-5}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        withTenantHeaders(put(base() + "/search-criteria"), ORG1)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void biens_correspondants() throws Exception {
        saveCriteria();
        MatchResponse brain = new MatchResponse();
        brain.setMatches(
                List.of(
                        Map.of(
                                "bien_id",
                                annonceId,
                                "score_match",
                                85,
                                "raisons",
                                List.of("Dans le budget (1 000 000 MAD)"),
                                "alertes",
                                List.of("Piscine : non trouvé"))));
        brain.setExclus(Map.of());
        when(brainClientService.calculateMatch(any())).thenReturn(Optional.of(brain));

        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("ALL"))
                .andExpect(jsonPath("$.totalCandidates").value(1))
                .andExpect(jsonPath("$.matches[0].annonceId").value(annonceId))
                .andExpect(jsonPath("$.matches[0].title").value("Appartement vue mer"))
                .andExpect(jsonPath("$.matches[0].score").value(85))
                .andExpect(
                        jsonPath("$.matches[0].reasons[0]").value("Dans le budget (1 000 000 MAD)"))
                .andExpect(jsonPath("$.matches[0].alerts[0]").value("Piscine : non trouvé"))
                .andExpect(jsonPath("$.matches[0].photosAnalyzed").value(false));
    }

    @Test
    void un_dossier_de_location_ne_recoit_que_des_locations() throws Exception {
        Annonce rent = new Annonce();
        rent.setOrgId(ORG1);
        rent.setTitle("Appartement Malabata");
        rent.setCity("Tanger");
        rent.setType(AnnonceType.RENT);
        rent.setStatus(AnnonceStatus.ACTIVE);
        rent.setPrice(new BigDecimal("6500"));
        Long rentId = annonceRepository.save(rent).getId();
        Dossier tenant = dossierRepository.findById(dossierId).orElseThrow();
        tenant.setCaseType("CRM_LEAD_RENT");
        // Sans type de transaction dans les critères : seul le type du dossier départage.
        tenant.setSearchCriteria(Map.of("cities", List.of("Tanger")));
        dossierRepository.save(tenant);
        org.mockito.ArgumentCaptor<com.example.backend.brain.dto.MatchRequest> sent =
                org.mockito.ArgumentCaptor.forClass(
                        com.example.backend.brain.dto.MatchRequest.class);
        MatchResponse brain = new MatchResponse();
        brain.setMatches(
                List.of(
                        Map.of(
                                "bien_id",
                                rentId,
                                "score_match",
                                80,
                                "raisons",
                                List.of("Ville recherchée (Tanger)"),
                                "alertes",
                                List.of())));
        brain.setExclus(Map.of());
        when(brainClientService.calculateMatch(sent.capture())).thenReturn(Optional.of(brain));

        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCandidates").value(1))
                .andExpect(jsonPath("$.matches.length()").value(1))
                .andExpect(jsonPath("$.matches[0].annonceId").value(rentId));
        org.assertj.core.api.Assertions.assertThat(
                        sent.getValue().getBiens().stream().map(b -> b.get("id")))
                .containsExactly(rentId);

        // Le même dossier, redevenu un prospect, reçoit de nouveau les deux biens.
        tenant = dossierRepository.findById(dossierId).orElseThrow();
        tenant.setCaseType("CRM_LEAD");
        dossierRepository.save(tenant);
        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCandidates").value(2));

        // Achat par défaut, mais le client dit chercher une location : ses critères priment.
        tenant = dossierRepository.findById(dossierId).orElseThrow();
        tenant.setCaseType("CRM_LEAD_BUY");
        tenant.setSearchCriteria(
                Map.of("cities", List.of("Tanger"), "transactionTypes", List.of("RENT")));
        dossierRepository.save(tenant);
        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matches[0].annonceId").value(rentId));
        org.assertj.core.api.Assertions.assertThat(
                        sent.getValue().getBiens().stream().map(b -> b.get("id")))
                .contains(rentId);
        org.assertj.core.api.Assertions.assertThat(
                        sent.getValue().getCriteres().get("transaction_types"))
                .isEqualTo(List.of("RENT"));
    }

    private void brainReturns(int score) {
        MatchResponse brain = new MatchResponse();
        brain.setMatches(
                List.of(
                        Map.of(
                                "bien_id",
                                annonceId,
                                "score_match",
                                score,
                                "raisons",
                                List.of("Dans le budget"),
                                "alertes",
                                List.of())));
        brain.setExclus(Map.of());
        when(brainClientService.calculateMatch(any())).thenReturn(Optional.of(brain));
    }

    /** Proposer un bien ou planifier sa visite depuis le dossier, et non depuis l'annonce. */
    @Test
    void choisir_un_bien_depuis_le_dossier() throws Exception {
        saveCriteria();
        brainReturns(62);
        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG1))
                .andExpect(jsonPath("$.matches[0].link").isEmpty());

        String choose = base() + "/matches/" + annonceId;
        String body =
                mockMvc.perform(withTenantHeaders(post(choose), ORG1))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.dossierId").value(dossierId))
                        .andExpect(jsonPath("$.score").value(62))
                        .andExpect(jsonPath("$.status").value("SEEN"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        int matchId = com.jayway.jsonpath.JsonPath.read(body, "$.id");
        // Deuxième clic : la même correspondance, sans doublon.
        mockMvc.perform(withTenantHeaders(post(choose), ORG1))
                .andExpect(jsonPath("$.id").value(matchId));

        String start = OpenSlot.in(2, 10) + ":00";
        String end = OpenSlot.in(2, 11) + ":00";
        mockMvc.perform(
                        withTenantHeaders(
                                        post(
                                                "/api/v1/annonces/"
                                                        + annonceId
                                                        + "/buyer-matches/"
                                                        + matchId
                                                        + "/visit"),
                                        ORG1)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"startTime\":\""
                                                + start
                                                + "\",\"endTime\":\""
                                                + end
                                                + "\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG1))
                .andExpect(jsonPath("$.matches[0].link.id").value(matchId))
                .andExpect(jsonPath("$.matches[0].link.visitAppointmentId").isNumber());

        // La visite garde son lien quand les critères changent et que le bien ne convient plus.
        reverseMatching.recompute(annonceId);
        mockMvc.perform(withTenantHeaders(post(choose), ORG1))
                .andExpect(jsonPath("$.id").value(matchId));
    }

    /** Revue agent, point 14 : ni dimanche, ni 7 h, ni un créneau déjà pris ; point 13 : la date. */
    @Test
    void creneau_propose_ouvre_et_libre_puis_date_de_la_visite() throws Exception {
        saveCriteria();
        brainReturns(62);
        String chosen =
                mockMvc.perform(
                                withTenantHeaders(post(base() + "/matches/" + annonceId), ORG1))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        int matchId = com.jayway.jsonpath.JsonPath.read(chosen, "$.id");
        String match = "/api/v1/annonces/" + annonceId + "/buyer-matches/" + matchId;

        String slot =
                mockMvc.perform(withTenantHeaders(get(match + "/visit-slot"), ORG1))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String start = com.jayway.jsonpath.JsonPath.read(slot, "$.startTime");
        java.time.LocalDateTime at = java.time.LocalDateTime.parse(start);
        org.assertj.core.api.Assertions.assertThat(at.getDayOfWeek())
                .isNotEqualTo(java.time.DayOfWeek.SUNDAY);
        org.assertj.core.api.Assertions.assertThat(at.getHour()).isBetween(9, 18);
        mockMvc.perform(withTenantHeaders(get(match + "/visit-slot"), ORG2))
                .andExpect(status().isNotFound());

        mockMvc.perform(
                        withTenantHeaders(post(match + "/visit"), ORG1)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(slot))
                .andExpect(status().isOk());
        em.flush();
        em.clear();
        mockMvc.perform(withTenantHeaders(get(match + "/visit-slot"), ORG1))
                .andExpect(
                        jsonPath("$.startTime").value(org.hamcrest.Matchers.not(start)));
        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG1))
                .andExpect(jsonPath("$.matches[0].link.visitStart").value(start));
    }

    /** Point 15 : ce qui manque est dit avant d'ouvrir un message qui ne partira pas. */
    @Test
    void envoi_impossible_dit_avant_le_premier_clic() throws Exception {
        String url = base() + "/matches/readiness";
        mockMvc.perform(withTenantHeaders(get(url), ORG1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.possible").value(false))
                .andExpect(jsonPath("$.missing.length()").value(2))
                .andExpect(
                        jsonPath("$.missing[0]")
                                .value(org.hamcrest.Matchers.containsString("accord")))
                .andExpect(
                        jsonPath("$.missing[1]")
                                .value(org.hamcrest.Matchers.containsString("WhatsApp")));
        mockMvc.perform(withTenantHeaders(get(url), ORG2)).andExpect(status().isNotFound());

        // Un accord confirmé par le client pour le SMS suffit, même sans WhatsApp.
        com.example.backend.entity.ConsentementEntity c =
                new com.example.backend.entity.ConsentementEntity();
        c.setOrgId(ORG1);
        c.setDossier(dossierRepository.findById(dossierId).orElseThrow());
        c.setChannel(com.example.backend.entity.enums.ConsentementChannel.SMS);
        c.setConsentType(com.example.backend.entity.enums.ConsentementType.MARKETING);
        c.setStatus(com.example.backend.entity.enums.ConsentementStatus.GRANTED);
        c.setMeta(
                Map.of(
                        "doubleOptInConfirmed",
                        true,
                        "optInTimestamp",
                        "2026-12-01T10:00:00",
                        "ipAddress",
                        "10.0.0.1"));
        c.setCreatedAt(java.time.LocalDateTime.now());
        c.setUpdatedAt(java.time.LocalDateTime.now());
        em.persist(c);
        em.flush();
        mockMvc.perform(withTenantHeaders(get(url), ORG1))
                .andExpect(jsonPath("$.possible").value(true))
                .andExpect(jsonPath("$.missing.length()").value(0));
    }

    /** Point 10 : un bien écarté est nommé, pour corriger une annonce mal renseignée. */
    @Test
    void bien_ecarte_est_nomme() throws Exception {
        saveCriteria();
        MatchResponse brain = new MatchResponse();
        brain.setMatches(List.of());
        brain.setExclus(Map.of("ville", 1));
        brain.setBiensExclus(
                List.of(
                        Map.of("bien_id", annonceId, "raison", "ville"),
                        Map.of("bien_id", 999999, "raison", "ville")));
        when(brainClientService.calculateMatch(any())).thenReturn(Optional.of(brain));
        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG1))
                .andExpect(jsonPath("$.excludedItems.length()").value(1))
                .andExpect(jsonPath("$.excludedItems[0].title").value("Appartement vue mer"))
                .andExpect(jsonPath("$.excludedItems[0].reason").value("ville"));
    }

    @Test
    void choisir_un_bien_qui_ne_correspond_pas_ou_d_une_autre_agence() throws Exception {
        saveCriteria();
        brainReturns(80);
        mockMvc.perform(withTenantHeaders(post(base() + "/matches/999999"), ORG1))
                .andExpect(status().isNotFound());
        mockMvc.perform(withTenantHeaders(post(base() + "/matches/" + annonceId), ORG2))
                .andExpect(status().isNotFound());
        when(brainClientService.calculateMatch(any())).thenReturn(Optional.empty());
        mockMvc.perform(withTenantHeaders(post(base() + "/matches/" + annonceId), ORG1))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void sans_critere_400_et_brain_indisponible_503() throws Exception {
        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG1))
                .andExpect(status().isBadRequest());
        saveCriteria();
        when(brainClientService.calculateMatch(any())).thenReturn(Optional.empty());
        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG1))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void autre_organisation() throws Exception {
        mockMvc.perform(withTenantHeaders(get(base() + "/search-criteria"), ORG2))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        withTenantHeaders(put(base() + "/search-criteria"), ORG2)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CRITERIA))
                .andExpect(status().isNotFound());
        mockMvc.perform(withTenantHeaders(get(base() + "/matches"), ORG2))
                .andExpect(status().isNotFound());
    }

    @Test
    void suggestion_de_criteres() throws Exception {
        Dossier d = dossierRepository.findById(dossierId).orElseThrow();
        d.setNotes("Cherche un appartement à Tanger");
        dossierRepository.save(d);
        when(brainClientService.extractCriteria(any()))
                .thenReturn(
                        Optional.of(
                                Map.of(
                                        "criteres",
                                                Map.of(
                                                        "cities",
                                                        List.of("Tanger"),
                                                        "categories",
                                                        List.of("APARTMENT")),
                                        "preuves",
                                                Map.of(
                                                        "cities",
                                                        "à Tanger",
                                                        "categories",
                                                        "un appartement"),
                                        "moteur", "regles")));

        mockMvc.perform(withTenantHeaders(post(base() + "/search-criteria/suggest"), ORG1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestion.cities[0]").value("Tanger"))
                .andExpect(jsonPath("$.suggestion.categories[0]").value("APARTMENT"))
                .andExpect(jsonPath("$.evidence.cities").value("à Tanger"))
                .andExpect(jsonPath("$.engine").value("regles"))
                .andExpect(jsonPath("$.notesUsed").value(1));

        // aucune sauvegarde
        mockMvc.perform(withTenantHeaders(get(base() + "/search-criteria"), ORG1))
                .andExpect(status().isNoContent());
    }

    @Test
    void suggestion_sans_texte_400_brain_indisponible_503_autre_org_404() throws Exception {
        mockMvc.perform(withTenantHeaders(post(base() + "/search-criteria/suggest"), ORG1))
                .andExpect(status().isBadRequest());
        Dossier d = dossierRepository.findById(dossierId).orElseThrow();
        d.setNotes("Studio à Agadir");
        dossierRepository.save(d);
        when(brainClientService.extractCriteria(any())).thenReturn(Optional.empty());
        mockMvc.perform(withTenantHeaders(post(base() + "/search-criteria/suggest"), ORG1))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(withTenantHeaders(post(base() + "/search-criteria/suggest"), ORG2))
                .andExpect(status().isNotFound());
    }
}
