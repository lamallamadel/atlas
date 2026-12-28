package com.example.backend.retention;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Défaut n° 6 de la base : les journaux de plus de 24 mois partent, le reste ne bouge pas. */
@BackendE2ETest
class LogRetentionBackendE2ETest extends BaseBackendE2ETest {

    private static final List<String> ORGS = List.of("ORG-PURGE-A", "ORG-PURGE-B");

    @Autowired private LogRetention retention;
    @Autowired private com.example.backend.repository.DossierRepository dossiers;
    @Autowired private JdbcTemplate db;
    @Autowired private TransactionTemplate tx;

    private final LocalDateTime limit = LocalDateTime.now().minusMonths(24);

    /** Une ligne trop vieille et une ligne encore gardée, par agence et par journal. */
    @BeforeEach
    void seed() {
        for (String org : ORGS) {
            db.update(
                    "INSERT INTO webhook_subscription (org_id, name, url, event_type, secret) VALUES (?, 'S', 'https://exemple.ma', 'dossier.created', 'x')",
                    org);
            db.update(
                    "INSERT INTO outbound_message (org_id, channel, to_recipient, status, idempotency_key, created_at) VALUES (?, 'EMAIL', 'a@exemple.ma', 'SENT', ?, ?)",
                    org,
                    "purge-" + org,
                    Timestamp.valueOf(limit.minusYears(1)));
            db.update(
                    "INSERT INTO api_key (org_id, name, key_hash, key_prefix) VALUES (?, 'K', ?, 'purge')",
                    org,
                    "purge-" + org);
            row(org, limit.minusDays(2), 1);
            row(org, limit.plusDays(2), 2);
        }
    }

    private void row(String org, LocalDateTime at, int n) {
        Timestamp when = Timestamp.valueOf(at);
        db.update(
                "INSERT INTO audit_event (org_id, entity_type, entity_id, action, created_at) VALUES (?, 'DOSSIER', ?, 'CREATED', ?)",
                org,
                n,
                when);
        db.update(
                "INSERT INTO notification (org_id, type, status, template_id, recipient, created_at) VALUES (?, 'IN_APP', 'SENT', 't', 'u', ?)",
                org,
                when);
        db.update(
                "INSERT INTO outbound_attempt (org_id, outbound_message_id, attempt_no, status, created_at) VALUES (?, (SELECT id FROM outbound_message WHERE org_id = ?), ?, 'SUCCESS', ?)",
                org,
                org,
                n,
                when);
        db.update(
                "INSERT INTO webhook_delivery (org_id, subscription_id, event_type, status, created_at) VALUES (?, (SELECT id FROM webhook_subscription WHERE org_id = ?), 'dossier.created', 'SUCCESS', ?)",
                org,
                org,
                when);
        db.update(
                "INSERT INTO api_usage (org_id, api_key_id, usage_date, endpoint) VALUES (?, (SELECT id FROM api_key WHERE org_id = ?), ?, 'GET /x')",
                org,
                org,
                Date.valueOf(at.toLocalDate()));
        task(org, when);
        db.update(
                "INSERT INTO ai_call_log (org_id, function_code, provider, tokens_in, tokens_out, duration_ms, calls, succeeded, created_at) VALUES (?, 'ASSISTANT', 'anthropic', 1, 1, 1, 1, TRUE, ?)",
                org,
                when);
    }

    private void task(String org, Timestamp when) {
        com.example.backend.entity.Dossier d = new com.example.backend.entity.Dossier();
        d.setOrgId(org);
        d.setCaseType("CRM_LEAD_BUY");
        d.setLeadName("Journal Test");
        d.setStatus(com.example.backend.entity.enums.DossierStatus.NEW);
        d.setStatusCode("CRM_NEW");
        Long dossier = dossiers.saveAndFlush(d).getId();
        db.update(
                "INSERT INTO agent_task (org_id, dossier_id, kind, status, due_at, priority, attempts, created_at, updated_at) VALUES (?, ?, 'READ_CRITERIA', 'DONE', ?, 1, 1, ?, ?)",
                org,
                dossier,
                when,
                when,
                when);
    }

    private int count(String table, String org) {
        return db.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE org_id = ?", Integer.class, org);
    }

    @Test
    void efface_les_vieux_journaux_de_toutes_les_agences_et_garde_les_echanges() {
        Map<String, Integer> removed = retention.purge();

        for (LogRetention.Journal journal : LogRetention.JOURNALS) {
            assertThat(removed.get(journal.table())).as(journal.table()).isGreaterThanOrEqualTo(2);
            for (String org : ORGS) {
                assertThat(count(journal.table(), org)).as(journal.table()).isEqualTo(1);
            }
        }
        // Le message au client, plus vieux encore, reste.
        assertThat(count("outbound_message", ORGS.get(0))).isEqualTo(1);
        assertThat(retention.purge().values()).containsOnly(0);
    }

    /** Sans durée réglée, tout est gardé ; avec, seules les lignes plus vieilles partent. */
    @Test
    void messages_et_journal_atlas_ne_partent_que_si_une_duree_est_reglee() {
        String org = ORGS.get(0);
        for (int months : new int[] {40, 2}) {
            db.update(
                    "INSERT INTO platform_journal (occurred_at, actor_id, actor_name, action, org_id) VALUES (?, 'a', 'Atlas', 'TEST', ?)",
                    Timestamp.valueOf(LocalDateTime.now().minusMonths(months)),
                    org);
        }
        retention.purge();
        assertThat(count("platform_journal", org)).isEqualTo(2);

        Map<String, Integer> removed = new LogRetention(db, tx, 10, 30, 36).purge();

        assertThat(removed).containsKeys("message", "outbound_message", "platform_journal");
        assertThat(count("outbound_message", org)).isZero();
        assertThat(count("platform_journal", org)).isEqualTo(1);
    }

    @Test
    void une_duree_trop_courte_est_refusee() {
        org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
                .isThrownBy(() -> new LogRetention(db, tx, 10, 3, 0));
    }

    @Test
    void efface_tout_meme_quand_il_y_a_plusieurs_lots() {
        new LogRetention(db, tx, 1, 0, 0).purge();
        for (String org : ORGS) {
            assertThat(count("audit_event", org)).isEqualTo(1);
        }
    }
}
