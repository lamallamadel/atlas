package com.example.backend.pieces;

import com.example.backend.util.TenantContext;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Liste des pièces qu'une agence attend pour chaque type de dossier (SF-03 EX-CRM-063). Tant que
 * l'agence n'a rien réglé pour un type, le modèle système s'applique ({@link PieceCatalog}).
 * Retirer une pièce de la liste ne supprime ni document ni mention : elle cesse d'être comptée.
 */
@Service
public class DossierPieceRuleService {

    public static final int MAX_PIECES = 20;
    public static final int MAX_LABEL = 120;

    /** Préfixe du code d'une pièce ajoutée par une agence : jamais celui d'une pièce du modèle. */
    private static final String AGENCY_PREFIX = "AG_";

    /**
     * @param system la pièce vient du modèle système (son code y figure) ; sinon l'agence l'a
     *     ajoutée
     */
    public record RulePiece(String code, String label, boolean system) {}

    /**
     * @param custom l'agence a réglé sa propre liste pour ce type ; sinon c'est le modèle système
     */
    public record TypeRules(String caseType, boolean custom, List<RulePiece> pieces) {}

    /** Pièce demandée par l'administrateur : sans code, c'est une pièce nouvelle. */
    public record Item(String code, String label) {}

    private final DossierPieceRuleRepository repository;

    public DossierPieceRuleService(DossierPieceRuleRepository repository) {
        this.repository = repository;
    }

    /** Pièces attendues par cette agence pour un type ; vide pour un type sans pièce. */
    @Transactional(readOnly = true)
    public List<PieceCatalog.Piece> list(String orgId, String caseType) {
        if (!PieceCatalog.hasPieces(caseType)) {
            return List.of();
        }
        List<DossierPieceRuleEntity> own = repository.findByOrgAndCaseType(orgId, caseType);
        return own.isEmpty() ? PieceCatalog.model(caseType) : pieces(own);
    }

    /** Pièces attendues par cette agence pour chaque type qui en a, en une requête. */
    @Transactional(readOnly = true)
    public Map<String, List<PieceCatalog.Piece>> lists(String orgId) {
        Map<String, List<DossierPieceRuleEntity>> own =
                repository.findByOrg(orgId).stream()
                        .collect(
                                Collectors.groupingBy(
                                        DossierPieceRuleEntity::getCaseType,
                                        LinkedHashMap::new,
                                        Collectors.toList()));
        Map<String, List<PieceCatalog.Piece>> lists = new LinkedHashMap<>();
        for (String caseType : PieceCatalog.CASE_TYPES) {
            List<DossierPieceRuleEntity> rows = own.get(caseType);
            lists.put(caseType, rows == null ? PieceCatalog.model(caseType) : pieces(rows));
        }
        return lists;
    }

    /** Les listes de l'agence, type par type, pour l'écran « Règles des dossiers ». */
    @Transactional(readOnly = true)
    public List<TypeRules> rules() {
        String orgId = orgId();
        Set<String> custom =
                repository.findByOrg(orgId).stream()
                        .map(DossierPieceRuleEntity::getCaseType)
                        .collect(Collectors.toSet());
        List<TypeRules> rules = new ArrayList<>();
        lists(orgId)
                .forEach(
                        (caseType, pieces) ->
                                rules.add(view(caseType, custom.contains(caseType), pieces)));
        return rules;
    }

    /** Remplace la liste de l'agence pour un type, dans l'ordre reçu. */
    @Transactional
    public TypeRules replace(String caseType, List<Item> items) {
        String orgId = orgId();
        requireType(caseType);
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException(
                    "Gardez au moins une pièce, ou revenez au modèle d'Atlas.");
        }
        if (items.size() > MAX_PIECES) {
            throw new IllegalArgumentException(
                    "Au plus " + MAX_PIECES + " pièces par type de dossier.");
        }
        // Un code repris doit déjà exister : celui du modèle, ou celui d'une pièce de l'agence.
        Set<String> known = new HashSet<>();
        PieceCatalog.model(caseType).forEach(p -> known.add(p.code()));
        repository.findByOrgAndCaseType(orgId, caseType).forEach(r -> known.add(r.getCode()));

        Set<String> codes = new HashSet<>();
        Set<String> labels = new HashSet<>();
        List<PieceCatalog.Piece> pieces = new ArrayList<>();
        for (Item item : items) {
            String label = item == null || item.label() == null ? "" : item.label().trim();
            if (label.isEmpty()) {
                throw new IllegalArgumentException("Chaque pièce doit avoir un nom.");
            }
            if (label.length() > MAX_LABEL) {
                throw new IllegalArgumentException(
                        "Le nom d'une pièce ne dépasse pas " + MAX_LABEL + " caractères.");
            }
            if (!labels.add(label.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException(
                        "La pièce « " + label + " » figure deux fois dans la liste.");
            }
            String code = item.code() == null || item.code().isBlank() ? null : item.code().trim();
            if (code == null) {
                code =
                        AGENCY_PREFIX
                                + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            } else if (!known.contains(code)) {
                throw new IllegalArgumentException(
                        "La pièce « " + label + " » porte un code inconnu pour ce type.");
            }
            if (!codes.add(code)) {
                throw new IllegalArgumentException(
                        "La pièce « " + label + " » figure deux fois dans la liste.");
            }
            pieces.add(new PieceCatalog.Piece(code, label));
        }

        repository.deleteByOrgAndCaseType(orgId, caseType);
        int order = 0;
        for (PieceCatalog.Piece piece : pieces) {
            repository.save(
                    new DossierPieceRuleEntity(
                            orgId, caseType, piece.code(), piece.label(), order++));
        }
        return view(caseType, true, pieces);
    }

    /** Revient au modèle système pour un type. Sans liste propre, la demande ne change rien. */
    @Transactional
    public TypeRules reset(String caseType) {
        String orgId = orgId();
        requireType(caseType);
        repository.deleteByOrgAndCaseType(orgId, caseType);
        return view(caseType, false, PieceCatalog.model(caseType));
    }

    private static TypeRules view(String caseType, boolean custom, List<PieceCatalog.Piece> list) {
        Set<String> model =
                PieceCatalog.model(caseType).stream()
                        .map(PieceCatalog.Piece::code)
                        .collect(Collectors.toSet());
        return new TypeRules(
                caseType,
                custom,
                list.stream()
                        .map(p -> new RulePiece(p.code(), p.label(), model.contains(p.code())))
                        .toList());
    }

    private static List<PieceCatalog.Piece> pieces(List<DossierPieceRuleEntity> rows) {
        return rows.stream().map(r -> new PieceCatalog.Piece(r.getCode(), r.getLabel())).toList();
    }

    private static void requireType(String caseType) {
        if (!PieceCatalog.hasPieces(caseType)) {
            throw new IllegalArgumentException(
                    "Ce type de dossier n'a pas de pièces attendues à régler.");
        }
    }

    private static String orgId() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return orgId;
    }
}
