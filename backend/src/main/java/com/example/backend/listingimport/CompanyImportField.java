package com.example.backend.listingimport;

import java.util.List;

/** Champs d'une société qu'une colonne du fichier peut alimenter (SF-03, EX-CRM-040). */
public enum CompanyImportField {
    NAME(
            "Nom de la société",
            List.of(
                    "nom",
                    "societe",
                    "entreprise",
                    "raison sociale",
                    "company",
                    "nom de la societe")),
    ICE("ICE", List.of("ice", "identifiant commun de l entreprise")),
    RC_NUMBER("Registre de commerce", List.of("rc", "registre de commerce", "n rc", "numero rc"));

    private final String label;
    private final List<String> aliases;

    CompanyImportField(String label, List<String> aliases) {
        this.label = label;
        this.aliases = aliases.stream().map(ListingImportField::normalize).toList();
    }

    public String label() {
        return label;
    }

    static CompanyImportField suggest(String header) {
        String h = ListingImportField.normalize(header);
        for (CompanyImportField f : values()) {
            if (f.aliases.contains(h)) {
                return f;
            }
        }
        return null;
    }
}
