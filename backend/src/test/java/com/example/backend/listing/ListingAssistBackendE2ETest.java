package com.example.backend.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.BrainClientService;
import com.example.backend.brain.BrainVisionClient;
import com.example.backend.brain.dto.DoublonResultDto;
import com.example.backend.brain.dto.DupliAnnonceDto;
import com.example.backend.brain.dto.FraudRequest;
import com.example.backend.brain.dto.FraudResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** Vérifications et texte proposé pendant la saisie (brain simulé). Rien n'est enregistré. */
@BackendE2ETest
class ListingAssistBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "org-assist";
    private static final String OTHER = "org-assist-autre";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private AnnonceRepository annonces;
    @MockitoBean private BrainClientService brain;
    @MockitoBean private BrainVisionClient vision;

    private static final String CHECKS = "/api/v1/annonces/assist/checks";
    private static final String DESCRIPTION = "/api/v1/annonces/assist/description";

    private ResultActions call(String path, Map<String, ?> body, String... roles) throws Exception {
        return mockMvc.perform(
                post(path)
                        .header(TENANT_HEADER, ORG)
                        .with(
                                asUser(
                                        ORG,
                                        "agent-1",
                                        roles.length == 0 ? new String[] {"AGENT"} : roles))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private Annonce annonce(String org, String title, AnnonceStatus status) {
        return data.annonceBuilder().withOrgId(org).withTitle(title).withStatus(status).persist();
    }

    private static FraudResponse fraud(int score, String statut, String... alertes) {
        FraudResponse r = new FraudResponse();
        r.setScoreFraude(score);
        r.setStatut(statut);
        r.setAlertes(List.of(alertes));
        return r;
    }

    private static DoublonResultDto pair(Long a, Long b, double similarity, String statut) {
        DoublonResultDto d = new DoublonResultDto();
        d.setAnnonce1(a);
        d.setAnnonce2(b);
        d.setSimilarite(similarity);
        d.setStatut(statut);
        return d;
    }

    /** Même titre, même ville, sans adresse : deux appartements d'une résidence, par exemple. */
    @Test
    void unTroisiemeBienAuMemeTitreSEnregistre() throws Exception {
        for (int i = 0; i < 3; i++) {
            call(
                            "/api/v1/annonces",
                            Map.of(
                                    "title",
                                    "Appartement 3 pièces",
                                    "city",
                                    "Tanger",
                                    "address",
                                    "Malabata"))
                    .andExpect(status().isCreated());
        }
    }

    @Test
    void envoieLOperationEtLaCategorieEnFrancaisAuCalculDeFraude() throws Exception {
        when(brain.analyzeFraud(any())).thenReturn(Optional.of(fraud(0, "SAIN")));
        long before = annonces.count();

        call(
                        CHECKS,
                        Map.of(
                                "category",
                                "STUDIO",
                                "type",
                                "RENT",
                                "city",
                                "Tanger",
                                "price",
                                4500,
                                "surface",
                                38))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fraud.score").value(0))
                .andExpect(jsonPath("$.fraud.statut").value("SAIN"))
                .andExpect(jsonPath("$.fraud.pricePerM2").value(118.0))
                .andExpect(jsonPath("$.duplicate").doesNotExist());

        ArgumentCaptor<FraudRequest> sent = ArgumentCaptor.forClass(FraudRequest.class);
        verify(brain).analyzeFraud(sent.capture());
        assertThat(sent.getValue().getTransaction()).isEqualTo("RENT");
        assertThat(sent.getValue().getTypeBien()).isEqualTo("STUDIO");
        assertThat(annonces.count()).isEqualTo(before);
    }

    @Test
    void sansPrixOuSurfaceLeRisqueNEstPasCalcule() throws Exception {
        call(CHECKS, Map.of("price", 1000000))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fraud").doesNotExist());
        call(CHECKS, Map.of("price", 1000000, "surface", 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fraud").doesNotExist());
    }

    @Test
    void trouveLeDoubleDansLAgenceSansComparerAuxArchivesNiAuxAutresAgences() throws Exception {
        Annonce same = annonce(ORG, "Appartement 2 pièces Iberia", AnnonceStatus.DRAFT);
        Annonce edited = annonce(ORG, "Celle que je modifie", AnnonceStatus.DRAFT);
        Annonce archived = annonce(ORG, "Archivée", AnnonceStatus.ARCHIVED);
        Annonce foreign = annonce(OTHER, "Autre agence", AnnonceStatus.PUBLISHED);
        when(brain.tryDetectDuplicates(anyList()))
                .thenReturn(
                        Optional.of(
                                List.of(
                                        pair(-1L, same.getId(), 96.2, "DOUBLON_CERTAIN"),
                                        pair(same.getId(), 999L, 99.0, "DOUBLON_CERTAIN"))));

        call(CHECKS, Map.of("title", "Appartement 2 pièces", "annonceId", edited.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate.annonceId").value(same.getId()))
                .andExpect(jsonPath("$.duplicate.title").value("Appartement 2 pièces Iberia"))
                .andExpect(jsonPath("$.duplicate.similarity").value(96.2))
                .andExpect(jsonPath("$.duplicate.statut").value("DOUBLON_CERTAIN"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DupliAnnonceDto>> sent = ArgumentCaptor.forClass(List.class);
        verify(brain).tryDetectDuplicates(sent.capture());
        assertThat(sent.getValue())
                .extracting(DupliAnnonceDto::getId)
                .contains(-1L, same.getId())
                .doesNotContain(edited.getId(), archived.getId(), foreign.getId());
    }

    @Test
    void serviceArreteLesVerificationsSontVidesEtLaSaisieContinue() throws Exception {
        annonce(ORG, "Une annonce", AnnonceStatus.DRAFT);
        when(brain.analyzeFraud(any())).thenReturn(Optional.empty());
        when(brain.tryDetectDuplicates(anyList())).thenReturn(Optional.empty());

        call(CHECKS, Map.of("title", "Villa avec jardin", "price", 2000000, "surface", 200))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fraud").doesNotExist())
                .andExpect(jsonPath("$.duplicate").doesNotExist());
    }

    @Test
    void proposeUnTexteAPartirDeLaFiche() throws Exception {
        when(vision.describe(any(), anyList(), eq(true)))
                .thenReturn(
                        new BrainVisionClient.Result(
                                BrainVisionClient.Outcome.OK,
                                Map.of("description", "Bel appartement.", "engine", "openai"),
                                null));

        call(
                        DESCRIPTION,
                        Map.of(
                                "category",
                                "APARTMENT",
                                "type",
                                "SALE",
                                "district",
                                "Marshan",
                                "features",
                                List.of("cuisine_equipee", "inconnu"),
                                "brief",
                                true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Bel appartement."))
                .andExpect(jsonPath("$.ai").value(true));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> facts = ArgumentCaptor.forClass(Map.class);
        verify(vision).describe(facts.capture(), eq(List.of()), eq(true));
        assertThat(facts.getValue())
                .containsEntry("category", "appartement")
                .containsEntry("type", "à vendre")
                .containsEntry("district", "Marshan")
                .containsEntry("features", List.of("cuisine équipée"))
                .doesNotContainKeys("rooms", "surface");
    }

    @Test
    void texteImpossibleSansServiceEtJamaisSurLAnnonceDUneAutreAgence() throws Exception {
        when(vision.describe(any(), anyList(), eq(false)))
                .thenReturn(
                        new BrainVisionClient.Result(
                                BrainVisionClient.Outcome.UNAVAILABLE, null, "arrêté"));
        call(DESCRIPTION, Map.of("category", "VILLA")).andExpect(status().isServiceUnavailable());

        Annonce foreign = annonce(OTHER, "Autre agence", AnnonceStatus.PUBLISHED);
        call(DESCRIPTION, Map.of("annonceId", foreign.getId())).andExpect(status().isNotFound());
    }

    @Test
    void reserveAuxMembresDeLAgence() throws Exception {
        call(CHECKS, Map.of("title", "x"), "OWNER").andExpect(status().isForbidden());
        call(DESCRIPTION, Map.of("title", "x"), "OWNER").andExpect(status().isForbidden());
    }
}
