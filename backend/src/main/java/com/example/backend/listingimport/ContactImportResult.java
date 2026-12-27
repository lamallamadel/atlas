package com.example.backend.listingimport;

import java.util.List;

/** Bilan d'un import de contacts. {@code alreadyKnown} : personnes ignorées, déjà dans l'agence. */
public record ContactImportResult(
        int totalRows,
        int created,
        int alreadyKnown,
        List<ListingImportResult.RowMessage> errors,
        List<ListingImportResult.RowMessage> warnings) {}
