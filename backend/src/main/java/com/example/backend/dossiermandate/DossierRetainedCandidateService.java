package com.example.backend.dossiermandate;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.pieces.DossierPieceService;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.ActivityService;
import com.example.backend.service.DossierMandateSheetService;
import com.example.backend.service.DossierMandateSheetService.Context;
import com.example.backend.util.CurrentUser;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Candidat retenu d'un mandat de location (SF-03 EX-CRM-087 à 089) : le dossier du locataire que
 * l'agence retient pour le bien. L'étape « Dossier complet » du mandat se lit alors sur les pièces
 * de ce candidat.
 *
 * <p>Les pièces informent et ne bloquent aucune étape (R-CRM-14) : ce service ne change jamais
 * l'étape du mandat, il dit seulement où en sont les pièces du candidat au regard de cette étape.
 * Un seul candidat retenu à la fois par mandat ; le lien reste tant que l'agence ne le retire pas.
 */
@Service
public class DossierRetainedCandidateService {

    /** Type de dossier d'un candidat : le dossier d'un locataire. */
    public static final String CANDIDATE_CASE_TYPE = "CRM_LEAD_RENT";

    /** Ce que la carte dit de l'étape « Dossier complet » au regard des pièces du candidat. */
    public static final String HINT_NONE = "NONE";

    /** Toutes les pièces sont reçues et le mandat n'a pas encore atteint « Dossier complet ». */
    public static final String HINT_READY = "READY_FOR_COMPLETE";

    /** Le mandat a atteint « Dossier complet » alors que des pièces du candidat manquent. */
    public static final String HINT_PIECES_MISSING = "PIECES_MISSING";

    /** Le mandat a atteint « Dossier complet » sans candidat retenu. */
    public static final String HINT_NO_CANDIDATE = "NO_CANDIDATE";

    private static final int MAX_OPTIONS = 20;

    /**
     * @param visible l'utilisateur a le droit de lire le dossier du candidat ; sinon ni son nom, ni
     *     son numéro, ni ses pièces ne sont donnés
     * @param missing libellés des pièces encore attendues
     * @param complete toutes les pièces attendues sont reçues (jamais vrai sans pièce attendue)
     */
    public record Candidate(
            Long dossierId,
            String name,
            boolean visible,
            int received,
            int total,
            List<String> missing,
            boolean complete) {}

    /**
     * @param candidate absent tant qu'aucun candidat n'est retenu
     * @param completeStageReached le mandat est à « Dossier complet » ou plus loin
     */
    public record Retained(
            Long dossierId,
            Candidate candidate,
            String retainedBy,
            LocalDateTime retainedAt,
            boolean completeStageReached,
            String hint) {}

    /**
     * Dossier de locataire proposé au choix ; {@code onListing} : il porte sur une annonce du bien.
     */
    public record Option(
            Long dossierId, String name, String statusCode, boolean onListing, boolean retained) {}

    /** Corps de {@code PUT /api/v1/dossiers/{id}/retained-candidate}. */
    public record Request(Long candidateDossierId) {}

    private final DossierMandateSheetService sheets;
    private final DossierRetainedCandidateRepository retained;
    private final DossierRepository dossiers;
    private final DossierPieceService pieces;
    private final ActivityService activities;
    private final EntityManager entityManager;

