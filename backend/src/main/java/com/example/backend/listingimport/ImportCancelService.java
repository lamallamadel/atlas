package com.example.backend.listingimport;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.ImportJobEntity;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.SocieteRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.ImportJobRepository;
import com.example.backend.service.DossierService;
import com.example.backend.service.UserService;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Annulation d'un import en un clic pendant 14 jours (SF-03, EX-CRM-045). Atlas n'a pas encore de
 * corbeille (SF-31, lot 2) : les contacts et les dossiers créés par l'import sont archivés, ce qui
 * se défait, et une société créée par l'import est effacée si plus aucun contact actif ne s'y
 * rattache. Une fiche modifiée depuis l'import, ou un dossier qui porte une facture, un mandat ou
 * un rendez-vous à venir, est gardé et nommé dans le bilan. Ce que l'import a complété sur des
 * fiches déjà connues n'est pas défait.
 */
@Service
public class ImportCancelService {

    /** Durée pendant laquelle un import peut être annulé (décision D7, 2026-12-27). */
    public static final int DAYS = 14;

    /** Imports que l'annulation sait défaire : ceux de l'import guidé. */
    static final Set<String> KINDS =
            Set.of(
                    ContactImportService.KIND,
                    LeadFileImportService.KIND,
                    LeadFileImportService.DOSSIERS,
                    CompanyImportService.KIND);

    /** Un import récent, pour la liste « Imports récents ». */
    public record RecentImport(
            Long id,
            String kind,
            String filename,
            LocalDateTime importedAt,
            String importedByName,
            int created,
            int completed,
            int ignored,
            int refused,
            LocalDateTime cancellableUntil,
            LocalDateTime cancelledAt) {}

    /** Bilan d'une annulation. */
    public record Cancelled(
            Long id, int contacts, int dossiers, int companies, List<String> kept) {}

    private final ImportJobRepository jobs;
    private final ImportJobRecordRepository records;
    private final ContactRepository contacts;
    private final DossierRepository dossiers;
    private final DossierService dossierService;
    private final SocieteRepository companies;
    private final UserService users;
    private final JdbcTemplate jdbc;

    public ImportCancelService(
            ImportJobRepository jobs,
            ImportJobRecordRepository records,
            ContactRepository contacts,
            DossierRepository dossiers,
            DossierService dossierService,
            SocieteRepository companies,
            UserService users,
            JdbcTemplate jdbc) {
        this.jobs = jobs;
        this.records = records;
        this.contacts = contacts;
        this.dossiers = dossiers;
        this.dossierService = dossierService;
        this.companies = companies;
        this.users = users;
        this.jdbc = jdbc;
    }

    /** Imports guidés des 14 derniers jours de l'agence, du plus récent au plus ancien. */
    @Transactional(readOnly = true)
    public List<RecentImport> recent() {
        String orgId = org();
        LocalDateTime since = LocalDateTime.now().minusDays(DAYS);
        return jobs.findByOrgIdOrderByCreatedAtDesc(orgId).stream()
                .filter(j -> KINDS.contains(j.getKind()))
                .filter(j -> j.getCreatedAt() != null && j.getCreatedAt().isAfter(since))
                .map(
                        j ->
                                new RecentImport(
                                        j.getId(),
                                        j.getKind(),
                                        j.getFilename(),
                                        j.getCreatedAt(),
                                        j.getCreatedBy() == null
                                                ? null
                                                : users.getUserDisplayName(j.getCreatedBy()),
                                        n(j.getCreatedCount()),
                                        n(j.getCompletedCount()),
                                        n(j.getSkippedCount()),
                                        n(j.getErrorCount()),
                                        j.getCreatedAt().plusDays(DAYS),
                                        j.getCancelledAt()))
                .toList();
    }

