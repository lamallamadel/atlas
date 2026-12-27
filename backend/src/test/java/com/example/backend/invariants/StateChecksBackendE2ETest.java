package com.example.backend.invariants;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Table;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** V243 et V244 : la base refuse un état inconnu, et connaît tous ceux que le code écrit. */
@BackendE2ETest
class StateChecksBackendE2ETest extends BaseBackendE2ETest {

    /** États libres : ceux des workflows, définis par l'agence, et une colonne jamais écrite. */
    private static final Set<String> FREE =
            Set.of(
                    "dossier.status_code",
                    "message.status",
                    "workflow_definition.initial_state",
                    "workflow_simulation.current_state",
                    "workflow_transition.from_status",
                    "workflow_transition.to_status");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager em;

    private static boolean isState(String column) {
        return column.matches("(.*_)?(status|state)");
    }

    /** Colonne « table.colonne » et le texte de ses contrôles. */
    private Map<String, String> checks() {
        Map<String, String> out = new TreeMap<>();
        jdbc.query(
                "SELECT u.table_name, u.column_name, c.check_clause"
                        + " FROM information_schema.constraint_column_usage u"
                        + " JOIN information_schema.check_constraints c"
                        + " ON c.constraint_schema = u.constraint_schema"
                        + " AND c.constraint_name = u.constraint_name"
                        + " WHERE LOWER(u.table_schema) = 'public'",
                rs -> {
                    out.merge(
                            (rs.getString(1) + "." + rs.getString(2)).toLowerCase(Locale.ROOT),
                            rs.getString(3),
                            String::concat);
                });
        return out;
    }

    @Test
    void chaqueColonneDEtatEstControleeParLaBase() {
        Set<String> checked = checks().keySet();
        List<String> open = new ArrayList<>();
        jdbc.query(
                "SELECT c.table_name, c.column_name FROM information_schema.columns c"
                        + " JOIN information_schema.tables t ON t.table_schema = c.table_schema"
                        + " AND t.table_name = c.table_name"
                        + " WHERE LOWER(c.table_schema) = 'public' AND t.table_type = 'BASE TABLE'"
                        + " AND LOWER(c.table_name) NOT LIKE 'hte%'"
                        + " AND LOWER(c.data_type) LIKE 'character%'",
                rs -> {
                    String column = rs.getString(2).toLowerCase(Locale.ROOT);
                    String key = rs.getString(1).toLowerCase(Locale.ROOT) + "." + column;
                    if (isState(column) && !FREE.contains(key) && !checked.contains(key)) {
                        open.add(key);
                    }
                });
        assertThat(open).as("nouvel état : ajouter son CHECK dans une migration").isEmpty();
    }

    @Test
    void laBaseConnaitTousLesEtatsDuCode() {
        Map<String, String> checks = checks();
        List<String> missing = new ArrayList<>();
        em.getMetamodel()
                .getEntities()
                .forEach(
                        type -> {
                            Table table = type.getJavaType().getAnnotation(Table.class);
                            if (table == null) {
                                return;
                            }
                            for (Field f : type.getJavaType().getDeclaredFields()) {
                                Column column = f.getAnnotation(Column.class);
                                if (column == null
                                        || !f.getType().isEnum()
                                        || !isState(column.name())) {
                                    continue;
                                }
                                String key = table.name() + "." + column.name();
                                String clause = checks.getOrDefault(key, "");
                                for (Object value : f.getType().getEnumConstants()) {
                                    if (!clause.contains("'" + ((Enum<?>) value).name() + "'")) {
                                        missing.add(key + " " + value);
                                    }
                                }
                            }
                        });
        assertThat(missing).as("valeur du code refusée par la base").isEmpty();
    }
}
