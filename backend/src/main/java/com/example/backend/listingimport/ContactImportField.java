package com.example.backend.listingimport;

import java.util.List;

/**
 * Champs d'un contact qu'une colonne du fichier peut alimenter ; les alias ne font que proposer.
 */
public enum ContactImportField {
    FIRST_NAME("Prénom", List.of("prenom", "first name", "firstname")),
    LAST_NAME("Nom de famille", List.of("nom de famille", "last name", "lastname")),
    NAME(
            "Nom complet",
            List.of("nom", "nom complet", "nom et prenom", "name", "contact", "client")),
    PHONE("Téléphone", List.of("telephone", "tel", "gsm", "mobile", "phone", "portable")),
    EMAIL("E-mail", List.of("email", "e mail", "mail", "courriel")),
    ADDRESS("Adresse", List.of("adresse", "address")),
    COMPANY(
            "Société",
            List.of(
                    "societe",
                    "entreprise",
                    "company",
                    "raison sociale",
                    "organisation",
                    "employeur")),
    COMPANY_ICE("ICE de la société", List.of("ice", "ice societe", "ice de la societe"));

    private final String label;
    private final List<String> aliases;

    ContactImportField(String label, List<String> aliases) {
        this.label = label;
        this.aliases = aliases;
    }

    public String label() {
        return label;
    }

    /**
     * À côté d'une colonne « Prénom », une colonne « Nom » est le nom de famille : la lire comme
     * nom complet ferait perdre le prénom.
     */
    static ContactImportField suggest(String header, List<String> headers) {
        ContactImportField f = suggest(header);
        if (f == NAME
                && ListingImportValues.isBareName(header)
                && headers.stream().anyMatch(h -> suggest(h) == FIRST_NAME)
                && headers.stream().noneMatch(h -> suggest(h) == LAST_NAME)) {
            return LAST_NAME;
        }
        return f;
    }

    static ContactImportField suggest(String header) {
        String h = ListingImportField.normalize(header);
        for (ContactImportField f : values()) {
            if (f.aliases.contains(h)) {
                return f;
            }
        }
        return null;
    }
}
