package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.BrainClientService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.NotificationService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

/** Acheteurs potentiels d'une annonce (brain simulé). */
@BackendE2ETest
@WithMockUser(roles = {"PRO"})
class AnnonceBuyerMatchBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG1 = "ORG1";

    @Autowired private AnnonceRepository annonceRepository;
    @Autowired private DossierRepository dossierRepository;
    @MockitoBean private BrainClientService brainClientService;
    @MockitoBean private NotificationService notificationService;

    private Long annonceId;
    private Long buyerId;

    @BeforeEach
    void setUp() {
        Annonce a = new Annonce();
        a.setOrgId(ORG1);
        a.setTitle("Villa Achakar");
        a.setCity("Tanger");
        a.setType(AnnonceType.SALE);
        a.setStatus(AnnonceStatus.ACTIVE);
        a.setPrice(new BigDecimal("3000000"));
        annonceId = annonceRepository.save(a).getId();

        Dossier d = new Dossier();
        d.setOrgId(ORG1);
        d.setLeadName("Youssef");
        d.setLeadPhone("+212600000002");
        d.setStatus(DossierStatus.QUALIFIED);
        d.setSearchCriteria(Map.of("cities", List.of("Tanger")));
        buyerId = dossierRepository.save(d).getId();
    }

    private String base() {
        return "/api/v1/annonces/" + annonceId + "/buyer-matches";
    }

    @Test
    void actualiser_lister_ecarter() throws Exception {
        when(brainClientService.matchBuyers(any()))
                .thenReturn(
                        Optional.of(
                                Map.of(
                                        "resultats",
                                        List.of(
                                                Map.of(
                                                        "client_id",
                                                        buyerId,
                                                        "score_match",
                                                        90,
                                                        "raisons",
                                                        List.of("Ville recherchée (Tanger)"),
                                                        "alertes",
                                                        List.of("Piscine : non trouvé"))))));

        MvcResult res =
                mockMvc.perform(withTenantHeaders(post(base() + "/refresh"), ORG1))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[0].dossierId").value(buyerId))
                        .andExpect(jsonPath("$[0].leadName").value("Youssef"))
                        .andExpect(jsonPath("$[0].score").value(90))
                        .andExpect(jsonPath("$[0].status").value("NEW"))
                        .andExpect(jsonPath("$[0].reasons[0]").value("Ville recherchée (Tanger)"))
                        .andExpect(jsonPath("$[0].alerts[0]").value("Piscine : non trouvé"))
                        .andReturn();
        long matchId =
                objectMapper
                        .readTree(res.getResponse().getContentAsString())
                        .get(0)
                        .get("id")
                        .asLong();

        mockMvc.perform(withTenantHeaders(get(base()), ORG1))
                .andExpect(jsonPath("$[0].status").value("NEW"));
        mockMvc.perform(withTenantHeaders(get(base()), ORG1))
                .andExpect(jsonPath("$[0].status").value("SEEN"));

        mockMvc.perform(withTenantHeaders(post(base() + "/" + matchId + "/dismiss"), ORG1))
                .andExpect(status().isNoContent());
        mockMvc.perform(withTenantHeaders(get(base()), ORG1))
                .andExpect(jsonPath("$[0].status").value("DISMISSED"));
        mockMvc.perform(withTenantHeaders(delete(base() + "/" + matchId + "/dismiss"), ORG1))
                .andExpect(status().isNoContent());
        mockMvc.perform(withTenantHeaders(get(base()), ORG1))
                .andExpect(jsonPath("$[0].status").value("SEEN"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void une_location_ne_se_rapproche_que_des_locataires_et_des_prospects() throws Exception {
        Annonce rent = new Annonce();
        rent.setOrgId(ORG1);
        rent.setTitle("Appartement Malabata");
        rent.setCity("Tanger");
        rent.setType(AnnonceType.RENT);
        rent.setStatus(AnnonceStatus.ACTIVE);
        rent.setPrice(new BigDecimal("6500"));
        Long rentId = annonceRepository.save(rent).getId();
        // Mêmes critères, sans type de transaction : seul le type du dossier les départage.
        Long buyer = seeker("Hicham", "CRM_LEAD_BUY");
        Long tenant = seeker("Imane", "CRM_LEAD_RENT");
        Long prospect = seeker("Nabil", "CRM_LEAD");
        // « Youssef » (setUp) n'a pas de type : il reste candidat, comme avant.
        ArgumentCaptor<Map<String, Object>> sent = ArgumentCaptor.forClass(Map.class);
        when(brainClientService.matchBuyers(sent.capture()))
                .thenReturn(
                        Optional.of(
                                Map.of(
                                        "resultats",
                                        List.of(
                                                result(buyer, 95),
                                                result(tenant, 90),
                                                result(prospect, 80)))));
        String url = "/api/v1/annonces/" + rentId + "/buyer-matches";

        mockMvc.perform(withTenantHeaders(post(url + "/refresh"), ORG1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].dossierId").value(tenant))
                .andExpect(jsonPath("$[0].leadName").value("Imane"))
                .andExpect(jsonPath("$[1].dossierId").value(prospect));

        List<Map<String, Object>> asked =
                (List<Map<String, Object>>) sent.getValue().get("acheteurs");
        assertThat(asked.stream().map(m -> m.get("client_id")))
                .containsExactlyInAnyOrder(tenant, prospect, buyerId);
        assertThat(((Map<String, Object>) sent.getValue().get("bien")).get("type"))
                .isEqualTo("RENT");

        // Le même acquéreur reste proposé pour le bien à vendre, et la locataire ne l'est pas.
        when(brainClientService.matchBuyers(sent.capture()))
                .thenReturn(Optional.of(Map.of("resultats", List.of(result(buyer, 95)))));
        mockMvc.perform(withTenantHeaders(post(base() + "/refresh"), ORG1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].dossierId").value(buyer));
        asked = (List<Map<String, Object>>) sent.getValue().get("acheteurs");
        assertThat(asked.stream().map(m -> m.get("client_id")))
                .containsExactlyInAnyOrder(buyer, prospect, buyerId);
    }

    @Test
    @SuppressWarnings("unchecked")
    void un_acquereur_qui_dit_chercher_une_location_reste_candidat() throws Exception {
        Annonce rent = annonceRepository.findById(annonceId).orElseThrow();
        rent.setType(AnnonceType.RENT);
        annonceRepository.save(rent);
        Long buyer = seeker("Hicham", "CRM_LEAD_BUY");
        Dossier d = dossierRepository.findById(buyer).orElseThrow();
        d.setSearchCriteria(
                Map.of("cities", List.of("Tanger"), "transactionTypes", List.of("RENT")));
        dossierRepository.save(d);
        ArgumentCaptor<Map<String, Object>> sent = ArgumentCaptor.forClass(Map.class);
        when(brainClientService.matchBuyers(sent.capture()))
                .thenReturn(Optional.of(Map.of("resultats", List.of(result(buyer, 95)))));

        mockMvc.perform(withTenantHeaders(post(base() + "/refresh"), ORG1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].dossierId").value(buyer));

        assertThat(
                        ((List<Map<String, Object>>) sent.getValue().get("acheteurs"))
                                .stream().map(m -> m.get("client_id")))
                .contains(buyer);
    }

    private Long seeker(String name, String caseType) {
        Dossier d = new Dossier();
        d.setOrgId(ORG1);
        d.setLeadName(name);
        d.setLeadPhone("+2126000001" + (10 + name.length()));
        d.setCaseType(caseType);
        d.setStatus(DossierStatus.QUALIFIED);
        d.setSearchCriteria(Map.of("cities", List.of("Tanger")));
        return dossierRepository.save(d).getId();
    }

    private static Map<String, Object> result(Long dossierId, int score) {
        return Map.of(
                "client_id",
                dossierId,
                "score_match",
                score,
                "raisons",
                List.of(),
                "alertes",
                List.of());
    }

    @Test
    void brain_indisponible_503() throws Exception {
        when(brainClientService.matchBuyers(any())).thenReturn(Optional.empty());
        mockMvc.perform(withTenantHeaders(post(base() + "/refresh"), ORG1))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void autre_organisation_404() throws Exception {
        mockMvc.perform(withTenantHeaders(get(base()), "ORG2")).andExpect(status().isNotFound());
        mockMvc.perform(withTenantHeaders(post(base() + "/refresh"), "ORG2"))
                .andExpect(status().isNotFound());
    }
}
