package com.example.backend.listingimport;

import java.util.List;

/**
 * Champs d'un lead qu'une colonne du fichier peut alimenter (SF-31, EX-QDD-002) ; les en-têtes
 * français sont reconnus, les alias ne font que proposer. Aucun champ ne porte de consentement : un
 * import n'en donne jamais (R-QDD-08).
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
    NOTES("Notes", List.of("notes", "note", "commentaire", "commentaires", "remarque", "message"));

    private final String label;
    private final List<String> aliases;

    LeadImportField(String label, List<String> aliases) {
        this.label = label;
        this.aliases = aliases.stream().map(ListingImportField::normalize).toList();
    }

    public String label() {
        return label;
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
