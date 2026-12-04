package com.example.backend.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Suggestions d'action : observation par défaut, affichage sur décision de l'agence, retour de
 * l'agent, résolution quand la situation change, mesure à la clôture.
 */
@BackendE2ETest
class NextActionBackendE2ETest extends BaseBackendE2ETest {

    private static final String CITY = "Tanger-NA";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private NextActionService service;
    @Autowired private NextActionSignalRepository signals;
    @Autowired private DossierOutcomeService outcomes;
    @Autowired private DossierRepository dossiers;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private String org(String org) {
        TenantContext.setOrgId(org);
        service.forgetEvidence(org);
        return org;
    }

    private Dossier open(String org, DossierStatus status, Long annonceId) {
        return testDataBuilder
                .dossierBuilder()
                .withOrgId(org)
                .withAnnonceId(annonceId)
                .withLeadName("Lead ouvert")
                .withSource(DossierSource.WEB)
                .withStatus(status)
                .persist();
    }

    private Annonce annonce(String org, long price, AnnonceStatus status) {
        return testDataBuilder
                .annonceBuilder()
                .withOrgId(org)
                .withTitle("Appartement " + price)
                .withType(AnnonceType.SALE)
                .withStatus(status)
                .withCategory("Appartement")
                .withCity(CITY)
                .withSurface(100.0)
                .withPrice(new BigDecimal(price))
                .persist();
    }

    /**
     * Dossier clos 10 jours après son arrivée, passé 2 jours en « Nouveau » puis 8 en « Qualifié ».
     */
    private void closed(String org, boolean won, boolean quickCall, Long annonceId) {
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(org)
                        .withAnnonceId(annonceId)
                        .withLeadName("Lead clos")
                        .withSource(DossierSource.WEB)
                        .withStatus(won ? DossierStatus.WON : DossierStatus.LOST)
                        .persist();
        LocalDateTime created = d.getCreatedAt();
        if (quickCall) {
            message(org, d, created.plusMinutes(5));
        }
        history(org, d, "CRM_NEW", "CRM_QUALIFIED", "NEW", "QUALIFIED", created.plusDays(2));
        history(
                org,
                d,
                "CRM_QUALIFIED",
                won ? "CRM_CLOSED_WON" : "CRM_CLOSED_LOST",
                "QUALIFIED",
                won ? "WON" : "LOST",
                created.plusDays(10));
        outcomes.record(d, created.plusDays(10));
    }

    private void message(String org, Dossier d, LocalDateTime at) {
        testDataBuilder
                .messageBuilder()
                .withOrgId(org)
                .withDossier(d)
                .withDirection(MessageDirection.OUTBOUND)
                .withTimestamp(at)
                .persist();
    }

