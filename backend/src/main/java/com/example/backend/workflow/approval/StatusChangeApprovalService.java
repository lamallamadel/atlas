package com.example.backend.workflow.approval;

import com.example.backend.dto.DossierStatusPatchRequest;
import com.example.backend.entity.Dossier;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.repository.DossierRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.DossierService;
import com.example.backend.service.DossierStatusCodeValidationService;
import com.example.backend.service.NotificationService;
import com.example.backend.service.WorkflowValidationService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Passages de statut soumis à la validation d'un manager ({@code requiresApproval} sur le passage
 * du workflow actif de l'agence). Un agent qui fait un tel passage crée une demande ; un manager ou
 * l'administrateur la valide (le passage s'applique en son nom, avec les mêmes contrôles) ou la
 * refuse ; le demandeur est prévenu. Managers et administrateur passent directement.
 */
@Service
public class StatusChangeApprovalService {

    private static final Logger log = LoggerFactory.getLogger(StatusChangeApprovalService.class);

    public record RequestView(
            Long id,
            Long dossierId,
            String dossierName,
            String fromCode,
            String fromName,
            String toCode,
            String toName,
            String status,
            String requestedBy,
            String reason,
            String lossReason,
            String wonReason,
            LocalDateTime createdAt,
            String decidedBy,
            LocalDateTime decidedAt,
            String decisionNote) {}

    private final StatusChangeRequestRepository requests;
    private final DossierRepository dossiers;
    private final DossierService dossierService;
    private final WorkflowValidationService validation;
    private final DossierStatusCodeValidationService labels;
    private final NotificationService notifications;
    private final ApplicationEventPublisher events;

    public StatusChangeApprovalService(
            StatusChangeRequestRepository requests,
            DossierRepository dossiers,
            DossierService dossierService,
            WorkflowValidationService validation,
            DossierStatusCodeValidationService labels,
            NotificationService notifications,
            ApplicationEventPublisher events) {
        this.requests = requests;
        this.dossiers = dossiers;
        this.dossierService = dossierService;
        this.validation = validation;
        this.labels = labels;
        this.notifications = notifications;
        this.events = events;
    }

    /**
     * Si ce passage demandé par un agent exige une validation : contrôles habituels (sans rien
     * changer), puis demande en attente. Vide si le passage peut s'appliquer directement.
     */
    @Transactional
    public Optional<RequestView> requestIfNeeded(Long dossierId, DossierStatusPatchRequest patch) {
        if (AccessPolicy.isManagerOrAdmin()) {
            return Optional.empty();
        }
        Dossier d = dossier(dossierId);
        String target =
                patch.getStatusCode() != null && !patch.getStatusCode().isBlank()
                        ? DossierStatusCodes.normalize(patch.getStatusCode())
                        : DossierStatusCodes.toCode(patch.getStatus());
        if (target == null) {
            return Optional.empty();
        }
        String from = currentCode(d);
        Optional<DossierWorkflow> workflow = validation.workflowOf(d.getCaseType());
        boolean needsApproval =
                workflow
                        .flatMap(DossierWorkflow::definition)
                        .map(def -> def.getTransitionsJson())
                        .orElse(List.of())
                        .stream()
                        .anyMatch(
                                t ->
                                        Objects.equals(t.get("fromState"), from)
                                                && Objects.equals(t.get("toState"), target)
                                                && Boolean.TRUE.equals(t.get("requiresApproval")));
        if (!needsApproval) {
            return Optional.empty();
        }
        if (!requests.findByDossierIdAndStatus(d.getId(), StatusChangeRequest.PENDING).isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "APPROVAL_PENDING: une demande de passage attend déjà la validation d'un"
                            + " manager pour ce dossier.");
        }
        // Contrôles du passage avec les raisons fournies, sans modifier le dossier.
        String lossBefore = d.getLossReason();
        String wonBefore = d.getWonReason();
        try {
            if (patch.getLossReason() != null) {
                d.setLossReason(patch.getLossReason());
            }
            if (patch.getWonReason() != null) {
                d.setWonReason(patch.getWonReason());
            }
            validation.checkTransition(d, from, target);
        } finally {
            d.setLossReason(lossBefore);
            d.setWonReason(wonBefore);
        }

