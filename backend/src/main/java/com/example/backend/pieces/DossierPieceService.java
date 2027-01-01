package com.example.backend.pieces;

import com.example.backend.entity.DocumentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.repository.DocumentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.ActivityService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierStatusCodes;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pièces attendues d'un dossier (SF-03 EX-CRM-058 à 062) : la liste selon le type, et pour chaque
 * pièce si elle est reçue. Une pièce n'est reçue que par un fait vérifiable (R-CRM-15) : un
 * document du dossier lui est rattaché, l'agent la déclare « vue sur place », ou, pour le mandat
 * signé, le mandat du dossier a été signé sur Atlas. Rien ici ne bloque une étape (R-CRM-14).
 */
@Service
public class DossierPieceService {

    public static final String SOURCE_DOCUMENT = "DOCUMENT";
    public static final String SOURCE_SIGNED_ON_ATLAS = "SIGNED_ON_ATLAS";
    public static final String SOURCE_SEEN_ON_SITE = "SEEN_ON_SITE";

    /** Document rattaché à une pièce : de quoi l'ouvrir depuis la carte. */
    public record Attached(Long id, String fileName) {}

    /**
     * @param source d'où vient la réception, dans cet ordre de préférence : {@code DOCUMENT},
     *     {@code SIGNED_ON_ATLAS}, {@code SEEN_ON_SITE} ; absente tant que la pièce est attendue
     * @param seenOnSite l'agent a déclaré la pièce vue sur place (même si un document l'a rejointe
     *     depuis) ; {@code seenBy} et {@code seenAt} disent qui et quand
     * @param signedAt date de signature du mandat sur Atlas, pour la pièce « Mandat signé »
     */
    public record Piece(
            String code,
            String label,
            boolean received,
            String source,
            List<Attached> documents,
            boolean seenOnSite,
            String seenBy,
            LocalDateTime seenAt,
            LocalDateTime signedAt) {}

    /** {@code total} à zéro : ce type de dossier n'a pas de pièce attendue. */
    public record Pieces(
            Long dossierId, String caseType, int total, int received, List<Piece> pieces) {}

    /** Avancement des pièces d'un dossier, pour l'aperçu de la liste (EX-CRM-062). */
    public record Progress(int received, int total) {}

    private final DossierRepository dossiers;
    private final DocumentRepository documents;
    private final DossierPieceSeenRepository seen;
    private final DossierPieceRuleService rules;
    private final ActivityService activities;
    private final EntityManager entityManager;

