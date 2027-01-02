package com.example.backend.agents;

import com.example.backend.entity.Annonce;
import com.example.backend.valuation.ValuationPitch;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Texte d'annonce pour un portail (SF-33, lot 8) : ce que le modèle reçoit et le contrôle de ce
 * qu'il rend. La proposition faite à l'agent et le jeu d'essai passent par ici : l'essai vérifie
 * donc ce qui sert en vrai.
 */
final class ListingCopy {

    private static final Set<String> CATEGORIES =
            Set.of(
                    "appartement",
                    "villa",
                    "maison",
                    "terrain",
                    "bureau",
                    "local commercial",
                    "riad",
                    "studio",
                    "duplex",
                    "immeuble",
                    "ferme",
                    "entrepôt");

    /** Pourquoi un texte rendu n'est pas proposé. */
    enum Rejection {
        /** Pas un titre suivi d'une description. */
        FORMAT,
        /** Un lien, une adresse électronique ou un téléphone. */
        CONTACT,
        /** Pas dans la langue demandée. */
        LANGUAGE,
        /** Un chiffre que l'annonce ne porte pas. */
        NUMBER
    }

    /** Le texte lu : une proposition, ou la raison de son refus. */
    record Checked(ListingCopyController.Proposal proposal, Rejection rejection) {}

    private ListingCopy() {}

    /** Demande au modèle : les caractéristiques de l'annonce, jamais son adresse ni un nom. */
    static Map<String, Object> body(Annonce a, String portal, String language) {
        Map<String, String> facts = new LinkedHashMap<>();
        if (a.getCategory() != null
                && CATEGORIES.contains(a.getCategory().toLowerCase(Locale.ROOT))) {
            facts.put("category", a.getCategory().toLowerCase(Locale.ROOT));
        }
        if (a.getType() != null) facts.put("transaction", a.getType().name());
        if (a.getRooms() != null) facts.put("rooms", a.getRooms().toString());
        if (a.getBedrooms() != null) facts.put("bedrooms", a.getBedrooms().toString());
        if (a.getSurface() != null) facts.put("surface", a.getSurface().toString());
        if (a.getPrice() != null) facts.put("price", a.getPrice().toPlainString());
        return Map.of("task", "listing", "portal", portal, "language", language, "facts", facts);
    }

    static Checked check(String text, Annonce a, String language) {
        String[] pair = text.split("\\R", 2);
        if (pair.length != 2 || pair[0].isBlank() || pair[0].length() > 120 || pair[1].isBlank()) {
            return new Checked(null, Rejection.FORMAT);
        }
        if (text.matches("(?is).*(https?:|www[.]|@|[<>]|[+]212).*")) {
            return new Checked(null, Rejection.CONTACT);
        }
        if ("ar".equals(language) != arabic(text)) {
            return new Checked(null, Rejection.LANGUAGE);
        }
        // Un prix ou une surface inventés partiraient sur tous les canaux de l'annonce.
        List<Double> known = new ArrayList<>();
        for (Number n : new Number[] {a.getRooms(), a.getBedrooms(), a.getSurface(), a.getPrice()})
            if (n != null) known.add(n.doubleValue());
        if (ValuationPitch.inventsNumber(pair[0], known)
                || ValuationPitch.inventsNumber(pair[1], known)) {
            return new Checked(null, Rejection.NUMBER);
        }
        return new Checked(
                new ListingCopyController.Proposal(pair[0].strip(), pair[1].strip()), null);
    }

    private static boolean arabic(String text) {
        return text.codePoints()
                .anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.ARABIC);
    }
}
