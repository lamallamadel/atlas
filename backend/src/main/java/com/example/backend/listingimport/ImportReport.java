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
 * ceux déjà connus rattachés (EX-QDD-013).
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
        Long importJobId) {

    /** Une ligne du fichier : numéro de ligne du tableur, sort et raison. */
    public record Line(int row, ImportOutcome outcome, String reason) {}

    /** Ligne passée d'une case à l'autre entre la simulation et l'import. */
    public record Changed(int row, ImportOutcome expected, ImportOutcome actual) {}
}
