package com.example.backend.service;

import com.example.backend.deals.DossierIdentity;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Dossiers archivés de l'agence : liste et restauration (SQL direct, l'entité les masque). */
@Service
public class DossierArchiveService {

    private static final int LIMIT = 200;

    /** Un dossier archivé ; le nom est vide pour un propriétaire anonyme. */
    public record ArchivedDossier(
            Long id, String leadName, String caseType, LocalDateTime archivedAt) {}

    private final JdbcTemplate jdbc;
    private final DossierRepository dossiers;
    private final SearchService search;

    public DossierArchiveService(
            JdbcTemplate jdbc,
            DossierRepository dossiers,
            @Autowired(required = false) SearchService search) {
        this.jdbc = jdbc;
        this.dossiers = dossiers;
        this.search = search;
    }

    /** Les derniers dossiers archivés d'abord. */
    @Transactional(readOnly = true)
    public List<ArchivedDossier> list() {
        return jdbc.query(
                "SELECT d.id, "
                        + DossierIdentity.of(DossierIdentity.NAME, "d")
                        + " AS lead_name, d.case_type, d.archived_at FROM dossier d WHERE d.org_id"
                        + " = ? AND d.archived_at IS NOT NULL ORDER BY d.archived_at DESC LIMIT "
                        + LIMIT,
                (rs, i) ->
                        new ArchivedDossier(
                                rs.getLong("id"),
                                rs.getString("lead_name"),
                                rs.getString("case_type"),
                                rs.getTimestamp("archived_at", utc()).toLocalDateTime()),
                TenantContext.getOrgId());
    }

    /** Hibernate écrit les dates en UTC (hibernate.jdbc.time_zone). */
    private static Calendar utc() {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC"));
    }

    @CacheEvict(
            value = "dossier",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()")
    @Transactional
    public void restore(Long id) {
        int restored =
                jdbc.update(
                        "UPDATE dossier SET archived_at = NULL, archived_by = NULL WHERE id = ? AND"
                                + " org_id = ? AND archived_at IS NOT NULL",
                        id,
                        TenantContext.getOrgId());
        if (restored == 0) {
            throw new EntityNotFoundException("Dossier not found with id: " + id);
        }
        if (search != null) {
            dossiers.findById(id).ifPresent(search::indexDossier);
        }
    }
}
