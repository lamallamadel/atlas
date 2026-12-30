package com.example.backend.listingimport;

import java.util.List;

/**
 * Champs d'un lead qu'une colonne du fichier peut alimenter (SF-31, EX-QDD-002) ; les en-têtes
 * français sont reconnus, les alias ne font que proposer. Aucun champ ne porte de consentement : un
 * import n'en donne jamais seul (R-QDD-08) : le responsable peut le déclarer pour tout le fichier
 * (SF-03, EX-CRM-042).
 */
public enum LeadImportField {
    NAME(
            "Nom complet",
            List.of(
                    "nom",
                    "nom complet",
                    "nom et prenom",
                    "nom prenom",
                    "name",
                    "full name",
                    "client",
                    "contact",
                    "lead")),
    FIRST_NAME("Prénom", List.of("prenom", "first name", "firstname")),
    LAST_NAME("Nom de famille", List.of("nom de famille", "last name", "lastname")),
    PHONE(
            "Téléphone",
            List.of(
                    "telephone",
                    "tel",
                    "gsm",
                    "mobile",
                    "phone",
                    "portable",
                    "numero",
                    "whatsapp")),
    EMAIL("E-mail", List.of("email", "e mail", "mail", "courriel", "adresse e mail")),
    ORIGIN(
            "Origine",
            List.of("origine", "source", "provenance", "canal", "lead source", "lead_source")),
    NOTES("Notes", List.of("notes", "note", "commentaire", "commentaires", "remarque", "message")),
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

    LeadImportField(String label, List<String> aliases) {
        this.label = label;
        this.aliases = aliases.stream().map(ListingImportField::normalize).toList();
    }

    public String label() {
        return label;
    }

    /**
     * À côté d'une colonne « Prénom », une colonne « Nom » est le nom de famille : la lire comme
     * nom complet ferait perdre le prénom.
     */
    static LeadImportField suggest(String header, List<String> headers) {
        LeadImportField f = suggest(header);
        if (f == NAME
                && ListingImportValues.isBareName(header)
                && headers.stream().anyMatch(h -> suggest(h) == FIRST_NAME)
                && headers.stream().noneMatch(h -> suggest(h) == LAST_NAME)) {
            return LAST_NAME;
        }
        return f;
    }

    static LeadImportField suggest(String header) {
        String h = ListingImportField.normalize(header);
        if (h.isEmpty()) {
            return null;
        }
        for (LeadImportField f : values()) {
            if (f.aliases.contains(h)) {
                return f;
            }
        }
        return null;
    }
}