    public DossierPieceService(
            DossierRepository dossiers,
            DocumentRepository documents,
            DossierPieceSeenRepository seen,
            DossierPieceRuleService rules,
            ActivityService activities,
            EntityManager entityManager) {
        this.dossiers = dossiers;
        this.documents = documents;
        this.seen = seen;
        this.rules = rules;
        this.activities = activities;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public Pieces pieces(Long dossierId) {
        String orgId = orgId();
        return read(orgId, dossier(orgId, dossierId));
    }

    /** L'agent déclare une pièce vue sur place. Rejouée, la demande ne change rien. */
    @Transactional
    public Pieces markSeen(Long dossierId, String code) {
        String orgId = orgId();
        Dossier dossier = dossier(orgId, dossierId);
        PieceCatalog.Piece piece = expected(orgId, dossier, code);
        if (seen.findByDossierIdAndCode(dossierId, piece.code()).isEmpty()) {
            String actor = CurrentUser.displayName().orElse("Système");
            seen.save(new DossierPieceSeenEntity(orgId, dossierId, piece.code(), actor));
            activities.logActivity(
                    dossierId,
                    ActivityType.PIECE_SEEN_ON_SITE,
                    actor + " a déclaré la pièce « " + piece.label() + " » vue sur place",
                    Map.of("pieceCode", piece.code()));
        }
        return read(orgId, dossier);
    }

    /** L'agent retire la mention « vue sur place ». Sans mention, la demande ne change rien. */
    @Transactional
    public Pieces unmarkSeen(Long dossierId, String code) {
        String orgId = orgId();
        Dossier dossier = dossier(orgId, dossierId);
        // Le code n'est pas contrôlé contre la liste : une pièce que l'agence a retirée de sa
        // liste doit pouvoir perdre sa mention.
        seen.findByDossierIdAndCode(dossierId, code)
                .ifPresent(
                        mention -> {
                            seen.delete(mention);
                            seen.flush();
                            String actor = CurrentUser.displayName().orElse("Système");
                            activities.logActivity(
                                    dossierId,
                                    ActivityType.PIECE_SEEN_REMOVED,
                                    actor
                                            + " a retiré la mention « vue sur place » de la pièce « "
                                            + label(orgId, dossier, code)
                                            + " »",
                                    Map.of("pieceCode", code));
                        });
        return read(orgId, dossier);
    }

    /**
     * Rattache un document à une pièce de son dossier, ou le détache ({@code code} vide). Le
     * partage avec le client reste un choix à part (EX-CRM-061).
     */
    @Transactional
    public DocumentEntity attach(Long documentId, String code) {
        String orgId = orgId();
        DocumentEntity document =
                documents
                        .findByIdAndOrgId(documentId, orgId)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Document not found with id: " + documentId));
        if (code == null || code.isBlank()) {
            document.setPieceCode(null);
        } else {
            Dossier dossier = dossier(orgId, document.getDossierId());
            document.setPieceCode(expected(orgId, dossier, code).code());
        }
        return documents.save(document);
    }

    /**
     * Code de pièce à porter sur un document qu'on dépose dans ce dossier : contrôlé contre la
     * liste du type. Vide : le document n'est rattaché à aucune pièce.
     */
    @Transactional(readOnly = true)
    public String codeForUpload(Dossier dossier, String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return expected(dossier.getOrgId(), dossier, code).code();
    }

    /**
     * Avancement des pièces de plusieurs dossiers visibles, en un nombre constant de requêtes.
     * Seuls les dossiers dont le type a des pièces attendues figurent dans la réponse.
     *
     * @param caseTypes type de chaque dossier, déjà lu avec les droits de l'utilisateur
     */
    @Transactional(readOnly = true)
    public Map<Long, Progress> progress(Map<Long, String> caseTypes) {
        String orgId = orgId();
        Map<String, List<PieceCatalog.Piece>> lists = rules.lists(orgId);
        Map<Long, List<PieceCatalog.Piece>> expected = new LinkedHashMap<>();
        caseTypes.forEach(
                (id, caseType) -> {
                    List<PieceCatalog.Piece> list = lists.getOrDefault(caseType, List.of());
                    if (!list.isEmpty()) {
                        expected.put(id, list);
                    }
                });
        if (expected.isEmpty()) {
            return Map.of();
        }
        Set<Long> ids = expected.keySet();
        Map<Long, Set<String>> received = new HashMap<>();
        for (Object[] row :
                entityManager
                        .createQuery(
                                "SELECT d.dossierId, d.pieceCode FROM DocumentEntity d"
                                        + " WHERE d.dossierId IN :ids AND d.pieceCode IS NOT NULL",
                                Object[].class)
                        .setParameter("ids", ids)
                        .getResultList()) {
            received.computeIfAbsent((Long) row[0], k -> new HashSet<>()).add((String) row[1]);
        }
        for (Object[] row : seen.codesByDossier(ids)) {
            received.computeIfAbsent((Long) row[0], k -> new HashSet<>()).add((String) row[1]);
        }
        for (Long id : signedOnAtlas(orgId, ids).keySet()) {
            received.computeIfAbsent(id, k -> new HashSet<>()).add(PieceCatalog.SIGNED_MANDATE);
        }
        Map<Long, Progress> progress = new HashMap<>();
        expected.forEach(
                (id, list) -> {
                    Set<String> codes = received.getOrDefault(id, Set.of());
                    int count = (int) list.stream().filter(p -> codes.contains(p.code())).count();
                    progress.put(id, new Progress(count, list.size()));
                });
        return progress;
    }

    private Pieces read(String orgId, Dossier dossier) {
        String caseType = DossierStatusCodes.effectiveCaseType(dossier.getCaseType());
        List<PieceCatalog.Piece> expected = rules.list(orgId, caseType);
        if (expected.isEmpty()) {
            return new Pieces(dossier.getId(), caseType, 0, 0, List.of());
        }
        Map<String, List<Attached>> attached = new HashMap<>();
        for (DocumentEntity document : documents.findByDossierId(dossier.getId())) {
            if (document.getPieceCode() != null) {
                attached.computeIfAbsent(document.getPieceCode(), k -> new ArrayList<>())
                        .add(new Attached(document.getId(), document.getFileName()));
            }
        }
        Map<String, DossierPieceSeenEntity> mentions = new HashMap<>();
        for (DossierPieceSeenEntity mention : seen.findByDossierId(dossier.getId())) {
            mentions.put(mention.getPieceCode(), mention);
        }
        LocalDateTime signedAt =
                signedOnAtlas(orgId, List.of(dossier.getId())).get(dossier.getId());

        List<Piece> pieces = new ArrayList<>();
        int received = 0;
        for (PieceCatalog.Piece piece : expected) {
            List<Attached> files = attached.getOrDefault(piece.code(), List.of());
            DossierPieceSeenEntity mention = mentions.get(piece.code());
            LocalDateTime signed =
                    PieceCatalog.SIGNED_MANDATE.equals(piece.code()) ? signedAt : null;
            String source =
                    !files.isEmpty()
                            ? SOURCE_DOCUMENT
                            : signed != null
                                    ? SOURCE_SIGNED_ON_ATLAS
                                    : mention != null ? SOURCE_SEEN_ON_SITE : null;
            if (source != null) {
                received++;
            }
            pieces.add(
                    new Piece(
                            piece.code(),
                            piece.label(),
                            source != null,
                            source,
                            files,
                            mention != null,
                            mention == null ? null : mention.getSeenByName(),
                            mention == null ? null : mention.getCreatedAt(),
                            signed));
        }
        return new Pieces(dossier.getId(), caseType, pieces.size(), received, pieces);
    }

    /**
     * Dossiers dont le mandat a été signé sur Atlas par cette agence, avec la date de signature. Le
     * dossier d'un mandat est toujours celui de son agence (fk_mandate_dossier).
     *
     * <p>La preuve est le document du mandat signé en ligne par les deux parties ({@code
     * mandate_document.completed_at}), et non {@code mandate.signed_at} : cette date est aussi
     * posée quand l'agence déclare une signature sur papier ou passe le dossier à « Mandat signé »,
     * sans rien qui le prouve (R-CRM-15). Un mandat signé sur papier se justifie par son scan.
     */
    private Map<Long, LocalDateTime> signedOnAtlas(String orgId, Collection<Long> dossierIds) {
        Map<Long, LocalDateTime> signed = new HashMap<>();
        for (Object[] row :
                entityManager
                        .createQuery(
                                "SELECT m.dossierId, d.completedAt"
                                        + " FROM MandateEntity m, MandateDocumentEntity d"
                                        + " WHERE d.mandateId = m.id AND m.dossierId IN :ids"
                                        + " AND m.agencyOrgId = :orgId"
                                        + " AND d.completedAt IS NOT NULL",
                                Object[].class)
                        .setParameter("ids", dossierIds)
                        .setParameter("orgId", orgId)
                        .getResultList()) {
            signed.put((Long) row[0], (LocalDateTime) row[1]);
        }
        return signed;
    }

    /** La pièce du type du dossier qui porte ce code ; 400 si le type ne l'attend pas. */
    private PieceCatalog.Piece expected(String orgId, Dossier dossier, String code) {
        String caseType = DossierStatusCodes.effectiveCaseType(dossier.getCaseType());
        return rules.list(orgId, caseType).stream()
                .filter(p -> p.code().equals(code))
                .findFirst()
                .orElseThrow(
                        () ->
                                new IllegalArgumentException(
                                        "Cette pièce n'est pas attendue pour ce type de dossier."));
    }

    private String label(String orgId, Dossier dossier, String code) {
        String caseType = DossierStatusCodes.effectiveCaseType(dossier.getCaseType());
        return rules.list(orgId, caseType).stream()
                .filter(p -> p.code().equals(code))
                .map(PieceCatalog.Piece::label)
                .findFirst()
                .orElse(code);
    }

    /** Lecture par requête : les filtres de l'entité (agence, « mes dossiers ») s'appliquent. */
    private Dossier dossier(String orgId, Long dossierId) {
        return dossiers.findByIdWithRelations(dossierId)
                .filter(d -> orgId.equals(d.getOrgId()))
                .orElseThrow(
                        () ->
                                new EntityNotFoundException(
                                        "Dossier not found with id: " + dossierId));
    }

    private static String orgId() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return orgId;
    }
}
