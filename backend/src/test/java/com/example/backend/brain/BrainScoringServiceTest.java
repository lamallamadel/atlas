package com.example.backend.brain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.brain.dto.DoublonResultDto;
import com.example.backend.brain.dto.FraudResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceAnalysis;
import com.example.backend.repository.AnnonceRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BrainScoringServiceTest {

    @Mock private BrainClientService brainClientService;
    @Mock private AnnonceRepository annonceRepository;

    /** Ligne d'analyse de l'annonce 10, et nombre d'écritures. */
    private final AnnonceAnalysis row = new AnnonceAnalysis(10L);

    private int writes;

    private final AnnonceAnalysisService analyses =
            new AnnonceAnalysisService(null) {
                @Override
                public void update(Long annonceId, Consumer<AnnonceAnalysis> change) {
                    assertThat(annonceId).isEqualTo(10L);
                    writes++;
                    change.accept(row);
                }
            };

    private BrainScoringService service;

    @BeforeEach
    void setUp() {
        service =
                new BrainScoringService(
                        brainClientService, annonceRepository, analyses, new ObjectMapper());
    }

    private static Annonce annonce(long id) {
        Annonce a = new Annonce();
        a.setId(id);
        a.setOrgId("org-1");
        a.setTitle("Appartement " + id);
        a.setDescription("Bel appartement");
        return a;
    }

    private static DoublonResultDto doublon(long a1, long a2, double similarite, String statut) {
        DoublonResultDto d = new DoublonResultDto();
        d.setAnnonce1(a1);
        d.setAnnonce2(a2);
        d.setSimilarite(similarite);
        d.setStatut(statut);
        return d;
    }

    @Test
    void applyDuplicateResult_keepsClosestDuplicate() {
        BrainScoringService.applyDuplicateResult(
                row,
                List.of(
                        doublon(10, 3, 88.0, "DOUBLON_PROBABLE"),
                        doublon(7, 10, 97.5, "DOUBLON_CERTAIN"),
                        doublon(3, 7, 99.0, "DOUBLON_CERTAIN"))); // ne concerne pas l'annonce 10

        assertThat(row.getDuplicateOfId()).isEqualTo(7L);
        assertThat(row.getDuplicateSimilarity()).isEqualTo(97.5);
        assertThat(row.getDuplicateStatut()).isEqualTo("DOUBLON_CERTAIN");
    }

    @Test
    void applyDuplicateResult_clearsFlagWhenNoLongerDuplicate() {
        row.setDuplicate(7L, 97.5, "DOUBLON_CERTAIN");

        BrainScoringService.applyDuplicateResult(
                row, List.of(doublon(3, 7, 99.0, "DOUBLON_CERTAIN")));

        assertThat(row.getDuplicateOfId()).isNull();
        assertThat(row.getDuplicateSimilarity()).isNull();
        assertThat(row.getDuplicateStatut()).isNull();
    }

    @Test
    void applyDuplicateResult_doesNotTouchFraudFields() {
        row.setFraud(5, "SAIN", List.of());

        BrainScoringService.applyDuplicateResult(
                row, List.of(doublon(10, 7, 97.5, "DOUBLON_CERTAIN")));

        assertThat(row.getFraudStatut()).isEqualTo("SAIN");
        assertThat(row.getFraudScore()).isEqualTo(5);
    }

    @Test
    void duplicateCheck_brainDown_keepsPreviousResult() {
        Annonce a = annonce(10);
        row.setDuplicate(7L, 97.5, "DOUBLON_CERTAIN");
        when(annonceRepository.findById(10L)).thenReturn(Optional.of(a));
        when(annonceRepository.findTop50ByOrgIdAndStatusNotOrderByCreatedAtDesc(
                        "org-1", com.example.backend.entity.enums.AnnonceStatus.ARCHIVED))
                .thenReturn(List.of(a, annonce(7)));
        when(brainClientService.tryDetectDuplicates(anyList())).thenReturn(Optional.empty());

        service.triggerDuplicateCheckAsync(10L);

        assertThat(writes).isZero();
        assertThat(row.getDuplicateOfId()).isEqualTo(7L);
        assertThat(row.getDuplicateStatut()).isEqualTo("DOUBLON_CERTAIN");
    }

    @Test
    void duplicateCheck_savesDetectedDuplicate() {
        Annonce a = annonce(10);
        when(annonceRepository.findById(10L)).thenReturn(Optional.of(a));
        when(annonceRepository.findTop50ByOrgIdAndStatusNotOrderByCreatedAtDesc(
                        "org-1", com.example.backend.entity.enums.AnnonceStatus.ARCHIVED))
                .thenReturn(List.of(a, annonce(7)));
        when(brainClientService.tryDetectDuplicates(anyList()))
                .thenReturn(Optional.of(List.of(doublon(10, 7, 91.0, "DOUBLON_PROBABLE"))));

        service.triggerDuplicateCheckAsync(10L);

        verify(annonceRepository, never()).save(any());
        assertThat(writes).isEqualTo(1);
        assertThat(row.getDuplicateOfId()).isEqualTo(7L);
        assertThat(row.getDuplicateStatut()).isEqualTo("DOUBLON_PROBABLE");
    }

    @Test
    void fraudAnalysis_storesAlertes() {
        Annonce a = annonce(10);
        a.setPrice(new BigDecimal("100000"));
        a.setSurface(100.0);
        a.setCity("Tanger");
        when(annonceRepository.findById(10L)).thenReturn(Optional.of(a));

        FraudResponse response = new FraudResponse();
        response.setStatut("SUSPECT");
        response.setScoreFraude(35);
        response.setAlertes(List.of("Prix/m² très bas (1000 MAD/m²)"));
        when(brainClientService.analyzeFraud(any())).thenReturn(Optional.of(response));

        service.triggerFraudAsync(10L);

        verify(annonceRepository, never()).save(any());
        assertThat(writes).isEqualTo(1);
        assertThat(row.getFraudStatut()).isEqualTo("SUSPECT");
        assertThat(row.getFraudAlertes()).containsExactly("Prix/m² très bas (1000 MAD/m²)");
    }
}
