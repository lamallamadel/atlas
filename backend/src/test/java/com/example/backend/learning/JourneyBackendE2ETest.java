package com.example.backend.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.learning.JourneyService.Journey;
import com.example.backend.learning.JourneyService.StepView;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Parcours des dossiers (phase 6) : cohorte d'arrivée suivie dans l'historique des statuts, les
 * rendez-vous et les premiers contacts ; comparaison avec la période précédente ; seuil de 5.
 */
@BackendE2ETest
class JourneyBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "parcours-agence";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private JourneyService journeys;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;

    private final LocalDateTime now = LocalDateTime.now();

    /** Dossier arrivé il y a {@code daysAgo} jours, au statut actuel donné. */
    private Dossier dossier(
            String caseType, DossierSource source, DossierStatus status, String code, int daysAgo) {
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withCaseType(caseType)
                        .withSource(source)
                        .withLeadName("Lead " + daysAgo)
                        .withStatus(status)
                        .persist();
        entityManager.flush();
        jdbc.update(
                "UPDATE dossier SET created_at = ?, updated_at = ?, status_code = ?,"
                        + " assigned_to = ?, assigned_to_name = ? WHERE id = ?",
                now.minusDays(daysAgo),
                now.minusDays(daysAgo),
                code,
                "agent-1",
                "Salma",
                d.getId());
        return d;
    }

    private void history(Dossier d, String from, String to, String toStatus, int daysAgo) {
        jdbc.update(
                "INSERT INTO dossier_status_history (org_id, dossier_id, from_status, to_status,"
                        + " from_code, to_code, transitioned_at, created_at) VALUES (?, ?, 'NEW', ?,"
                        + " ?, ?, ?, ?)",
                ORG,
                d.getId(),
                toStatus,
                from,
                to,
                now.minusDays(daysAgo),
                now.minusDays(daysAgo));
    }

    private void contacted(Dossier d, int daysAgo) {
        testDataBuilder
                .messageBuilder()
                .withOrgId(ORG)
                .withDossier(d)
                .withDirection(MessageDirection.OUTBOUND)
                .withTimestamp(now.minusDays(daysAgo).plusMinutes(10))
                .persist();
    }

    private void appointment(Dossier d, int daysAgo) {
        jdbc.update(
                "INSERT INTO appointment (org_id, dossier_id, start_time, end_time, status,"
                        + " created_at, updated_at) VALUES (?, ?, ?, ?, 'SCHEDULED', ?, ?)",
                ORG,
                d.getId(),
                now.minusDays(daysAgo - 1),
                now.minusDays(daysAgo - 1).plusHours(1),
                now.minusDays(daysAgo),
                now.minusDays(daysAgo));
    }

    /** Dix leads d'achat arrivés il y a 20 jours, à des étapes différentes. */
    private void leadCohort() {
        for (int i = 0; i < 3; i++) {
            Dossier won =
                    dossier(
                            "CRM_LEAD_BUY",
                            DossierSource.WEB,
                            DossierStatus.WON,
                            "CRM_CLOSED_WON",
                            20);
            contacted(won, 20);
            history(won, "CRM_NEW", "CRM_QUALIFIED", "QUALIFIED", 18);
            appointment(won, 15);
            history(won, "CRM_QUALIFIED", "CRM_VISIT_PLANNED", "APPOINTMENT", 15);
            history(won, "CRM_VISIT_PLANNED", "CRM_CLOSED_WON", "WON", 5);
        }
        for (int i = 0; i < 2; i++) {
            Dossier lost =
                    dossier(
                            "CRM_LEAD_BUY",
                            DossierSource.WEB,
                            DossierStatus.LOST,
                            "CRM_CLOSED_LOST",
                            20);
            contacted(lost, 20);
            history(lost, "CRM_NEW", "CRM_QUALIFIED", "QUALIFIED", 18);
            history(lost, "CRM_QUALIFIED", "CRM_CLOSED_LOST", "LOST", 10);
        }
        for (int i = 0; i < 2; i++) {
            contacted(
                    dossier("CRM_LEAD_BUY", DossierSource.PHONE, DossierStatus.NEW, "CRM_NEW", 20),
                    20);
        }
        for (int i = 0; i < 2; i++) {
            Dossier lost =
                    dossier(
                            "CRM_LEAD_BUY",
                            DossierSource.PHONE,
                            DossierStatus.LOST,
                            "CRM_CLOSED_LOST",
                            20);
            history(lost, "CRM_NEW", "CRM_CLOSED_LOST", "LOST", 12);
        }
        dossier("CRM_LEAD_BUY", DossierSource.PHONE, DossierStatus.NEW, "CRM_NEW", 20);
        entityManager.clear();
    }

    private static Map<String, StepView> byKey(Journey j) {
        return j.steps().stream().collect(Collectors.toMap(StepView::key, Function.identity()));
    }

    @Test
    void followsTheCohortStepByStepWithDelaysAndWhereDossiersStop() {
        leadCohort();

        Journey j = journeys.forOrg(ORG, 3, null, now);

        assertThat(j.arrived()).isEqualTo(10);
        assertThat(j.open()).isEqualTo(3);
        // Parcours de leads : ni offre ni compromis suivis, ces étapes ne sont pas montrées.
        assertThat(j.steps())
                .extracting(StepView::key)
                .containsExactly("ARRIVED", "CONTACTED", "QUALIFIED", "VISIT", "WON");
        Map<String, StepView> s = byKey(j);
        assertThat(s.get("CONTACTED").reached()).isEqualTo(7);
        assertThat(s.get("CONTACTED").shareOfBase()).isEqualTo(0.7);
        assertThat(s.get("QUALIFIED").reached()).isEqualTo(5);
        assertThat(s.get("QUALIFIED").fromPrevious()).isEqualTo(0.714);
        assertThat(s.get("QUALIFIED").medianDays()).isEqualTo(2.0);
        assertThat(s.get("VISIT").reached()).isEqualTo(3);
        assertThat(s.get("VISIT").fromPrevious()).isEqualTo(0.6);
        // Moins de 5 dossiers à la visite : pas de délai médian.
        assertThat(s.get("VISIT").medianDays()).isNull();
        assertThat(s.get("WON").reached()).isEqualTo(3);
        assertThat(s.get("WON").fromPrevious()).isNull();
        assertThat(s.get("ARRIVED").lostHere()).isEqualTo(2);
        assertThat(s.get("ARRIVED").openHere()).isEqualTo(1);
        assertThat(s.get("CONTACTED").openHere()).isEqualTo(2);
        assertThat(s.get("QUALIFIED").lostHere()).isEqualTo(2);
        assertThat(j.biggestDrop()).isEqualTo("VISIT");
        assertThat(j.medianFirstContactMinutes()).isEqualTo(10.0);
    }

    @Test
    void comparesWithThePreviousPeriodOfTheSameLength() {
        leadCohort();
        for (int i = 0; i < 5; i++) {
            Dossier old =
                    dossier(
                            "CRM_LEAD_BUY",
                            DossierSource.WEB,
                            i == 0 ? DossierStatus.WON : DossierStatus.NEW,
                            i == 0 ? "CRM_CLOSED_WON" : "CRM_NEW",
                            120);
            if (i == 0) {
                history(old, "CRM_NEW", "CRM_CLOSED_WON", "WON", 100);
            }
        }
        // Hors des deux périodes : ignoré.
        dossier("CRM_LEAD_BUY", DossierSource.WEB, DossierStatus.NEW, "CRM_NEW", 300);
        entityManager.clear();

        Journey j = journeys.forOrg(ORG, 3, null, now);

        assertThat(j.arrived()).isEqualTo(10);
        assertThat(j.previousArrived()).isEqualTo(5);
        assertThat(byKey(j).get("WON").shareOfBase()).isEqualTo(0.3);
        assertThat(byKey(j).get("WON").previousShare()).isEqualTo(0.2);
        assertThat(j.previousMedianFirstContactMinutes()).isNull();
    }

    @Test
    void mandateDossiersShowOfferAndCompromise() {
        for (int i = 0; i < 6; i++) {
            // Statut actuel = dernier état de l'historique, projeté comme le fait l'application.
            String code =
                    i == 0 ? "CRM_COMPROMISE_SIGNED" : i < 4 ? "CRM_OFFER_RECEIVED" : "CRM_LISTED";
            Dossier m =
                    dossier(
                            "CRM_MANDATE_SALE",
                            DossierSource.WEB,
                            i < 4 ? DossierStatus.APPOINTMENT : DossierStatus.QUALIFIED,
                            code,
                            30);
            history(m, "CRM_MANDATE_PENDING", "CRM_MANDATE_SIGNED", "QUALIFIED", 28);
            history(m, "CRM_MANDATE_SIGNED", "CRM_LISTED", "QUALIFIED", 25);
            if (i < 4) {
                history(m, "CRM_LISTED", "CRM_OFFER_RECEIVED", "QUALIFIED", 10);
            }
            if (i == 0) {
                history(m, "CRM_OFFER_RECEIVED", "CRM_COMPROMISE_SIGNED", "QUALIFIED", 5);
            }
        }
        entityManager.clear();

        Map<String, StepView> s = byKey(journeys.forOrg(ORG, 3, null, now));

        assertThat(s).containsKeys("OFFER", "COMPROMISE");
        assertThat(s.get("OFFER").base()).isEqualTo(6);
        assertThat(s.get("OFFER").reached()).isEqualTo(4);
        assertThat(s.get("COMPROMISE").reached()).isEqualTo(1);
        assertThat(s.get("COMPROMISE").fromPrevious()).isNull();
        // Une offre reçue sans étape « visite » compte la visite (étape précédente).
        assertThat(s.get("VISIT").reached()).isEqualTo(4);
        assertThat(s.get("QUALIFIED").openHere()).isEqualTo(2);
    }

    /** SF-03 EX-CRM-090 : la location a ses propres étapes, la vente garde les siennes. */
    @Test
    void CA_CRM_51_rentMandatesShowApplicationAndLandlordApproval_notOfferNorCompromise() {
        // Huit mandats de location : six candidatures, dont deux accords du bailleur, dont un
        // bail signé et gagné ; deux restés en commercialisation, avec une visite.
        for (int i = 0; i < 8; i++) {
            boolean won = i == 0;
            boolean approved = i < 2;
            boolean applied = i < 6;
            String code =
                    won
                            ? "CRM_CLOSED_WON"
                            : approved
                                    ? "CRM_LANDLORD_APPROVED"
                                    : applied ? "CRM_APPLICATION_RECEIVED" : "CRM_LISTED";
            Dossier m =
                    dossier(
                            "CRM_MANDATE_RENT",
                            DossierSource.WEB,
                            won
                                    ? DossierStatus.WON
                                    : applied ? DossierStatus.APPOINTMENT : DossierStatus.QUALIFIED,
                            code,
                            30);
            history(m, "CRM_MANDATE_PENDING", "CRM_MANDATE_SIGNED", "QUALIFIED", 28);
            history(m, "CRM_MANDATE_SIGNED", "CRM_LISTED", "QUALIFIED", 25);
            if (applied) {
                history(m, "CRM_LISTED", "CRM_APPLICATION_RECEIVED", "APPOINTMENT", 12);
            } else {
                appointment(m, 15);
            }
            if (approved) {
                history(
                        m,
                        "CRM_APPLICATION_RECEIVED",
                        "CRM_APPLICATION_COMPLETE",
                        "APPOINTMENT",
                        9);
                history(m, "CRM_APPLICATION_COMPLETE", "CRM_LANDLORD_APPROVED", "APPOINTMENT", 6);
            }
            if (won) {
                history(m, "CRM_LANDLORD_APPROVED", "CRM_LEASE_SIGNED", "APPOINTMENT", 4);
                history(m, "CRM_LEASE_SIGNED", "CRM_CLOSED_WON", "WON", 2);
            }
        }
        entityManager.clear();

        Journey rentOnly = journeys.forOrg(ORG, 3, null, now);
        // Ni « Offre » ni « Compromis » : aucun dossier de la période ne suit ces étapes.
        assertThat(rentOnly.steps())
                .extracting(StepView::key)
                .containsExactly(
                        "ARRIVED",
                        "CONTACTED",
                        "QUALIFIED",
                        "VISIT",
                        "APPLICATION",
                        "LANDLORD_APPROVAL",
                        "WON");
        Map<String, StepView> r = byKey(rentOnly);
        assertThat(r.get("APPLICATION").label()).isEqualTo("Candidature");
        assertThat(r.get("LANDLORD_APPROVAL").label()).isEqualTo("Accord du bailleur");
        assertThat(r.get("APPLICATION").base()).isEqualTo(8);
        assertThat(r.get("APPLICATION").reached()).isEqualTo(6);
        // La candidature suit la visite : 8 dossiers ont eu une visite, 6 une candidature.
        assertThat(r.get("VISIT").reached()).isEqualTo(8);
        assertThat(r.get("APPLICATION").fromPrevious()).isEqualTo(0.75);
        assertThat(r.get("APPLICATION").openHere()).isEqualTo(4);
        assertThat(r.get("LANDLORD_APPROVAL").reached()).isEqualTo(2);
        assertThat(r.get("LANDLORD_APPROVAL").fromPrevious()).isEqualTo(0.333);
        assertThat(r.get("LANDLORD_APPROVAL").openHere()).isEqualTo(1);
        assertThat(r.get("WON").reached()).isEqualTo(1);
        // Deux dossiers seulement ont atteint l'accord du bailleur : pas de taux sous cinq.
        assertThat(r.get("WON").fromPrevious()).isNull();

        // Avec six mandats de vente, chaque parcours garde ses étapes et ses dossiers.
        for (int i = 0; i < 6; i++) {
            Dossier m =
                    dossier(
                            "CRM_MANDATE_SALE",
                            DossierSource.WEB,
                            DossierStatus.APPOINTMENT,
                            "CRM_COMPROMISE_SIGNED",
                            30);
            history(m, "CRM_MANDATE_PENDING", "CRM_MANDATE_SIGNED", "QUALIFIED", 28);
            history(m, "CRM_MANDATE_SIGNED", "CRM_LISTED", "QUALIFIED", 25);
            history(m, "CRM_LISTED", "CRM_OFFER_RECEIVED", "QUALIFIED", 10);
            history(m, "CRM_OFFER_RECEIVED", "CRM_COMPROMISE_SIGNED", "QUALIFIED", 5);
        }
        entityManager.clear();

        Journey mixed = journeys.forOrg(ORG, 3, null, now);
        assertThat(mixed.steps())
                .extracting(StepView::key)
                .containsExactly(
                        "ARRIVED",
                        "CONTACTED",
                        "QUALIFIED",
                        "VISIT",
                        "OFFER",
                        "COMPROMISE",
                        "APPLICATION",
                        "LANDLORD_APPROVAL",
                        "WON");
        Map<String, StepView> m = byKey(mixed);
        assertThat(m.get("OFFER").label()).isEqualTo("Offre");
        assertThat(m.get("COMPROMISE").label()).isEqualTo("Compromis");
        assertThat(m.get("OFFER").base()).isEqualTo(6);
        assertThat(m.get("OFFER").reached()).isEqualTo(6);
        assertThat(m.get("COMPROMISE").base()).isEqualTo(6);
        assertThat(m.get("COMPROMISE").reached()).isEqualTo(6);
        assertThat(m.get("COMPROMISE").fromPrevious()).isEqualTo(1.0);
        // Les étapes de la location ne bougent pas : un bail signé n'est pas un compromis.
        assertThat(m.get("APPLICATION").base()).isEqualTo(8);
        assertThat(m.get("APPLICATION").reached()).isEqualTo(6);
        assertThat(m.get("APPLICATION").fromPrevious()).isEqualTo(0.75);
        assertThat(m.get("LANDLORD_APPROVAL").reached()).isEqualTo(2);
        // « Gagnés » suit la dernière étape de chaque parcours : 6 compromis et 2 accords du
        // bailleur, dont 1 dossier gagné.
        assertThat(m.get("WON").base()).isEqualTo(14);
        assertThat(m.get("WON").fromPrevious()).isEqualTo(0.125);
    }

    @Test
    void breaksDownBySourceAndAgentAndFiltersOnASource() {
        leadCohort();
        dossier("CRM_LEAD_B2B_DEMO", DossierSource.WEB, DossierStatus.NEW, "B2B_NEW", 5);
        entityManager.clear();

        Journey all = journeys.forOrg(ORG, 3, null, now);
        // Démos B2B de la plateforme : hors parcours des agences.
        assertThat(all.arrived()).isEqualTo(10);
        var web =
                all.bySource().stream()
                        .filter(b -> b.key().equals("WEB"))
                        .findFirst()
                        .orElseThrow();
        assertThat(web.label()).isEqualTo("Site et portail");
        assertThat(web.arrived()).isEqualTo(5);
        assertThat(web.wonRate()).isEqualTo(0.6);
        assertThat(web.visitRate()).isEqualTo(0.6);
        assertThat(web.medianFirstContactMinutes()).isEqualTo(10.0);
        var phone =
                all.bySource().stream()
                        .filter(b -> b.key().equals("PHONE"))
                        .findFirst()
                        .orElseThrow();
        assertThat(phone.contactedRate()).isEqualTo(0.4);
        assertThat(phone.medianFirstContactMinutes()).isNull();
        assertThat(all.byAgent()).hasSize(1);
        assertThat(all.byAgent().get(0).label()).isEqualTo("Salma");

        Journey phoneOnly = journeys.forOrg(ORG, 3, "PHONE", now);
        assertThat(phoneOnly.arrived()).isEqualTo(5);
        // Période inconnue : 3 mois.
        assertThat(journeys.forOrg(ORG, 7, null, now).months()).isEqualTo(3);
    }

    @Test
    void reservedToManagers() throws Exception {
        mockMvc.perform(
                        get("/api/v1/learning/journey")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtWithRoles(ORG, "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.months").value(3))
                .andExpect(jsonPath("$.arrived").value(0))
                .andExpect(jsonPath("$.minSample").value(5));
        mockMvc.perform(
                        get("/api/v1/learning/journey")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtWithRoles(ORG, "PRO")))
                .andExpect(status().isForbidden());
    }
}