    private void history(
            String org,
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
                org,
                d.getId(),
                fromStatus,
                toStatus,
                from,
                to,
                at,
                at);
    }

    private List<NextActionSignalEntity> signalsOf(Dossier d) {
        return signals.findAll().stream().filter(s -> s.getDossierId().equals(d.getId())).toList();
    }

    @Test
    void unansweredLead_isObservedNotShown_untilTheAgencyTurnsItOn() throws Exception {
        String org = org("ORG-NA-LEAD");
        for (int i = 0; i < 5; i++) {
            closed(org, true, true, null);
        }
        for (int i = 0; i < 5; i++) {
            closed(org, false, false, null);
        }
        Dossier lead = open(org, DossierStatus.NEW, null);
        LocalDateTime now = lead.getCreatedAt().plusMinutes(10);

        // Avant 15 minutes : rien.
        assertThat(service.detect(org, now).raised()).isZero();
        now = lead.getCreatedAt().plusMinutes(40);
        assertThat(service.detect(org, now).raised()).isEqualTo(1);
        // Réévalué : pas de doublon.
        assertThat(service.detect(org, now.plusMinutes(15)).raised()).isZero();

        // Observation par défaut : l'agent ne voit rien.
        mockMvc.perform(
                        get("/api/v1/next-actions?dossierId=" + lead.getId())
                                .header(TENANT_HEADER, org)
                                .with(jwtWithRoles(org, "PRO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        assertThat(signalsOf(lead).get(0).getShownAt()).isNull();

        // Un agent ne règle pas le mode ; le manager l'affiche.
        mockMvc.perform(
                        put("/api/v1/next-actions/mode")
                                .header(TENANT_HEADER, org)
                                .with(jwtWithRoles(org, "PRO"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"mode\":\"ON\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        put("/api/v1/next-actions/mode")
                                .header(TENANT_HEADER, org)
                                .with(jwtWithRoles(org, "MANAGER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"mode\":\"ON\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("ON"));

        String body =
                mockMvc.perform(
                                get("/api/v1/next-actions?dossierId=" + lead.getId())
                                        .header(TENANT_HEADER, org)
                                        .with(jwtWithRoles(org, "PRO")))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[0].rule").value("LEAD_UNANSWERED"))
                        .andExpect(jsonPath("$[0].title").value("Rappeler ce contact"))
                        .andExpect(
                                jsonPath("$[0].message")
                                        .value(
                                                containsString(
                                                        "rappelés en moins de 15\u00a0min sont gagnés"
                                                                + " à 100\u00a0%, les autres à 0\u00a0%")))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(body).get(0).get("id").asLong();
        assertThat(signalsOf(lead).get(0).getShownAt()).isNotNull();

        mockMvc.perform(
                        post("/api/v1/next-actions/" + id + "/feedback")
                                .header(TENANT_HEADER, org)
                                .with(jwtWithRoles(org, "PRO"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"value\":\"DONE\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(
                        get("/api/v1/next-actions?dossierId=" + lead.getId())
                                .header(TENANT_HEADER, org)
                                .with(jwtWithRoles(org, "PRO")))
                .andExpect(jsonPath("$.length()").value(0));

        // L'agent appelle : la situation est corrigée ; puis le dossier est gagné.
        message(org, lead, now.plusMinutes(20));
        DossierStatus before = lead.getStatus();
        assertThat(before).isEqualTo(DossierStatus.NEW);
        assertThat(service.detect(org, now.plusMinutes(30)).cleared()).isEqualTo(1);
        NextActionSignalEntity s = signalsOf(lead).get(0);
        assertThat(s.getResolution()).isEqualTo(NextActionSignalEntity.CLEARED);
        assertThat(s.getFeedback()).isEqualTo(NextActionSignalEntity.DONE);

        lead.setStatus(DossierStatus.WON);
        dossiers.saveAndFlush(lead);
        outcomes.record(lead, now.plusDays(10));

        mockMvc.perform(
                        get("/api/v1/next-actions/report")
                                .header(TENANT_HEADER, org)
                                .with(jwtWithRoles(org, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("ON"))
                .andExpect(jsonPath("$.rules[0].rule").value("LEAD_UNANSWERED"))
                .andExpect(jsonPath("$.rules[0].raised").value(1))
                .andExpect(jsonPath("$.rules[0].cleared").value(1))
                .andExpect(jsonPath("$.rules[0].shown").value(1))
                .andExpect(jsonPath("$.rules[0].done").value(1))
                .andExpect(jsonPath("$.rules[0].clearedClosed").value(1))
                .andExpect(jsonPath("$.rules[0].wonAfterClearedRate").doesNotExist());
    }

    @Test
    void stalledStage_comparesWithTheAgencysWonDossiers_andClosesWithTheDossier() {
        String org = org("ORG-NA-STALL");
        for (int i = 0; i < 5; i++) {
            closed(org, true, true, null);
        }
        Dossier d = open(org, DossierStatus.QUALIFIED, null);
        history(org, d, "CRM_NEW", "CRM_QUALIFIED", "NEW", "QUALIFIED", d.getCreatedAt());

        // 5 jours en « Qualifié » : les gagnés y passent 8 jours, rien à signaler.
        assertThat(service.detect(org, d.getCreatedAt().plusDays(5)).raised()).isZero();
        LocalDateTime now = d.getCreatedAt().plusDays(12);
        assertThat(service.detect(org, now).raised()).isEqualTo(1);
        NextActionSignalEntity s = signalsOf(d).get(0);
        assertThat(s.getRuleCode()).isEqualTo(NextActionService.STAGE_STALLED);
        assertThat(s.getStageCode()).isEqualTo("CRM_QUALIFIED");
        NextActionService.NextAction view = service.view(s, now);
        assertThat(view.message())
                .startsWith("À cette étape depuis 12\u00a0j.")
                .contains("3 dossiers gagnés sur 4 la quittent en moins de 8\u00a0j");

        // Le dossier est perdu sans avoir bougé : la suggestion est close avec lui.
        d.setStatus(DossierStatus.LOST);
        dossiers.saveAndFlush(d);
        history(org, d, "CRM_QUALIFIED", "CRM_CLOSED_LOST", "QUALIFIED", "LOST", now);
        assertThat(service.detect(org, now.plusDays(1)).closed()).isEqualTo(1);
        assertThat(signalsOf(d).get(0).getResolution()).isEqualTo(NextActionSignalEntity.CLOSED);
    }

    @Test
    void priceAboveReference_onlyWhenTheAgencyLosesThoseDeals() {
        String org = org("ORG-NA-PRICE");
        for (int i = 0; i < 4; i++) {
            annonce(org, 1_000_000, AnnonceStatus.PUBLISHED);
        }
        Long aligned = annonce(org, 1_000_000, AnnonceStatus.ARCHIVED).getId();
        Long expensive = annonce(org, 1_300_000, AnnonceStatus.ARCHIVED).getId();
        for (int i = 0; i < 5; i++) {
            closed(org, true, true, aligned);
            closed(org, false, false, expensive);
        }
        Long overpriced = annonce(org, 1_250_000, AnnonceStatus.PUBLISHED).getId();
        Dossier d = open(org, DossierStatus.QUALIFIED, overpriced);

        service.detect(org, d.getCreatedAt().plusHours(1));
        NextActionSignalEntity s =
                signalsOf(d).stream()
                        .filter(
                                x ->
                                        NextActionService.PRICE_ABOVE_REFERENCE.equals(
                                                x.getRuleCode()))
                        .findFirst()
                        .orElseThrow();
        assertThat(service.view(s, LocalDateTime.now()).message())
                .contains("25\u00a0% au-dessus")
                .contains("gagnés à 0\u00a0% (5 dossiers clos), contre 50\u00a0% en moyenne");
    }

    @Test
    void off_detectsNothing() throws Exception {
        String org = org("ORG-NA-OFF");
        mockMvc.perform(
                        put("/api/v1/next-actions/mode")
                                .header(TENANT_HEADER, org)
                                .with(jwtWithRoles(org, "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"mode\":\"OFF\"}"))
                .andExpect(status().isOk());
        TenantContext.setOrgId(org);
        Dossier lead = open(org, DossierStatus.NEW, null);
        assertThat(service.detect(org, lead.getCreatedAt().plusHours(2)).raised()).isZero();
        assertThat(service.mode(org)).isEqualTo(NextActionService.Mode.OFF);
    }
}
