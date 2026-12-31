package com.example.backend.pieces;

import java.util.List;
import java.util.Map;

/**
 * Modèle système des pièces attendues par type de dossier (SF-03 EX-CRM-058). Il vaut pour toute
 * agence qui n'a pas réglé sa propre liste. Un prospect et une demande de démo n'ont aucune pièce
 * attendue. Le code d'une pièce ne change jamais : c'est lui que portent les documents rattachés.
 */
public final class PieceCatalog {

    /** Une pièce attendue : son code stable et son libellé. */
    public record Piece(String code, String label) {}

    /** La pièce que coche seule la signature du mandat sur Atlas (EX-CRM-059). */
    public static final String SIGNED_MANDATE = "SIGNED_MANDATE";

    private static final Piece OWNER_ID = new Piece("OWNER_ID", "Pièce d'identité du propriétaire");
    private static final Piece LAND_TITLE = new Piece("LAND_TITLE", "Titre foncier");
    private static final Piece SYNDIC = new Piece("SYNDIC_CERTIFICATE", "Attestation du syndic");
    private static final Piece MANDATE = new Piece(SIGNED_MANDATE, "Mandat signé");
    private static final Piece ID_CARD = new Piece("ID_CARD", "Pièce d'identité (CIN)");

    private static final Map<String, List<Piece>> MODEL =
            Map.of(
                    "CRM_LEAD_BUY",
                    List.of(
                            ID_CARD,
                            new Piece("BANK_AGREEMENT", "Accord de principe de la banque"),
                            new Piece("DOWN_PAYMENT_PROOF", "Justificatif d'apport")),
                    "CRM_LEAD_RENT",
                    List.of(
                            ID_CARD,
                            new Piece("WORK_CONTRACT", "Contrat de travail"),
                            new Piece("PAYSLIPS", "Trois derniers bulletins de paie"),
                            new Piece("SALARY_CERTIFICATE", "Attestation de salaire")),
                    "CRM_MANDATE_SALE",
                    List.of(
                            LAND_TITLE,
                            new Piece("CADASTRAL_PLAN", "Plan cadastral"),
                            SYNDIC,
                            OWNER_ID,
                            MANDATE),
                    "CRM_MANDATE_RENT",
                    List.of(LAND_TITLE, SYNDIC, OWNER_ID, MANDATE));

    /** Types de dossier qui ont des pièces attendues, dans l'ordre où l'écran les présente. */
    public static final List<String> CASE_TYPES =
            List.of("CRM_LEAD_BUY", "CRM_LEAD_RENT", "CRM_MANDATE_SALE", "CRM_MANDATE_RENT");

    private PieceCatalog() {}

    /** Pièces du modèle système pour un type ; liste vide pour un type sans pièce attendue. */
    public static List<Piece> model(String caseType) {
        return MODEL.getOrDefault(caseType, List.of());
    }

    public static boolean hasPieces(String caseType) {
        return MODEL.containsKey(caseType);
    }
}
