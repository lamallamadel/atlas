package com.example.backend.listingimport;

import java.util.List;

/**
 * Bilan d'un import. Les annonces sont créées en brouillon ; un propriétaire devient un dossier de
 * mandat lié à son annonce.
 */
public record ListingImportResult(
        int totalRows,
        int listingsCreated,
        int ownersCreated,
        int skippedDuplicates,
        List<RowMessage> errors,
        List<RowMessage> warnings) {

    /**
     * Message sur une ligne du fichier (numéro de ligne du tableur) ; column = libellé du champ.
     */
    public record RowMessage(int row, String column, String message) {}
}