        StatusChangeRequest r = new StatusChangeRequest();
        r.setOrgId(d.getOrgId());
        r.setDossierId(d.getId());
        r.setFromCode(from);
        r.setToCode(target);
        r.setRequestedBy(CurrentUser.id().orElse(null));
        r.setLossReason(patch.getLossReason());
        r.setWonReason(patch.getWonReason());
        r.setReason(patch.getReason());
        LocalDateTime now = LocalDateTime.now();
        r.setCreatedAt(now);
        r.setUpdatedAt(now);
        requests.save(r);
        events.publishEvent(
                AgencyAlert.of(
                        d.getOrgId(),
                        "Passage à valider : " + name(d.getLeadName()),
                        who()
                                + " demande de passer le dossier de « "
                                + label(from)
                                + " » à « "
                                + label(target)
                                + " ».",
                        "/pro/validations"));
        return Optional.of(view(r, d));
    }

    @Transactional(readOnly = true)
    public List<RequestView> list(Long dossierId, String status) {
        List<StatusChangeRequest> rows;
        if (dossierId != null) {
            dossier(dossierId);
            rows = requests.findByDossierIdOrderByIdDesc(dossierId);
        } else if (AccessPolicy.isManagerOrAdmin()) {
            rows =
                    status == null || status.isBlank()
                            ? requests.findTop100ByOrderByIdDesc()
                            : requests.findByStatusOrderByIdDesc(status.toUpperCase());
        } else {
            rows = requests.findByRequestedByOrderByIdDesc(CurrentUser.id().orElse(""));
        }
        String orgId = TenantContext.getOrgId();
        return rows.stream()
                .filter(r -> r.getOrgId().equals(orgId))
                .filter(
                        r ->
                                status == null
                                        || status.isBlank()
                                        || status.equalsIgnoreCase(r.getStatus()))
                .map(r -> view(r, dossiers.findById(r.getDossierId()).orElse(null)))
                .toList();
    }

    @Transactional
    public RequestView approve(Long id, String note) {
        requireManager();
        StatusChangeRequest r = pending(id);
        Dossier d = dossier(r.getDossierId());
        if (!Objects.equals(currentCode(d), r.getFromCode())) {
            r.setStatus(StatusChangeRequest.EXPIRED);
            r.setUpdatedAt(LocalDateTime.now());
            requests.save(r);
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "APPROVAL_STALE: le dossier a changé de statut depuis la demande ; elle n'est"
                            + " plus d'actualité.");
        }
        DossierStatusPatchRequest patch = new DossierStatusPatchRequest();
        patch.setStatusCode(r.getToCode());
        patch.setLossReason(r.getLossReason());
        patch.setWonReason(r.getWonReason());
        patch.setReason(
                (r.getReason() == null || r.getReason().isBlank() ? "" : r.getReason() + " — ")
                        + "validé par un manager");
        dossierService.patchStatus(d.getId(), patch);
        decide(r, StatusChangeRequest.APPROVED, note);
        tell(
                r,
                d,
                "Passage validé : " + name(d.getLeadName()),
                "Votre demande de passer le dossier à « "
                        + label(r.getToCode())
                        + " » est validée"
                        + (blank(note) ? "." : " : " + note.trim()));
        return view(r, d);
    }

    @Transactional
    public RequestView reject(Long id, String note) {
        requireManager();
        StatusChangeRequest r = pending(id);
        Dossier d = dossier(r.getDossierId());
        decide(r, StatusChangeRequest.REJECTED, note);
        tell(
                r,
                d,
                "Passage refusé : " + name(d.getLeadName()),
                "Votre demande de passer le dossier à « "
                        + label(r.getToCode())
                        + " » est refusée"
                        + (blank(note) ? "." : " : " + note.trim()));
        return view(r, d);
    }

    @Transactional
    public RequestView cancel(Long id) {
        StatusChangeRequest r = pending(id);
        if (!Objects.equals(r.getRequestedBy(), CurrentUser.id().orElse(null))) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Seul l'auteur de la demande peut la retirer.");
        }
        r.setStatus(StatusChangeRequest.CANCELLED);
        r.setUpdatedAt(LocalDateTime.now());
        requests.save(r);
        return view(r, dossier(r.getDossierId()));
    }

    // ── interne ────────────────────────────────────────────────────────────────

    private static void requireManager() {
        if (!AccessPolicy.isManagerOrAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Seuls les managers et l'administrateur valident.");
        }
    }

    private StatusChangeRequest pending(Long id) {
        StatusChangeRequest r =
                requests.findById(id)
                        .filter(x -> x.getOrgId().equals(TenantContext.getOrgId()))
                        .orElseThrow(
                                () -> new EntityNotFoundException("Demande introuvable : " + id));
        if (!StatusChangeRequest.PENDING.equals(r.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "APPROVAL_DECIDED: cette demande n'est plus en attente.");
        }
        return r;
    }

    private Dossier dossier(Long id) {
        return dossiers.findById(id)
                .filter(x -> x.getOrgId().equals(TenantContext.getOrgId()))
                .orElseThrow(() -> new EntityNotFoundException("Dossier not found with id: " + id));
    }

    private void decide(StatusChangeRequest r, String status, String note) {
        r.setStatus(status);
        r.setDecidedBy(CurrentUser.id().orElse(null));
        r.setDecidedAt(LocalDateTime.now());
        r.setDecisionNote(blank(note) ? null : note.trim());
        r.setUpdatedAt(LocalDateTime.now());
        requests.save(r);
    }

    private void tell(StatusChangeRequest r, Dossier d, String subject, String message) {
        if (r.getRequestedBy() == null) {
            return;
        }
        try {
            notifications.createInAppNotification(
                    d.getOrgId(),
                    d.getId(),
                    r.getRequestedBy(),
                    subject,
                    message,
                    "/pro/dossiers/" + d.getId());
        } catch (RuntimeException e) {
            log.warn("Notification de décision non créée : {}", e.getMessage());
        }
    }

    private RequestView view(StatusChangeRequest r, Dossier d) {
        return new RequestView(
                r.getId(),
                r.getDossierId(),
                d == null ? null : d.getLeadName(),
                r.getFromCode(),
                label(r.getFromCode()),
                r.getToCode(),
                label(r.getToCode()),
                r.getStatus(),
                r.getRequestedBy(),
                r.getReason(),
                r.getLossReason(),
                r.getWonReason(),
                r.getCreatedAt(),
                r.getDecidedBy(),
                r.getDecidedAt(),
                r.getDecisionNote());
    }

    private String label(String code) {
        if (code == null) {
            return null;
        }
        String l = labels.label("CASE_STATUS", code);
        return l == null || l.isBlank() ? code : l;
    }

    private static String currentCode(Dossier d) {
        String code = DossierStatusCodes.normalize(d.getStatusCode());
        return code == null || code.isBlank() ? DossierStatusCodes.toCode(d.getStatus()) : code;
    }

    private static String who() {
        return CurrentUser.displayName().orElse("Un agent");
    }

    private static String name(String n) {
        return n == null || n.isBlank() ? "dossier sans nom" : n;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
