package com.example.backend.listingimport;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.ImportJobEntity;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.LeadEntity;
import com.example.backend.people.LeadRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.ImportJobRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.UserService;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Origine d'une personne importée (SF-31, EX-QDD-032) : fichier, feuille, date et auteur de
 * l'import, lus sur la fiche dossier et la fiche contact à côté des consentements, qui restent «
 * Non renseigné » : un import n'en donne jamais (R-QDD-08). 204 si la personne n'a pas été
 * importée.
 */
@RestController
@Tag(name = "Qualité des données", description = "Origine des données importées (SF-31)")
public class ImportOriginController {

    public record ImportOrigin(
            String kind,
            String filename,
            String sheet,
            LocalDateTime importedAt,
            String importedByName) {}

    private final DossierRepository dossiers;
    private final ContactRepository contacts;
    private final LeadRepository leads;
    private final ImportJobRepository jobs;
    private final UserService users;

    public ImportOriginController(
            DossierRepository dossiers,
            ContactRepository contacts,
            LeadRepository leads,
            ImportJobRepository jobs,
            UserService users) {
        this.dossiers = dossiers;
        this.contacts = contacts;
        this.leads = leads;
        this.jobs = jobs;
        this.users = users;
    }

    @GetMapping("/api/v1/dossiers/{id:\\d+}/import-origin")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Import d'où vient la personne du dossier")
    @Transactional(readOnly = true)
    public ResponseEntity<ImportOrigin> ofDossier(@PathVariable Long id) {
        String orgId = org();
        Dossier d =
                dossiers.findById(id)
                        .filter(x -> orgId.equals(x.getOrgId()))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Optional<ContactEntity> contact =
                d.getContactId() == null ? Optional.empty() : contacts.findById(d.getContactId());
        Long jobId = contact.filter(this::visible).map(ContactEntity::getImportJobId).orElse(null);
        if (jobId == null && d.getLeadId() != null) {
            jobId = leads.findById(d.getLeadId()).map(LeadEntity::getImportJobId).orElse(null);
        }
        return answer(orgId, jobId);
    }

    @GetMapping("/api/v1/contacts/{id:\\d+}/import-origin")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Import d'où vient le contact")
    @Transactional(readOnly = true)
    public ResponseEntity<ImportOrigin> ofContact(@PathVariable Long id) {
        String orgId = org();
        ContactEntity c =
                contacts.findById(id)
                        .filter(x -> orgId.equals(x.getOrgId()) && visible(x))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Long jobId = c.getImportJobId();
        if (jobId == null) {
            jobId =
                    leads.findFirstByContactIdAndImportJobIdIsNotNullOrderByIdAsc(c.getId())
                            .map(LeadEntity::getImportJobId)
                            .orElse(null);
        }
        return answer(orgId, jobId);
    }

    private ResponseEntity<ImportOrigin> answer(String orgId, Long jobId) {
        if (jobId == null) {
            return ResponseEntity.noContent().build();
        }
        Optional<ImportJobEntity> job =
                jobs.findById(jobId).filter(j -> orgId.equals(j.getOrgId()));
        return job.map(
                        j ->
                                ResponseEntity.ok(
                                        new ImportOrigin(
                                                j.getKind(),
                                                j.getFilename(),
                                                j.getSheetName(),
                                                j.getCreatedAt(),
                                                j.getCreatedBy() == null
                                                        ? null
                                                        : users.getUserDisplayName(
                                                                j.getCreatedBy()))))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    private boolean visible(ContactEntity c) {
        return AccessPolicy.canSeeContact(c.isConfidential(), c.getCreatedBy());
    }

    private static String org() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return orgId;
    }
}
