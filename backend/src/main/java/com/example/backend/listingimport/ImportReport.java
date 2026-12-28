package com.example.backend.listingimport;

import com.example.backend.listingimport.ListingImportResult.RowMessage;
import java.util.List;

/**
 * Simulation ou bilan d'un import (SF-31, EX-QDD-001 et 005) : quatre compteurs séparés et, pour
 * chaque ligne non vide du fichier, ce qu'elle devient et pourquoi. La simulation passe chaque
 * ligne par les mêmes contrôles que l'import et n'écrit rien ({@code simulation} vrai, {@code
 * importJobId} nul). {@code changed} liste les lignes dont le sort diffère de la simulation envoyée
 * avec l'import (R-QDD-04). {@code errors} et {@code warnings} gardent le détail par colonne. Pour
 * les annonces, {@code ownersCreated} et {@code ownersLinked} comptent les propriétaires créés et
 * ceux rattachés, et {@code ownerProposals} liste les propriétaires déjà connus que la simulation
 * propose : l'agent coche ceux à rattacher, Atlas ne rattache jamais seul (EX-QDD-013, EX-CRM-003).
 */
public record ImportReport(
        String kind,
        String filename,
        String sheet,
        boolean simulation,
        int totalRows,
        int created,
        int completed,
        int ignored,
        int refused,
        List<Line> lines,
        List<RowMessage> errors,
        List<RowMessage> warnings,
        List<Changed> changed,
        Integer ownersCreated,
        Integer ownersLinked,
        List<OwnerProposal> ownerProposals,
        Long importJobId) {

    /**
     * Une ligne du fichier : numéro de ligne du tableur, sort et raison. {@code match} nomme la
     * fiche déjà connue à laquelle elle correspond, pour que l'agent décide de cette ligne (SF-03,
     * EX-CRM-041) ; {@code cells} garde les cellules d'une ligne refusée, à corriger dans l'aperçu
     * ou à renvoyer dans le fichier d'erreurs (EX-CRM-044).
     */
    public record Line(
            int row, ImportOutcome outcome, String reason, String match, List<String> cells) {

        public Line(int row, ImportOutcome outcome, String reason) {
            this(row, outcome, reason, null, null);
        }
    }

    /** Propriétaire déjà connu trouvé pour une ligne, à rattacher seulement si l'agent le coche. */
    public record OwnerProposal(int row, Long contactId, String name) {}

    /** Ligne passée d'une case à l'autre entre la simulation et l'import. */
    public record Changed(int row, ImportOutcome expected, ImportOutcome actual) {}
}