    public DossierRetainedCandidateService(
            DossierMandateSheetService sheets,
            DossierRetainedCandidateRepository retained,
            DossierRepository dossiers,
            DossierPieceService pieces,
            ActivityService activities,
            EntityManager entityManager) {
        this.sheets = sheets;
        this.retained = retained;
        this.dossiers = dossiers;
        this.pieces = pieces;
        this.activities = activities;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public Retained read(Long dossierId) {
        return read(rentMandate(dossierId));
    }

    /** Désigne ou remplace le candidat retenu. Rejouée, la demande n'écrit rien de plus. */
    @Transactional
    public Retained retain(Long dossierId, Request request) {
        if (request == null || request.candidateDossierId() == null) {
            throw new IllegalArgumentException("Le dossier du candidat à retenir est attendu.");
        }
        Context c = rentMandate(dossierId);
        // Lu avec les droits de l'utilisateur : autre agence ou dossier d'un collègue, 404.
        Dossier candidate =
                visible(c, request.candidateDossierId())
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: "
                                                        + request.candidateDossierId()));
        if (!CANDIDATE_CASE_TYPE.equals(
                DossierStatusCodes.effectiveCaseType(candidate.getCaseType()))) {
            throw new IllegalArgumentException(
                    "Le candidat retenu est le dossier d’un locataire : ce dossier n’en est pas"
                            + " un.");
        }
        if (candidate.getStatus() == DossierStatus.LOST) {
            throw new IllegalArgumentException(
                    "Ce dossier de locataire est perdu : il ne peut pas être retenu.");
        }
        DossierRetainedCandidateEntity row = retained.findByDossierId(dossierId).orElse(null);
        if (row != null && candidate.getId().equals(row.getCandidateDossierId())) {
            return read(c);
        }
        boolean replaced = row != null;
        if (row == null) {
            row = new DossierRetainedCandidateEntity(c.dossier().getOrgId(), dossierId);
        }
        String actor = CurrentUser.displayName().orElse("Système");
        row.setCandidateDossierId(candidate.getId());
        row.setRetainedByName(actor);
        retained.saveAndFlush(row);
        // La ligne ne dit ni le nom ni le numéro du candidat : un agent borné à ses dossiers lit
        // l'historique du mandat sans avoir forcément le droit de lire le dossier du locataire.
        activities.logActivity(
                dossierId,
                ActivityType.CANDIDATE_RETAINED,
                actor + (replaced ? " a remplacé le candidat retenu" : " a retenu un candidat"),
                Map.of("replaced", replaced));
        return read(c);
    }

    /** Retire le candidat retenu. Sans candidat retenu, la demande ne change rien. */
    @Transactional
    public Retained release(Long dossierId) {
        Context c = rentMandate(dossierId);
        retained.findByDossierId(dossierId)
                .ifPresent(
                        row -> {
                            retained.delete(row);
                            retained.flush();
                            activities.logActivity(
                                    dossierId,
                                    ActivityType.CANDIDATE_RELEASED,
                                    CurrentUser.displayName().orElse("Système")
                                            + " a retiré le candidat retenu",
                                    Map.of());
                        });
        return read(c);
    }

    /**
     * Dossiers de locataires de l'agence que l'utilisateur peut lire, non perdus : ceux qui portent
     * sur une annonce du bien d'abord, puis les plus récents. Vingt au plus.
     */
    @Transactional(readOnly = true)
    public List<Option> options(Long dossierId, String q) {
        Context c = rentMandate(dossierId);
        String like = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase() + "%";
        List<Long> listingIds = c.listings().stream().map(a -> a.getId()).toList();
        Long current =
                retained.findByDossierId(dossierId)
                        .map(DossierRetainedCandidateEntity::getCandidateDossierId)
                        .orElse(null);

        Map<Long, Option> found = new LinkedHashMap<>();
        if (!listingIds.isEmpty()) {
            for (Dossier d : candidates(c, like, listingIds)) {
                found.put(d.getId(), option(d, true, current));
            }
        }
        for (Dossier d : candidates(c, like, null)) {
            if (found.size() >= MAX_OPTIONS) {
                break;
            }
            found.putIfAbsent(d.getId(), option(d, false, current));
        }
        return List.copyOf(found.values());
    }

    // ------------------------------------------------------------------ lecture

    private Retained read(Context c) {
        Long dossierId = c.dossier().getId();
        boolean reached = completeStageReached(c.dossier());
        DossierRetainedCandidateEntity row = retained.findByDossierId(dossierId).orElse(null);
        if (row == null) {
            return new Retained(
                    dossierId, null, null, null, reached, reached ? HINT_NO_CANDIDATE : HINT_NONE);
        }
        Dossier dossier = visible(c, row.getCandidateDossierId()).orElse(null);
        Candidate candidate;
        String hint = HINT_NONE;
        if (dossier == null) {
            candidate = new Candidate(null, null, false, 0, 0, List.of(), false);
        } else {
            DossierPieceService.Pieces list = pieces.pieces(dossier.getId());
            List<String> missing = new ArrayList<>();
            list.pieces().stream().filter(p -> !p.received()).forEach(p -> missing.add(p.label()));
            boolean complete = list.total() > 0 && missing.isEmpty();
            candidate =
                    new Candidate(
                            dossier.getId(),
                            dossier.getLeadName(),
                            true,
                            list.received(),
                            list.total(),
                            List.copyOf(missing),
                            complete);
            if (reached && !missing.isEmpty()) {
                hint = HINT_PIECES_MISSING;
            } else if (!reached && complete && open(c.dossier())) {
                hint = HINT_READY;
            }
        }
        return new Retained(
                dossierId, candidate, row.getRetainedByName(), row.getUpdatedAt(), reached, hint);
    }

    /**
     * 404 hors de l'agence ou du périmètre de l'agent, 409 si ce n'est pas un mandat de location.
     */
    private Context rentMandate(Long dossierId) {
        Context c = sheets.context(dossierId);
        if (!DossierWorkflowCatalog.RENT_MANDATE.equals(c.caseType())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le candidat retenu se désigne sur un mandat de location.");
        }
        return c;
    }

    /** Le dossier du candidat, si l'utilisateur a le droit de le lire. */
    private java.util.Optional<Dossier> visible(Context c, Long candidateDossierId) {
        String orgId = c.dossier().getOrgId();
        // Lecture par requête : les filtres de l'entité (agence, « mes dossiers ») s'appliquent.
        return dossiers.findByIdWithRelations(candidateDossierId)
                .filter(d -> orgId.equals(d.getOrgId()));
    }

    /**
     * Le mandat est à « Dossier complet » ou plus loin dans son parcours. Lu dans l'ordre des
     * étapes du parcours du mandat de location ; un mandat perdu ne compte pas.
     */
    private static boolean completeStageReached(Dossier mandate) {
        DossierWorkflow workflow =
                DossierWorkflowCatalog.systemWorkflow(DossierWorkflowCatalog.RENT_MANDATE)
                        .orElse(null);
        if (workflow == null || mandate.getStatusCode() == null) {
            return false;
        }
        List<String> codes = workflow.stateCodes();
        int complete = codes.indexOf(DossierWorkflowCatalog.APPLICATION_COMPLETE);
        int current = codes.indexOf(mandate.getStatusCode());
        return complete >= 0
                && current >= complete
                && workflow.state(mandate.getStatusCode())
                        .map(s -> s.stage() != DossierWorkflow.Stage.LOST)
                        .orElse(false);
    }

    private static boolean open(Dossier mandate) {
        return mandate.getStatus() != DossierStatus.WON
                && mandate.getStatus() != DossierStatus.LOST;
    }

    private List<Dossier> candidates(Context c, String like, List<Long> listingIds) {
        StringBuilder hql =
                new StringBuilder(
                        "SELECT d FROM Dossier d WHERE d.orgId = :orgId AND d.caseType = :caseType"
                                + " AND d.status <> :lost");
        if (like != null) {
            hql.append(" AND (LOWER(d.leadName) LIKE :q OR d.leadPhone LIKE :q)");
        }
        if (listingIds != null) {
            hql.append(" AND d.annonceId IN :listings");
        }
        hql.append(" ORDER BY d.updatedAt DESC, d.id DESC");
        var query =
                entityManager
                        .createQuery(hql.toString(), Dossier.class)
                        .setParameter("orgId", c.dossier().getOrgId())
                        .setParameter("caseType", CANDIDATE_CASE_TYPE)
                        .setParameter("lost", DossierStatus.LOST)
                        .setMaxResults(MAX_OPTIONS);
        if (like != null) {
            query.setParameter("q", like);
        }
        if (listingIds != null) {
            query.setParameter("listings", listingIds);
        }
        return query.getResultList();
    }

    private static Option option(Dossier d, boolean onListing, Long current) {
        return new Option(
                d.getId(),
                d.getLeadName(),
                d.getStatusCode(),
                onListing,
                d.getId().equals(current));
    }
}
