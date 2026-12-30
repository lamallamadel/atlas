package com.example.backend.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** « Pourquoi on gagne » : taux par segment, seuil d'effectif, temps par étape, raisons. */
@BackendE2ETest
class WinLossBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-WINLOSS";
    private static final String CITY = "Tanger-WL";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private DossierOutcomeService outcomes;
    @Autowired private WinLossService service;
    @Autowired private DossierRepository dossiers;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void tenant() {
        TenantContext.setOrgId(ORG);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private Annonce annonce(long price, AnnonceStatus status) {
        return testDataBuilder
                .annonceBuilder()
                .withOrgId(ORG)
                .withTitle("Appartement " + price)
                .withType(AnnonceType.SALE)
                .withStatus(status)
                .withCategory("Appartement")
                .withCity(CITY)
                .withSurface(100.0)
                .withPrice(new BigDecimal(price))
                .persist();
    }

    /** Un dossier clos 10 jours après son arrivée, passé par « Qualifié » au bout de 2 jours. */
    private Dossier closed(
            DossierSource source, boolean won, String reason, Long annonceId, boolean quickCall) {
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withAnnonceId(annonceId)
                        .withLeadName("Lead " + source)
                        .withSource(source)
                        .withStatus(won ? DossierStatus.WON : DossierStatus.LOST)
                        .persist();
        if (won) {
            d.setWonReason(reason);
        } else {
            d.setLossReason(reason);
        }
        d = dossiers.save(d);
        LocalDateTime created = d.getCreatedAt();
        if (quickCall) {
            testDataBuilder
                    .messageBuilder()
                    .withOrgId(ORG)
                    .withDossier(d)
                    .withDirection(MessageDirection.OUTBOUND)
                    .withTimestamp(created.plusMinutes(10))
                    .persist();
        }
        history(d, "CRM_NEW", "CRM_QUALIFIED", "NEW", "QUALIFIED", created.plusDays(2));
        history(
                d,
                "CRM_QUALIFIED",
                won ? "CRM_CLOSED_WON" : "CRM_CLOSED_LOST",
                "QUALIFIED",
                won ? "WON" : "LOST",
                created.plusDays(10));
        outcomes.record(d, created.plusDays(10));
        return d;
    }

    private void history(
            Dossier d,
            String from,
            String to,
            String fromStatus,
            String toStatus,
            LocalDateTime at) {
        jdbc.update(
                "INSERT INTO dossier_status_history (org_id, dossier_id, from_status, to_status,"
                        + " from_code, to_code, transitioned_at, created_at) VALUES (?, ?, ?, ?, ?, ?,"
                        + " ?, ?)",
                ORG,
                d.getId(),
                fromStatus,
                toStatus,
                from,
                to,
                at,
                at);
    }

    private static <T> Map<String, T> byKey(java.util.List<T> list, Function<T, String> key) {
        return list.stream().collect(Collectors.toMap(key, x -> x));
    }

    @Test
    void winLoss_ratesBySegment_onlyAboveTheMinimumSample() {
        // Repère : quatre annonces publiées à 10 000 MAD/m².
        for (int i = 0; i < 4; i++) {
            annonce(1_000_000, AnnonceStatus.PUBLISHED);
        }
        Long aligned = annonce(1_000_000, AnnonceStatus.ARCHIVED).getId();
        Long expensive = annonce(1_300_000, AnnonceStatus.ARCHIVED).getId();

        // Site : 6 dossiers, 4 gagnés (appelés en 10 min), 2 perdus sans appel.
        for (int i = 0; i < 4; i++) {
            closed(DossierSource.WEB, true, "PRICE_AGREED", aligned, true);
        }
        closed(DossierSource.WEB, false, "PRICE_TOO_HIGH", expensive, false);
        closed(DossierSource.WEB, false, null, expensive, false);
        // Téléphone : 3 dossiers, 1 gagné — trop peu pour un taux.
        closed(DossierSource.PHONE, true, "PRICE_AGREED", null, false);
        closed(DossierSource.PHONE, false, "PRICE_TOO_HIGH", null, false);
        closed(DossierSource.PHONE, false, "PRICE_TOO_HIGH", null, false);

        WinLossService.WinLoss r = service.forOrg(ORG, 12);

        assertThat(r.closed()).isEqualTo(9);
        assertThat(r.won()).isEqualTo(5);
        assertThat(r.winRate()).isEqualTo(0.556);
        assertThat(r.medianDaysToWin()).isEqualTo(10.0);
        assertThat(r.reasonCoverage()).isEqualTo(0.889);

        Map<String, WinLossService.Segment> source =
                byKey(r.bySource(), WinLossService.Segment::key);
        assertThat(source.get("WEB").winRate()).isEqualTo(0.667);
        assertThat(source.get("PHONE").closed()).isEqualTo(3);
        assertThat(source.get("PHONE").winRate()).isNull();
        assertThat(source.get("WEB").label()).isEqualTo("Site et portail");

        Map<String, WinLossService.Segment> contact =
                byKey(r.byFirstContact(), WinLossService.Segment::key);
        assertThat(contact.get("UNDER_15_MIN").closed()).isEqualTo(4);
        assertThat(contact.get("UNDER_15_MIN").won()).isEqualTo(4);
        assertThat(contact.get("NONE").closed()).isEqualTo(5);
        assertThat(contact.get("NONE").winRate()).isEqualTo(0.2);

        Map<String, WinLossService.Segment> price =
                byKey(r.byPriceGap(), WinLossService.Segment::key);
        assertThat(price.get("ALIGNED").won()).isEqualTo(4);
        assertThat(price.get("WELL_ABOVE").closed()).isEqualTo(2);
        assertThat(price.get("WELL_ABOVE").won()).isZero();
        assertThat(r.withoutPriceReference()).isEqualTo(3);

        Map<String, WinLossService.Stage> stages = byKey(r.stages(), WinLossService.Stage::code);
        assertThat(r.stages().get(0).code()).isEqualTo("CRM_NEW");
        assertThat(stages.get("CRM_NEW").wonMedianDays()).isEqualTo(2.0);
        assertThat(stages.get("CRM_QUALIFIED").wonMedianDays()).isEqualTo(8.0);
        // 4 perdus : sous le seuil, pas de médiane.
        assertThat(stages.get("CRM_QUALIFIED").lostCount()).isEqualTo(4);
        assertThat(stages.get("CRM_QUALIFIED").lostMedianDays()).isNull();

        assertThat(r.lostReasons().get(0).code()).isEqualTo("PRICE_TOO_HIGH");
        assertThat(r.lostReasons().get(0).count()).isEqualTo(3);
        assertThat(r.lostReasons().get(r.lostReasons().size() - 1).label())
                .isEqualTo("Sans raison indiquée");
        assertThat(r.wonReasons()).hasSize(1);
        // Raison absente des listes de l'agence : jamais son code.
        assertThat(r.wonReasons().get(0).label()).isEqualTo("Raison hors liste");
    }

    @Test
    void endpoint_isForAdminsAndManagers() throws Exception {
        closed(DossierSource.WEB, true, null, null, true);
        mockMvc.perform(
                        get("/api/v1/learning/win-loss?months=6")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtWithRoles(ORG, "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.months").value(6))
                .andExpect(jsonPath("$.closed").value(1))
                .andExpect(jsonPath("$.winRate").doesNotExist())
                .andExpect(jsonPath("$.minSample").value(5));
        mockMvc.perform(
                        get("/api/v1/learning/win-loss")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtWithRoles(ORG, "PRO")))
                .andExpect(status().isForbidden());
        // Période inconnue : 12 mois.
        assertThat(service.forOrg(ORG, 7).months()).isEqualTo(12);
    }
}
