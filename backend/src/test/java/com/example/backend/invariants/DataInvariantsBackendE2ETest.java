package com.example.backend.invariants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Chaque règle de {@link DataInvariants} détecte la donnée cassée qu'elle décrit (et une base
 * cohérente n'en viole aucune). Les données sont cassées exprès : la classe est dispensée du
 * contrôle automatique de fin de test.
 */
@BackendE2ETest
@SkipDataInvariants("ce test fabrique des données incohérentes pour vérifier les règles")
class DataInvariantsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-001";
    private static final String OTHER = "ORG-AUTRE";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    private final Timestamp now = Timestamp.valueOf(LocalDateTime.now());

    private Dossier dossier(DossierStatus status) {
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Invariant")
                        .withLeadPhone("+212699" + System.nanoTime() % 1_000_000)
                        .withStatus(status)
                        .persist();
        entityManager.flush();
        return d;
    }

    private List<String> violated() {
        entityManager.flush();
        return new DataInvariants(jdbc)
                .check().stream().map(DataInvariants.Violation::rule).toList();
    }

    @Test
    void coherentData_violatesNothing() {
        dossier(DossierStatus.QUALIFIED);
        assertThat(violated()).isEmpty();
    }

    @Test
    void listingHeldByAtlasButOnline() {
        Long id =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId(ORG)
                        .withStatus(com.example.backend.entity.enums.AnnonceStatus.PUBLISHED)
                        .persist()
                        .getId();
        entityManager.flush();
        jdbc.update("UPDATE annonce SET platform_held_at = ? WHERE id = ?", now, id);
        assertThat(violated()).contains("annonce-bloquee-hors-ligne");
    }

    @Test
    void pastRoleWithoutPersonOnQualifiedDossier() {
        Dossier d = dossier(DossierStatus.QUALIFIED);
        jdbc.update(
                "INSERT INTO opportunity (org_id, kind, created_at, updated_at)"
                        + " VALUES (?, 'PURCHASE', ?, ?)",
                ORG,
                now,
                now);
        Long opportunity =
                jdbc.queryForObject(
                        "SELECT MAX(id) FROM opportunity WHERE org_id = ?", Long.class, ORG);
        jdbc.update(
                "INSERT INTO partie_prenante (org_id, dossier_id, role, started_at, ended_at,"
                        + " created_at, updated_at) VALUES (?, ?, 'BUYER', ?, ?, ?, ?)",
                ORG,
                d.getId(),
                now,
                now,
                now,
                now);
        assertThat(violated()).doesNotContain("role-avec-personne");
        jdbc.update("UPDATE dossier SET opportunity_id = ? WHERE id = ?", opportunity, d.getId());
        assertThat(violated()).contains("role-avec-personne");
    }

    @Test
    void historyOfAnotherAgency() {
        Dossier d = dossier(DossierStatus.QUALIFIED);
        // La base refuse elle-même ce lien depuis V237.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO dossier_status_history (org_id, dossier_id,"
                                                + " from_status, to_status, from_code, to_code,"
                                                + " transitioned_at, created_at) VALUES (?, ?, 'NEW',"
                                                + " 'QUALIFIED', 'CRM_NEW', 'CRM_QUALIFIED', ?, ?)",
                                        OTHER,
                                        d.getId(),
                                        now,
                                        now))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase("fk_dossier_status_history_dossier"));
    }

    @Test
    void lastHistoryDisagreesWithTheStatus() {
        Dossier d = dossier(DossierStatus.NEW);
        jdbc.update(
                "INSERT INTO dossier_status_history (org_id, dossier_id, from_status, to_status,"
                        + " from_code, to_code, transitioned_at, created_at) VALUES (?, ?, 'NEW',"
                        + " 'QUALIFIED', 'CRM_NEW', 'CRM_QUALIFIED', ?, ?)",
                ORG,
                d.getId(),
                now,
                now);
        assertThat(violated()).contains("historique-dernier-statut");
    }

    @Test
    void clientSpaceMessageOfAnotherAgency() {
        Dossier d = dossier(DossierStatus.QUALIFIED);
        // La base refuse elle-même ce lien depuis V236.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO client_secure_message (org_id, dossier_id,"
                                                + " from_client, encrypted_content, created_at) VALUES"
                                                + " (?, ?, TRUE, 'x', ?)",
                                        OTHER,
                                        d.getId(),
                                        now))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase("fk_client_secure_message_dossier"));
    }

    @Test
    void acceptedClientRequestWithoutAppointment() {
        Dossier d = dossier(DossierStatus.QUALIFIED);
        jdbc.update(
                "INSERT INTO client_appointment_request (org_id, dossier_id, proposed_start_time,"
                        + " proposed_end_time, status, created_at) VALUES (?, ?, ?, ?, 'ACCEPTED', ?)",
                ORG,
                d.getId(),
                now,
                Timestamp.valueOf(now.toLocalDateTime().plusHours(1)),
                now);
        assertThat(violated()).contains("espace-client-demande-acceptee");
    }

    @Test
    void outcomeOfAnOpenDossier() {
        Dossier d = dossier(DossierStatus.QUALIFIED);
        jdbc.update(
                "INSERT INTO dossier_outcome (org_id, dossier_id, outcome, dossier_created_at,"
                        + " closed_at, days_to_close, learnable, feature_version, created_at,"
                        + " updated_at) VALUES (?, ?, 'WON', ?, ?, 0, FALSE, 'v2-h72', ?, ?)",
                ORG,
                d.getId(),
                now,
                now,
                now,
                now);
        assertThat(violated()).contains("issue-dossier-clos");
    }

    @Test
    void closingConditionOfAnotherAgency() {
        Dossier d = dossier(DossierStatus.APPOINTMENT);
        // La base refuse elle-même ce lien depuis V236.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO closing_condition (org_id, dossier_id, code,"
                                                + " label, party, status, position, remind_client,"
                                                + " reminder_count, created_at, updated_at) VALUES (?,"
                                                + " ?, 'CREDIT', 'Crédit', 'BUYER', 'PENDING', 0,"
                                                + " FALSE, 0, ?, ?)",
                                        OTHER,
                                        d.getId(),
                                        now,
                                        now))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase("fk_closing_condition_dossier"));
    }

    @Test
    void appointmentOfAnotherAgency() {
        Dossier d = dossier(DossierStatus.APPOINTMENT);
        testDataBuilder
                .appointmentBuilder()
                .withOrgId(ORG)
                .withDossier(d)
                .withTimeRange(
                        LocalDateTime.now().plusDays(1),
                        LocalDateTime.now().plusDays(1).plusHours(1))
                .persist();
        entityManager.flush();
        // La base refuse elle-même ce lien depuis V237.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "UPDATE appointment SET org_id = ? WHERE dossier_id = ?",
                                        OTHER,
                                        d.getId()))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase("fk_appointment_dossier"));
    }

    @Test
    void taskOfAnotherAgency() {
        Dossier d = dossier(DossierStatus.QUALIFIED);
        // La base refuse elle-même ce lien depuis V237.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO task (org_id, dossier_id, title, priority,"
                                                + " status, created_at, updated_at) VALUES (?, ?,"
                                                + " 'Rappeler', 'MEDIUM', 'TODO', ?, ?)",
                                        OTHER,
                                        d.getId(),
                                        now,
                                        now))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase("fk_task_dossier"));
    }

    @Test
    void cancelledBookingStillHoldsItsSlot() {
        Dossier d = dossier(DossierStatus.APPOINTMENT);
        jdbc.update(
                "INSERT INTO visit_booking (org_id, annonce_id, dossier_id, appointment_id,"
                        + " agent_id, token, start_time, end_time, status, slot_key, created_at,"
                        + " updated_at) VALUES (?, 1, ?, 999999, 'agent', 'tok-invariant', ?, ?,"
                        + " 'CANCELLED', 'agent|slot', ?, ?)",
                ORG,
                d.getId(),
                now,
                now,
                now,
                now);
        assertThat(violated()).contains("reservation-creneau");
    }

    @Test
    void invoiceTotalIsNotHtPlusTva() {
        jdbc.update(
                "INSERT INTO agency_invoice (org_id, number, status, plan, billing_period,"
                        + " period_start, period_end, amount_ht_cents, tva_cents, amount_ttc_cents,"
                        + " payment_method, issued_at, due_at, lines_json, created_at, updated_at)"
                        + " VALUES (?, 'ATL-2026-99999', 'OPEN', 'AGENCE', 'MONTHLY', ?, ?,"
                        + " 129000, 25800, 154000, 'TRANSFER', ?, ?, '[]', ?, ?)",
                ORG,
                now,
                now,
                now,
                now,
                now,
                now);
        assertThat(violated()).contains("facture-montants");
    }

    private void integration(String scope, String userId, String status, String token) {
        jdbc.update(
                "INSERT INTO integration_connection (org_id, user_id, provider, product,"
                        + " scope_level, account_id, access_token_encrypted, status, status_since,"
                        + " created_at, updated_at) VALUES (?, ?, 'GOOGLE', 'CALENDAR', ?, ?, ?, ?,"
                        + " ?, ?, ?)",
                ORG,
                userId,
                scope,
                "compte-" + System.nanoTime(),
                token,
                status,
                now,
                now,
                now);
    }

    @Test
    void disconnectedIntegrationStillHoldingAToken() {
        integration("USER", "u-1", "DECONNECTEE", null);
        assertThat(violated()).doesNotContain("integration-deconnectee-sans-jeton");

        integration("USER", "u-1", "DECONNECTEE", "jeton-chiffre");
        assertThat(violated()).contains("integration-deconnectee-sans-jeton");
    }

    @Test
    void integrationWhoseScopeDisagreesWithItsMember() {
        integration("USER", "u-1", "CONNECTEE", "jeton-chiffre");
        integration("ORG", null, "CONNECTEE", "jeton-chiffre");
        assertThat(violated()).doesNotContain("integration-portee-membre");

        integration("ORG", "u-1", "CONNECTEE", "jeton-chiffre");
        assertThat(violated()).contains("integration-portee-membre");
    }

    private long feeRequest(String status, String legalNumber, long ht, long tva, long paid) {
        Dossier d = dossier(DossierStatus.WON);
        jdbc.update(
                "INSERT INTO fee_invoice_request (org_id, dossier_id, kind, status, total_ht_cents,"
                        + " total_tva_cents, total_ttc_cents, paid_cents, legal_number, issued_at,"
                        + " created_at, updated_at) VALUES (?, ?, 'INVOICE', ?, ?, ?, ?, ?, ?, ?,"
                        + " ?, ?)",
                ORG,
                d.getId(),
                status,
                ht,
                tva,
                ht + tva,
                paid,
                legalNumber,
                legalNumber == null ? null : now,
                now,
                now);
        long id = jdbc.queryForObject("SELECT MAX(id) FROM fee_invoice_request", Long.class);
        jdbc.update(
                "INSERT INTO fee_invoice_line (org_id, request_id, dossier_id, position, label,"
                        + " fee_kind, quantity, unit_ht_cents, tva_rate, total_ht_cents,"
                        + " total_tva_cents, total_ttc_cents, created_at, updated_at) VALUES (?, ?,"
                        + " ?, 0, 'Honoraires', 'SALE_COMMISSION', 1, ?, 20, ?, ?, ?, ?, ?)",
                ORG,
                id,
                d.getId(),
                ht,
                ht,
                tva,
                ht + tva,
                now,
                now);
        return id;
    }

    @Test
    void feeRequestsKeepTheirTotalsNumberAndPaidCoherent() {
        long draft = feeRequest("DRAFT", null, 10_000, 2_000, 0);
        long issued = feeRequest("ISSUED", "FA-1", 10_000, 2_000, 0);
        assertThat(violated())
                .doesNotContain(
                        "facture-totaux-des-lignes",
                        "facture-emise-numerotee",
                        "facture-regle-au-plus-ttc");

        jdbc.update("UPDATE fee_invoice_request SET total_ht_cents = 9999 WHERE id = ?", draft);
        assertThat(violated()).contains("facture-totaux-des-lignes");
        jdbc.update("UPDATE fee_invoice_request SET total_ht_cents = 10000 WHERE id = ?", draft);

        jdbc.update("UPDATE fee_invoice_request SET legal_number = 'FA-2' WHERE id = ?", draft);
        assertThat(violated()).contains("facture-emise-numerotee");
        jdbc.update("UPDATE fee_invoice_request SET legal_number = NULL WHERE id = ?", draft);

        jdbc.update("UPDATE fee_invoice_request SET paid_cents = 500 WHERE id = ?", issued);
        assertThat(violated()).contains("facture-regle-au-plus-ttc");
    }

    @Test
    void aDeletedAppKeepsNoActiveGrant() {
        jdbc.update(
                "INSERT INTO oauth_app (org_id, client_id, name, redirect_uris, scopes, status,"
                        + " created_at, updated_at) VALUES (?, 'atlas-app-inv', 'App',"
                        + " 'https://a.b/c', 'dossiers.read', 'ACTIVE', CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)",
                ORG);
        Long app =
                jdbc.queryForObject(
                        "SELECT id FROM oauth_app WHERE client_id = 'atlas-app-inv'", Long.class);
        jdbc.update(
                "INSERT INTO oauth_grant (org_id, app_id, subject, scopes, granted_at, created_at,"
                        + " updated_at) VALUES (?, ?, 'membre', 'dossiers.read', CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                ORG,
                app);
        assertThat(violated()).doesNotContain("oauth-accord-application-supprimee");

        jdbc.update("UPDATE oauth_app SET status = 'DELETED' WHERE id = ?", app);
        assertThat(violated()).contains("oauth-accord-application-supprimee");
        jdbc.update("UPDATE oauth_grant SET revoked_at = CURRENT_TIMESTAMP WHERE app_id = ?", app);
        assertThat(violated()).doesNotContain("oauth-accord-application-supprimee");

        jdbc.update("UPDATE oauth_grant SET org_id = ? WHERE app_id = ?", OTHER, app);
        assertThat(violated()).contains("oauth-accord-application-supprimee");
        jdbc.update("UPDATE oauth_grant SET org_id = ? WHERE app_id = ?", ORG, app);
    }

    @Test
    void aMeetingKeepsItsHostAndItsEnd() {
        jdbc.update(
                "INSERT INTO meeting (org_id, title, start_time, end_time, status, host_id,"
                        + " join_code, room_key, created_at, updated_at) VALUES (?, 'Point',"
                        + " TIMESTAMP '2027-04-07 10:00:00', TIMESTAMP '2027-04-07 11:00:00',"
                        + " 'PLANNED', 'hote', 'ABCD-2345', 'cle', CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)",
                ORG);
        Long id = jdbc.queryForObject("SELECT id FROM meeting WHERE room_key = 'cle'", Long.class);
        assertThat(violated()).contains("reunion-hote-participant");
        jdbc.update(
                "INSERT INTO meeting_participant (org_id, meeting_id, user_id, reply, created_at,"
                        + " updated_at) VALUES (?, ?, 'hote', 'ACCEPTED', CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)",
                ORG,
                id);
        assertThat(violated()).doesNotContain("reunion-hote-participant", "reunion-terminee-datee");

        jdbc.update("UPDATE meeting SET status = 'ENDED' WHERE id = ?", id);
        assertThat(violated()).contains("reunion-terminee-datee");
        jdbc.update("UPDATE meeting SET ended_at = CURRENT_TIMESTAMP WHERE id = ?", id);
        assertThat(violated()).doesNotContain("reunion-terminee-datee");
    }

    @Test
    void anActionWithItsTaskIsMarkedSent() {
        jdbc.update(
                "INSERT INTO meeting (org_id, title, start_time, end_time, status, host_id,"
                        + " join_code, room_key, created_at, updated_at) VALUES (?, 'Point',"
                        + " TIMESTAMP '2027-04-07 10:00:00', TIMESTAMP '2027-04-07 11:00:00',"
                        + " 'PLANNED', 'hote', 'ABCD-2346', 'cle-2', CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)",
                ORG);
        jdbc.update(
                "INSERT INTO task (org_id, title, priority, status, created_at, updated_at) VALUES"
                        + " (?, 'Rappeler', 'MEDIUM', 'TODO', CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)",
                ORG);
        jdbc.update(
                "INSERT INTO meeting_action (org_id, meeting_id, title, assignee_id, due_date,"
                        + " task_id, created_at, updated_at) SELECT m.org_id, m.id, 'Rappeler',"
                        + " 'hote', DATE '2027-04-08', (SELECT MAX(id) FROM task WHERE org_id ="
                        + " m.org_id), CURRENT_TIMESTAMP, CURRENT_TIMESTAMP FROM meeting m WHERE"
                        + " m.room_key = 'cle-2'");
        assertThat(violated()).contains("reunion-action-tache");
        jdbc.update("UPDATE meeting_action SET sent_at = CURRENT_TIMESTAMP WHERE org_id = ?", ORG);
        assertThat(violated()).doesNotContain("reunion-action-tache");
    }

    @Test
    void statusCodeOutsideTheWorkflowOrBadlyProjected() {
        Dossier outside = dossier(DossierStatus.QUALIFIED);
        jdbc.update(
                "UPDATE dossier SET case_type = 'CRM_LEAD_B2B_DEMO', status_code = 'CRM_QUALIFIED'"
                        + " WHERE id = ?",
                outside.getId());
        assertThat(violated()).contains("statut-du-workflow");

        jdbc.update("UPDATE dossier SET case_type = 'CRM_LEAD' WHERE id = ?", outside.getId());
        assertThat(violated()).doesNotContain("statut-du-workflow");

        jdbc.update("UPDATE dossier SET status = 'WON' WHERE id = ?", outside.getId());
        assertThat(violated()).contains("statut-du-workflow");
    }

    /**
     * SF-03, EX-CRM-078 : un mandat de location resté à une étape du mandat de vente est hors de
     * son parcours, sauf dans une agence qui a publié son propre workflow pour ce type.
     */
    @Test
    void rentMandateLeftAtAStepOfTheSaleMandate() {
        String rule = "statut-du-workflow";
        Dossier d = dossier(DossierStatus.APPOINTMENT);
        jdbc.update(
                "UPDATE dossier SET case_type = 'CRM_MANDATE_RENT', status_code ="
                        + " 'CRM_APPLICATION_RECEIVED' WHERE id = ?",
                d.getId());
        assertThat(violated()).doesNotContain(rule);

        for (String retired :
                List.of("CRM_OFFER_RECEIVED", "CRM_NEGOTIATION", "CRM_COMPROMISE_SIGNED")) {
            jdbc.update("UPDATE dossier SET status_code = ? WHERE id = ?", retired, d.getId());
            assertThat(violated()).as(retired).contains(rule);
        }
        // Le mandat de vente porte toujours ces étapes.
        jdbc.update("UPDATE dossier SET case_type = 'CRM_MANDATE_SALE' WHERE id = ?", d.getId());
        assertThat(violated()).doesNotContain(rule);

        // L'agence a son propre workflow pour la location : la règle ne la concerne pas.
        jdbc.update("UPDATE dossier SET case_type = 'CRM_MANDATE_RENT' WHERE id = ?", d.getId());
        assertThat(violated()).contains(rule);
        jdbc.update(
                "INSERT INTO workflow_definition (org_id, name, case_type, version, is_active,"
                        + " is_published, created_at, updated_at) VALUES (?, 'Règles de"
                        + " l''agence', 'CRM_MANDATE_RENT', 1, TRUE, TRUE, ?, ?)",
                ORG,
                now,
                now);
        assertThat(violated()).doesNotContain(rule);
    }

    @Test
    void financeRowNegativeEmptyOrMixingBothKinds() {
        String rule = "financement-solvabilite-coherent";
        Dossier d = dossier(DossierStatus.QUALIFIED);
        jdbc.update(
                "INSERT INTO dossier_finance (org_id, dossier_id, down_payment, loan_amount,"
                        + " bank_agreement, created_at, updated_at) VALUES (?, ?, 400000, 1200000,"
                        + " 'IN_PROGRESS', ?, ?)",
                ORG,
                d.getId(),
                now,
                now);
        assertThat(violated()).doesNotContain(rule);

        // Un financement et une solvabilité sur la même ligne.
        jdbc.update(
                "UPDATE dossier_finance SET monthly_net_income = 18000 WHERE dossier_id = ?",
                d.getId());
        assertThat(violated()).contains(rule);
        jdbc.update(
                "UPDATE dossier_finance SET monthly_net_income = NULL WHERE dossier_id = ?",
                d.getId());
        assertThat(violated()).doesNotContain(rule);

        // Un montant négatif.
        jdbc.update("UPDATE dossier_finance SET loan_amount = -1 WHERE dossier_id = ?", d.getId());
        assertThat(violated()).contains(rule);

        // Une ligne vide : effacer supprime la ligne, il n'en reste pas de coquille.
        jdbc.update(
                "UPDATE dossier_finance SET down_payment = NULL, loan_amount = NULL,"
                        + " bank_agreement = NULL WHERE dossier_id = ?",
                d.getId());
        assertThat(violated()).contains(rule);
        jdbc.update("DELETE FROM dossier_finance WHERE dossier_id = ?", d.getId());
        assertThat(violated()).doesNotContain(rule);

        // La base refuse elle-même la ligne d'une autre agence.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO dossier_finance (org_id, dossier_id,"
                                                + " down_payment, created_at, updated_at) VALUES"
                                                + " (?, ?, 1, ?, ?)",
                                        OTHER,
                                        d.getId(),
                                        now,
                                        now))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase("fk_dossier_finance_dossier"));
    }

    @Test
    void mandateEstimateOutsideASaleMandateOrOutOfOrder() {
        String rule = "estimation-de-mandat-coherente";
        Dossier d = dossier(DossierStatus.QUALIFIED);
        jdbc.update("UPDATE dossier SET case_type = 'CRM_MANDATE_SALE' WHERE id = ?", d.getId());
        jdbc.update(
                "INSERT INTO dossier_mandate_estimate (org_id, dossier_id, estimate_low,"
                        + " estimate_high, created_at, updated_at) VALUES (?, ?, 2300000, 2500000,"
                        + " ?, ?)",
                ORG,
                d.getId(),
                now,
                now);
        assertThat(violated()).doesNotContain(rule);

        // Le dossier n'est plus un mandat de vente : l'estimation n'a plus de sens.
        for (String other : List.of("CRM_MANDATE_RENT", "CRM_LEAD_BUY")) {
            jdbc.update("UPDATE dossier SET case_type = ? WHERE id = ?", other, d.getId());
            assertThat(violated()).contains(rule);
        }
        jdbc.update("UPDATE dossier SET case_type = 'CRM_MANDATE_SALE' WHERE id = ?", d.getId());
        assertThat(violated()).doesNotContain(rule);

        // La base refuse elle-même une fourchette à l'envers, nulle, ou d'une autre agence.
        for (String broken : List.of("estimate_low = 2600000", "estimate_low = 0")) {
            assertThatThrownBy(
                            () ->
                                    jdbc.update(
                                            "UPDATE dossier_mandate_estimate SET "
                                                    + broken
                                                    + " WHERE dossier_id = ?",
                                            d.getId()))
                    .satisfies(
                            e ->
                                    assertThat(String.valueOf(e.getMessage()))
                                            .containsIgnoringCase(
                                                    "ck_dossier_mandate_estimate_range"));
        }
        jdbc.update("DELETE FROM dossier_mandate_estimate WHERE dossier_id = ?", d.getId());
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO dossier_mandate_estimate (org_id, dossier_id,"
                                                + " estimate_low, estimate_high, created_at,"
                                                + " updated_at) VALUES (?, ?, 1, 2, ?, ?)",
                                        OTHER,
                                        d.getId(),
                                        now,
                                        now))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase(
                                                "fk_dossier_mandate_estimate_dossier"));
    }

    /** SF-33, lot 4.3 : l'estimation du bien d'une demande de mandat (T-AGT-07). */
    @Test
    void requestValuationPointingToNoRequest() {
        String rule = "estimation-de-demande-sans-demande";
        String insert =
                "INSERT INTO valuation (org_id, subject_kind, annonce_id, mandate_request_id,"
                        + " transaction_kind, city, surface, scope, comparables_count,"
                        + " rules_version) VALUES (?, ?, ?, ?, 'SALE', 'Casablanca', 80,"
                        + " 'CITY', 0, 1)";
        // Sans lien : la demande a disparu, l'estimation reste à l'agence.
        jdbc.update(insert, ORG, "MANDATE_REQUEST", null, null);
        assertThat(violated()).doesNotContain(rule);

        // Un lien vers une demande qui n'existe pas.
        jdbc.update(insert, ORG, "MANDATE_REQUEST", null, 987_654_321L);
        assertThat(violated()).contains(rule);
        jdbc.update("UPDATE valuation SET mandate_request_id = NULL WHERE org_id = ?", ORG);
        assertThat(violated()).doesNotContain(rule);

        // La base refuse elle-même une estimation d'annonce sans annonce, ou avec une demande,
        // et une estimation de demande qui porte une annonce.
        Long annonce = testDataBuilder.annonceBuilder().withOrgId(ORG).persist().getId();
        entityManager.flush();
        List<Object[]> refused =
                List.of(
                        new Object[] {ORG, "ANNONCE", null, null},
                        new Object[] {ORG, "ANNONCE", annonce, 1L},
                        new Object[] {ORG, "MANDATE_REQUEST", annonce, null});
        for (Object[] row : refused) {
            assertThatThrownBy(() -> jdbc.update(insert, row))
                    .satisfies(
                            e ->
                                    assertThat(String.valueOf(e.getMessage()))
                                            .containsIgnoringCase("ck_valuation_subject"));
        }
    }

    @Test
    void mandateFeesOutsideAPaperSaleMandate() {
        String rule = "honoraires-de-mandat-coherents";
        Dossier d = dossier(DossierStatus.QUALIFIED);
        jdbc.update("UPDATE dossier SET case_type = 'CRM_MANDATE_SALE' WHERE id = ?", d.getId());
        jdbc.update(
                "INSERT INTO dossier_mandate_fee (org_id, dossier_id, commission_kind,"
                        + " commission_value, commission_payer, created_at, updated_at) VALUES (?,"
                        + " ?, 'PERCENT', 2.5, 'SELLER', ?, ?)",
                ORG,
                d.getId(),
                now,
                now);
        assertThat(violated()).doesNotContain(rule);

        // Le dossier n'est plus un mandat de vente : le net vendeur n'a plus de sens.
        for (String other : List.of("CRM_MANDATE_RENT", "CRM_LEAD_BUY")) {
            jdbc.update("UPDATE dossier SET case_type = ? WHERE id = ?", other, d.getId());
            assertThat(violated()).contains(rule);
        }
        jdbc.update("UPDATE dossier SET case_type = 'CRM_MANDATE_SALE' WHERE id = ?", d.getId());
        assertThat(violated()).doesNotContain(rule);

        // La base refuse elle-même des honoraires hors bornes ou d'une autre agence.
        for (String broken :
                List.of(
                        "commission_value = 10.5",
                        "commission_value = 0",
                        "commission_kind = 'HOURLY'",
                        "commission_payer = 'NOTARY'")) {
            assertThatThrownBy(
                            () ->
                                    jdbc.update(
                                            "UPDATE dossier_mandate_fee SET "
                                                    + broken
                                                    + " WHERE dossier_id = ?",
                                            d.getId()))
                    .satisfies(
                            e ->
                                    assertThat(String.valueOf(e.getMessage()))
                                            .containsIgnoringCase("ck_dossier_mandate_fee_"));
        }
        jdbc.update("DELETE FROM dossier_mandate_fee WHERE dossier_id = ?", d.getId());
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO dossier_mandate_fee (org_id, dossier_id,"
                                                + " commission_kind, commission_value,"
                                                + " commission_payer, created_at, updated_at)"
                                                + " VALUES (?, ?, 'FLAT', 1000, 'BUYER', ?, ?)",
                                        OTHER,
                                        d.getId(),
                                        now,
                                        now))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase("fk_dossier_mandate_fee_dossier"));
    }

    @Test
    void retainedCandidateOutsideARentMandateOrNotATenant() {
        String rule = "candidat-retenu-coherent";
        Dossier mandate = dossier(DossierStatus.QUALIFIED);
        Dossier tenant = dossier(DossierStatus.QUALIFIED);
        jdbc.update(
                "UPDATE dossier SET case_type = 'CRM_MANDATE_RENT' WHERE id = ?", mandate.getId());
        jdbc.update("UPDATE dossier SET case_type = 'CRM_LEAD_RENT' WHERE id = ?", tenant.getId());
        jdbc.update(
                "INSERT INTO dossier_retained_candidate (org_id, dossier_id, candidate_dossier_id,"
                        + " created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
                ORG,
                mandate.getId(),
                tenant.getId(),
                now,
                now);
        assertThat(violated()).doesNotContain(rule);

        // Le mandat n'est plus un mandat de location.
        jdbc.update(
                "UPDATE dossier SET case_type = 'CRM_MANDATE_SALE' WHERE id = ?", mandate.getId());
        assertThat(violated()).contains(rule);
        jdbc.update(
                "UPDATE dossier SET case_type = 'CRM_MANDATE_RENT' WHERE id = ?", mandate.getId());
        assertThat(violated()).doesNotContain(rule);

        // Le candidat n'est plus le dossier d'un locataire.
        jdbc.update("UPDATE dossier SET case_type = 'CRM_LEAD_BUY' WHERE id = ?", tenant.getId());
        assertThat(violated()).contains(rule);
        jdbc.update("UPDATE dossier SET case_type = 'CRM_LEAD_RENT' WHERE id = ?", tenant.getId());
        assertThat(violated()).doesNotContain(rule);

        // La base refuse elle-même un mandat candidat de lui-même ou un second candidat retenu.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "UPDATE dossier_retained_candidate SET"
                                                + " candidate_dossier_id = dossier_id WHERE"
                                                + " dossier_id = ?",
                                        mandate.getId()))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase(
                                                "ck_dossier_retained_candidate_distinct"));
        Dossier second = dossier(DossierStatus.QUALIFIED);
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO dossier_retained_candidate (org_id,"
                                                + " dossier_id, candidate_dossier_id, created_at,"
                                                + " updated_at) VALUES (?, ?, ?, ?, ?)",
                                        ORG,
                                        mandate.getId(),
                                        second.getId(),
                                        now,
                                        now))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase(
                                                "uk_dossier_retained_candidate_dossier"));
    }

    private long plan(Dossier d, String status, String openKey) {
        jdbc.update(
                "INSERT INTO follow_up_plan (org_id, dossier_id, status, language, silent_since,"
                        + " open_key, created_at, updated_at) VALUES (?, ?, ?, 'fr', ?, ?, ?, ?)",
                ORG,
                d.getId(),
                status,
                now,
                openKey,
                now,
                now);
        return jdbc.queryForObject(
                "SELECT MAX(id) FROM follow_up_plan WHERE dossier_id = ?", Long.class, d.getId());
    }

    @Test
    void twoOpenFollowUpPlansOrAnOpenPlanWithoutItsKey() {
        String rule = "plan-de-suivi-ouvert-unique";
        Dossier d = dossier(DossierStatus.QUALIFIED);
        String key = ORG + ":" + d.getId();
        long first = plan(d, "PROPOSED", key);
        plan(d, "DISMISSED", null);
        assertThat(violated()).doesNotContain(rule);

        // Un second plan ouvert, entré sous une autre clé.
        long second = plan(d, "ACTIVE", key + ":bis");
        assertThat(violated()).contains(rule);
        jdbc.update("DELETE FROM follow_up_plan WHERE id = ?", second);
        assertThat(violated()).doesNotContain(rule);

        // Un plan ouvert qui a perdu sa clé : un autre pourrait s'ouvrir à côté.
        jdbc.update("UPDATE follow_up_plan SET open_key = NULL WHERE id = ?", first);
        assertThat(violated()).contains(rule);
        jdbc.update("UPDATE follow_up_plan SET open_key = ? WHERE id = ?", key, first);
        assertThat(violated()).doesNotContain(rule);

        // Un plan fermé qui garde la clé : le dossier n'aurait plus jamais de plan.
        jdbc.update("UPDATE follow_up_plan SET status = 'STOPPED' WHERE id = ?", first);
        assertThat(violated()).contains(rule);
        jdbc.update("UPDATE follow_up_plan SET open_key = NULL WHERE id = ?", first);
        assertThat(violated()).doesNotContain(rule);

        // La base refuse elle-même deux plans sous la même clé.
        plan(d, "PROPOSED", key);
        assertThatThrownBy(() -> plan(d, "PAUSED", key))
                .satisfies(
                        e ->
                                assertThat(String.valueOf(e.getMessage()))
                                        .containsIgnoringCase("uk_follow_up_plan_open"));
    }

    @Test
    void stepOfAPlanNobodyValidatedAlreadySentOrDated() {
        String rule = "plan-de-suivi-non-valide-sans-envoi";
        Dossier d = dossier(DossierStatus.QUALIFIED);
        long plan = plan(d, "PROPOSED", ORG + ":" + d.getId());
        jdbc.update(
                "INSERT INTO follow_up_step (org_id, plan_id, position, delay_days, channel,"
                        + " category, template_name, text, status, created_at, updated_at) VALUES"
                        + " (?, ?, 1, 1, 'WHATSAPP', 'FOLLOW_UP', 'lead_follow_up_1', 'Bonjour',"
                        + " 'PLANNED', ?, ?)",
                ORG,
                plan,
                now,
                now);
        assertThat(violated()).doesNotContain(rule);

        // Une étape partie alors que personne n'a validé le plan.
        jdbc.update("UPDATE follow_up_step SET status = 'SENT' WHERE plan_id = ?", plan);
        assertThat(violated()).contains(rule);
        jdbc.update("UPDATE follow_up_step SET status = 'PLANNED' WHERE plan_id = ?", plan);
        assertThat(violated()).doesNotContain(rule);

        // Un message sortant rattaché à l'étape.
        jdbc.update("UPDATE follow_up_step SET outbound_message_id = 1 WHERE plan_id = ?", plan);
        assertThat(violated()).contains(rule);
        jdbc.update("UPDATE follow_up_step SET outbound_message_id = NULL WHERE plan_id = ?", plan);
        assertThat(violated()).doesNotContain(rule);

        // Une échéance posée avant la validation ; elle devient légitime une fois le plan actif.
        jdbc.update("UPDATE follow_up_step SET due_at = ? WHERE plan_id = ?", now, plan);
        assertThat(violated()).contains(rule);
        jdbc.update("UPDATE follow_up_plan SET status = 'ACTIVE' WHERE id = ?", plan);
        assertThat(violated()).doesNotContain(rule);

        // Un plan écarté n'a rien envoyé non plus.
        jdbc.update(
                "UPDATE follow_up_plan SET status = 'DISMISSED', open_key = NULL WHERE id = ?",
                plan);
        assertThat(violated()).contains(rule);
    }
}