    @Transactional
    public Cancelled cancel(Long id) {
        String orgId = org();
        ImportJobEntity job =
                jobs.findById(id)
                        .filter(j -> orgId.equals(j.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Import introuvable."));
        if (!KINDS.contains(job.getKind())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Cet import ne s'annule pas depuis Atlas.");
        }
        if (job.getCancelledAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cet import est déjà annulé.");
        }
        if (job.getCreatedAt() == null
                || job.getCreatedAt().isBefore(LocalDateTime.now().minusDays(DAYS))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Un import ne s'annule que pendant " + DAYS + " jours.");
        }
        // Une fiche modifiée après la fin de l'import est gardée.
        LocalDateTime done =
                (job.getUpdatedAt() == null ? job.getCreatedAt() : job.getUpdatedAt())
                        .plusSeconds(5);
        String user = TenantContext.getUserId();
        int archivedContacts = 0;
        int archivedDossiers = 0;
        int deletedCompanies = 0;
        List<String> kept = new ArrayList<>();
        List<ImportJobRecordEntity> list = records.findByJobIdOrderByIdAsc(job.getId());

        for (ImportJobRecordEntity r : list) {
            if (r.getEntityType() != ImportJobRecordEntity.Type.DOSSIER) continue;
            Dossier d = dossiers.findById(r.getEntityId()).orElse(null);
            if (d == null || !orgId.equals(d.getOrgId()) || d.getArchivedAt() != null) continue;
            if (d.getUpdatedAt() != null && d.getUpdatedAt().isAfter(done)) {
                kept.add("Dossier n° " + d.getId() + " : modifié depuis l'import.");
                continue;
            }
            try {
                dossierService.delete(d.getId());
                archivedDossiers++;
            } catch (ResponseStatusException e) {
                kept.add(
                        "Dossier n° "
                                + d.getId()
                                + " : il porte une pièce ou un rendez-vous à venir.");
            }
        }
        for (ImportJobRecordEntity r : list) {
            if (r.getEntityType() != ImportJobRecordEntity.Type.CONTACT) continue;
            ContactEntity c = contacts.findById(r.getEntityId()).orElse(null);
            if (c == null || !orgId.equals(c.getOrgId()) || c.getArchivedAt() != null) continue;
            if (c.getUpdatedAt() != null && c.getUpdatedAt().isAfter(done)) {
                kept.add("Contact « " + c.getDisplayName() + " » : modifié depuis l'import.");
                continue;
            }
            if (count(
                            "SELECT COUNT(*) FROM dossier WHERE org_id = ? AND contact_id = ? AND"
                                    + " archived_at IS NULL",
                            orgId,
                            c.getId())
                    > 0) {
                kept.add("Contact « " + c.getDisplayName() + " » : il a un dossier actif.");
                continue;
            }
            c.setArchivedAt(LocalDateTime.now());
            contacts.save(c);
            archivedContacts++;
        }
        boolean dossierKept = kept.stream().anyMatch(k -> k.startsWith("Dossier"));
        for (ImportJobRecordEntity r : list) {
            if (r.getEntityType() != ImportJobRecordEntity.Type.SOCIETE) continue;
            var s = companies.findById(r.getEntityId()).orElse(null);
            if (s == null || !orgId.equals(s.getOrgId())) continue;
            if (!contacts.findByOrgIdAndSocieteIdAndArchivedAtIsNullOrderByDisplayName(
                            orgId, s.getId())
                    .isEmpty()) {
                kept.add("Société « " + s.getName() + " » : des contacts actifs s'y rattachent.");
                continue;
            }
            if (dossierKept) {
                kept.add("Société « " + s.getName() + " » : un dossier de l'import est gardé.");
                continue;
            }
            if (count(
                            "SELECT COUNT(*) FROM customer WHERE org_id = ? AND societe_id = ?",
                            orgId,
                            s.getId())
                    > 0) {
                kept.add("Société « " + s.getName() + " » : elle est cliente.");
                continue;
            }
            contacts.flush();
            jdbc.update(
                    "UPDATE contact SET societe_id = NULL WHERE org_id = ? AND societe_id = ?",
                    orgId,
                    s.getId());
            companies.delete(s);
            deletedCompanies++;
        }
        job.setCancelledAt(LocalDateTime.now());
        job.setCancelledBy(user);
        jobs.save(job);
        return new Cancelled(
                job.getId(), archivedContacts, archivedDossiers, deletedCompanies, kept);
    }

    private int count(String sql, Object... args) {
        contacts.flush();
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private static String org() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return orgId;
    }

    private static int n(Integer v) {
        return v == null ? 0 : v;
    }
}
