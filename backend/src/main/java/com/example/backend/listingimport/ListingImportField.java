package com.example.backend.listingimport;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Champs qu'une colonne du fichier peut alimenter. Les alias servent seulement à proposer une
 * correspondance au premier affichage : l'agence la vérifie et la corrige avant l'import.
 */
public enum ListingImportField {
    TITLE("Titre", List.of("titre", "title", "intitule", "libelle", "nom du bien", "annonce")),
    TYPE(
            "Transaction (vente ou location)",
            List.of(
                    "transaction",
                    "type de transaction",
                    "type transaction",
                    "vente location",
                    "offre")),
    CATEGORY(
            "Type de bien",
            List.of(
                    "type de bien",
                    "type bien",
                    "categorie",
                    "category",
                    "nature",
                    "bien",
                    "type")),
    CITY("Ville", List.of("ville", "city", "localite", "commune")),
    ADDRESS("Adresse", List.of("adresse", "address", "quartier", "secteur", "emplacement")),
    SURFACE(
            "Surface (m²)",
            List.of("surface", "superficie", "m2", "surface m2", "surface habitable")),
    PRICE("Prix", List.of("prix", "price", "montant", "loyer", "prix de vente", "prix demande")),
    CURRENCY("Devise", List.of("devise", "currency", "monnaie")),
    DESCRIPTION(
            "Description",
            List.of("description", "descriptif", "details", "commentaire", "remarques")),
    OWNER_NAME(
            "Nom du propriétaire",
            List.of(
                    "proprietaire",
                    "nom proprietaire",
                    "nom du proprietaire",
                    "owner",
                    "vendeur",
                    "bailleur")),
    OWNER_PHONE(
            "Téléphone du propriétaire",
            List.of(
                    "telephone proprietaire",
                    "tel proprietaire",
                    "telephone du proprietaire",
                    "gsm proprietaire",
                    "telephone",
                    "tel",
                    "gsm",
                    "mobile",
                    "phone")),
    OWNER_EMAIL(
            "E-mail du propriétaire",
            List.of(
                    "email proprietaire",
                    "e mail proprietaire",
                    "mail proprietaire",
                    "email",
                    "e mail",
                    "mail"));

    private final String label;
    private final List<String> aliases;

    ListingImportField(String label, List<String> aliases) {
        this.label = label;
        this.aliases = aliases;
    }

    public String label() {
        return label;
    }

    /**
     * Champ proposé pour un en-tête : alias exact d'abord, puis en-tête qui commence par un alias.
     */
    public static ListingImportField suggest(String header) {
        String h = normalize(header);
        if (h.isEmpty()) {
            return null;
        }
        for (ListingImportField f : values()) {
            if (f.aliases.contains(h)) {
                return f;
            }
        }
        for (ListingImportField f : values()) {
            for (String alias : f.aliases) {
                if (alias.length() >= 4 && h.startsWith(alias + " ")) {
                    return f;
                }
            }
        }
        return null;
    }

    /**
     * Minuscules, sans accents ni ponctuation, espaces simples : « Tél. propriétaire » → « tel
     * proprietaire ».
     */
    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String s =
                Normalizer.normalize(value, Normalizer.Form.NFD)
                        .replaceAll("\\p{M}", "")
                        .toLowerCase(Locale.ROOT)
                        .replace("²", "2")
                        .replaceAll("[^a-z0-9]+", " ")
                        .strip();
        return s;
    }
}
