package com.example.backend.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Reprise des connexions d'agenda par le socle (V208, SF-15 lot 1.4) : les instructions de
 * recopie de la migration sont rejouées sur d'anciennes lignes de {@code calendar_connection}.
 */
@BackendE2ETest
class CalendarTakeoverMigrationBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-REPRISE";

    @Autowired private JdbcTemplate jdbc;

    /** INSERT et UPDATE de la migration (les ALTER ont déjà été appliqués au démarrage). */
    private static List<String> copyStatements() throws IOException {
        try (InputStream in =
                CalendarTakeoverMigrationBackendE2ETest.class.getResourceAsStream(
                        "/db/migration/V208__Calendar_on_integrations.sql")) {
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return Arrays.stream(sql.replaceAll("(?m)^--.*$", "").split(";"))
                    .map(String::trim)
                    .filter(s -> s.startsWith("INSERT") || s.startsWith("UPDATE"))
                    .toList();
        }
    }

    private long oldConnection(String user, String provider, String email, String status) {
        jdbc.update(
                "INSERT INTO calendar_connection (org_id, user_id, provider, account_email,"
                        + " access_token_encrypted, refresh_token_encrypted, status, created_at,"
                        + " updated_at) VALUES (?, ?, ?, ?, 'chiffre-acces', 'chiffre-renouv', ?,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                ORG,
                user,
                provider,
                email,
                status);
        return jdbc.queryForObject(
                "SELECT id FROM calendar_connection WHERE org_id = ? AND user_id = ?",
                Long.class,
                ORG,
                user);
    }

    @Test
    void oldCalendarConnectionsMoveToTheCoreWithTheirEventsAndBusyTimes() throws IOException {
        long google = oldConnection("agent-1", "GOOGLE", "agent1@gmail.test", "CONNECTED");
        long outlook = oldConnection("agent-2", "MICROSOFT", null, "RECONNECT");
        jdbc.update(
                "INSERT INTO calendar_event_link (org_id, connection_id, appointment_id,"
                        + " external_id, content_hash, created_at, updated_at) VALUES (?, ?, 42,"
                        + " 'evt-1', 'h', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                ORG,
                google);
        jdbc.update(
                "INSERT INTO calendar_busy_block (org_id, connection_id, user_id, start_at,"
                        + " end_at, created_at, updated_at) VALUES (?, ?, 'agent-2',"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)",
                ORG,
                outlook);

        copyStatements().forEach(jdbc::execute);

        Map<String, Object> g =
                jdbc.queryForMap(
                        "SELECT * FROM integration_connection WHERE org_id = ? AND user_id = ?",
                        ORG,
                        "agent-1");
        assertThat(g.get("product")).isEqualTo("CALENDAR");
        assertThat(g.get("scope_level")).isEqualTo("USER");
        assertThat(g.get("provider")).isEqualTo("GOOGLE");
        assertThat(g.get("account_id")).isEqualTo("agent1@gmail.test");
        assertThat(g.get("status")).isEqualTo("CONNECTEE");
        // Jetons recopiés tels quels : déjà chiffrés avec la même clé.
        assertThat(g.get("access_token_encrypted")).isEqualTo("chiffre-acces");
        assertThat(g.get("refresh_token_encrypted")).isEqualTo("chiffre-renouv");

        Map<String, Object> o =
                jdbc.queryForMap(
                        "SELECT * FROM integration_connection WHERE org_id = ? AND user_id = ?",
                        ORG,
                        "agent-2");
        assertThat(o.get("status")).isEqualTo("A_RECONNECTER");
        // Sans adresse connue, un identifiant de compte unique est fabriqué.
        assertThat(o.get("account_id")).isEqualTo("agenda-" + outlook);

        assertThat(
                        jdbc.queryForObject(
                                "SELECT integration_connection_id FROM calendar_event_link"
                                        + " WHERE connection_id = ?",
                                Long.class,
                                google))
                .isEqualTo(((Number) g.get("id")).longValue());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT integration_connection_id FROM calendar_busy_block"
                                        + " WHERE connection_id = ?",
                                Long.class,
                                outlook))
                .isEqualTo(((Number) o.get("id")).longValue());
    }

    @Test
    void twoMembersOnTheSameAccountDoNotBreakTheMigration() throws IOException {
        long first = oldConnection("agent-1", "GOOGLE", "agence@gmail.test", "CONNECTED");
        long second = oldConnection("agent-2", "GOOGLE", "agence@gmail.test", "CONNECTED");

        copyStatements().forEach(jdbc::execute);

        assertThat(
                        jdbc.queryForList(
                                "SELECT user_id, account_id, account_label FROM"
                                        + " integration_connection WHERE org_id = ? ORDER BY"
                                        + " user_id",
                                ORG))
                .extracting(r -> r.get("account_id") + " " + r.get("account_label"))
                .containsExactly(
                        "agence@gmail.test agence@gmail.test",
                        "agenda-" + second + " agence@gmail.test");
        assertThat(first).isLessThan(second);
    }
}
