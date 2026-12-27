package com.example.backend.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Dates en base (V242) : chaque colonne porte son fuseau et l'instant enregistré est le bon. */
@BackendE2ETest
class DateTimeZoneBackendE2ETest extends BaseBackendE2ETest {

    private static final LocalDateTime NOON = LocalDateTime.of(2027, 1, 12, 12, 0);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager em;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;

    @Test
    void aucuneColonneDeDateSansFuseau() {
        List<Map<String, Object>> without =
                jdbc.queryForList(
                        "SELECT table_name, column_name FROM information_schema.columns"
                                + " WHERE LOWER(table_schema) = 'public'"
                                + " AND LOWER(table_name) <> 'flyway_schema_history'"
                                // Tables de travail d'Hibernate sur H2.
                                + " AND LOWER(table_name) NOT LIKE 'hte%'"
                                + " AND LOWER(data_type) IN ('timestamp',"
                                + " 'timestamp without time zone')");

        assertThat(without).as("nouvelle date : TIMESTAMP WITH TIME ZONE").isEmpty();
    }

    @Test
    void lHeureEnregistreeEstLeBonInstantEtRevientALIdentique() {
        Dossier dossier = testDataBuilder.dossierBuilder().withLeadName("Fuseau").persist();
        em.flush();
        em.createQuery("UPDATE Dossier d SET d.updatedAt = :at WHERE d.id = :id")
                .setParameter("at", NOON)
                .setParameter("id", dossier.getId())
                .executeUpdate();
        em.clear();

        Long epoch =
                jdbc.queryForObject(
                        "SELECT CAST(EXTRACT(EPOCH FROM updated_at) AS BIGINT) FROM dossier"
                                + " WHERE id = ?",
                        Long.class,
                        dossier.getId());
        assertThat(epoch).isEqualTo(NOON.atZone(ZoneId.systemDefault()).toEpochSecond());
        assertThat(em.find(Dossier.class, dossier.getId()).getUpdatedAt()).isEqualTo(NOON);
    }

    @Test
    void uneDateSqlRedonneLHeureLocale() {
        assertThat(DbTime.fromDb(DbTime.toDb(NOON))).isEqualTo(NOON);
    }
}
