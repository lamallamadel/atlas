package com.example.backend.adoption;

import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.service.TeamDirectoryService;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mesures d'usage par agence pour la plateforme (vague 3 du plan « 5 CRM », action 15) : de quoi
 * savoir quelles agences utilisent vraiment l'outil avant de leur demander un avis. Comptes bruts
 * tirés des tables, sans estimation.
 */
@Service
public class AgencyUsageService {

    public static final int WINDOW_DAYS = 30;

    public record UsageRow(
            String orgId,
            String agencyName,
            LocalDateTime agencySince,
            /** Comptes actifs de l'annuaire ; null quand il ne répond pas. */
            Long members,
            long dossiers,
            long dossiersLast30Days,
            long publishedListings,
            long messagesLast30Days,
            LocalDateTime lastDossierActivity) {}

    private final JdbcTemplate jdbc;
    private final OrganizationRepository organizations;
    private final TeamDirectoryService team;

    public AgencyUsageService(
            JdbcTemplate jdbc, OrganizationRepository organizations, TeamDirectoryService team) {
        this.jdbc = jdbc;
        this.organizations = organizations;
        this.team = team;
    }

    @Transactional(readOnly = true)
    public List<UsageRow> usage() {
        return rows(team.activeCounts());
    }

    /** Sans interroger l'annuaire : la fiche d'une agence montre déjà ses membres. */
    @Transactional(readOnly = true)
    public List<UsageRow> withoutMembers() {
        return rows(Optional.empty());
    }

    private List<UsageRow> rows(Optional<Map<String, Long>> members) {
        Timestamp since = Timestamp.valueOf(LocalDateTime.now().minusDays(WINDOW_DAYS));
        Map<String, Long> listings =
                counts(
                        "SELECT org_id, COUNT(*) FROM annonce WHERE status IN ('PUBLISHED', 'ACTIVE')"
                                + " GROUP BY org_id");
        Map<String, Long> messages =
                counts(
                        "SELECT org_id, COUNT(*) FROM message WHERE timestamp >= ? GROUP BY org_id",
                        since);
        Map<String, long[]> dossiers = new HashMap<>();
        Map<String, LocalDateTime> lastActivity = new HashMap<>();
        jdbc.query(
                "SELECT org_id, COUNT(*), SUM(CASE WHEN created_at >= ? THEN 1 ELSE 0 END),"
                        + " MAX(updated_at) FROM dossier GROUP BY org_id",
                rs -> {
                    dossiers.put(rs.getString(1), new long[] {rs.getLong(2), rs.getLong(3)});
                    Timestamp last = rs.getTimestamp(4);
                    if (last != null) {
                        lastActivity.put(rs.getString(1), last.toLocalDateTime());
                    }
                },
                since);
        return organizations.findAll().stream()
                .filter(
                        o ->
                                !o.isOwner()
                                        && !OrganizationEntity.TYPE_PLATFORM.equals(o.getOrgType()))
                .map(
                        o -> {
                            long[] d = dossiers.getOrDefault(o.getOrgId(), new long[] {0, 0});
                            return new UsageRow(
                                    o.getOrgId(),
                                    o.getDisplayName() == null ? o.getOrgId() : o.getDisplayName(),
                                    o.getCreatedAt(),
                                    members.map(m -> m.getOrDefault(o.getOrgId(), 0L)).orElse(null),
                                    d[0],
                                    d[1],
                                    listings.getOrDefault(o.getOrgId(), 0L),
                                    messages.getOrDefault(o.getOrgId(), 0L),
                                    lastActivity.get(o.getOrgId()));
                        })
                .sorted(
                        Comparator.comparingLong(UsageRow::dossiersLast30Days)
                                .reversed()
                                .thenComparing(UsageRow::orgId))
                .toList();
    }

    private Map<String, Long> counts(String sql, Object... args) {
        Map<String, Long> out = new HashMap<>();
        jdbc.query(
                sql,
                rs -> {
                    out.put(rs.getString(1), rs.getLong(2));
                },
                args);
        return out;
    }
}
