package com.example.backend.dto;

import com.example.backend.entity.enums.AnnonceType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Conditions de location d'une annonce, lues dans {@code annonce.rules_json}. Seules ces clés ont
 * un sens pour Atlas (fiche, portail, fiche imprimable, matching) ; une valeur du mauvais type est
 * refusée. Les autres clés d'un ancien JSON sont conservées telles quelles mais jamais lues ni
 * affichées. Rien n'est supposé : une clé absente veut dire « non précisé ».
 *
 * <p>Volontairement absents : critères sur la famille, la situation ou la nationalité du locataire
 * (risque discriminatoire).
 */
public final class AnnonceConditions {

    public static final String PETS_ALLOWED = "petsAllowed";
    public static final String SMOKING_ALLOWED = "smokingAllowed";
    public static final String GUARANTOR_REQUIRED = "guarantorRequired";
    public static final String CHARGES_INCLUDED = "chargesIncluded";
    public static final String MIN_LEASE_MONTHS = "minLeaseMonths";
    public static final String DEPOSIT_MONTHS = "depositMonths";
    public static final String MONTHLY_CHARGES = "monthlyCharges";
    public static final String AVAILABLE_FROM = "availableFrom";

    static final java.util.List<String> BOOLEANS =
            java.util.List.of(PETS_ALLOWED, SMOKING_ALLOWED, GUARANTOR_REQUIRED, CHARGES_INCLUDED);

    private AnnonceConditions() {}

    /** Types d'annonce pour lesquels les conditions de location s'appliquent. */
    public static boolean appliesTo(AnnonceType type) {
        return type == AnnonceType.RENT
                || type == AnnonceType.RENTAL
                || type == AnnonceType.LEASE
                || type == AnnonceType.SEASONAL;
    }

    /**
     * Contrôle les clés connues (400 {@code CONDITIONS_INVALID} sinon) et renvoie une copie : les
     * valeurs nulles des clés connues sont retirées, les autres clés sont conservées.
     */
    public static Map<String, Object> validate(Map<String, Object> raw) {
        if (raw == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>(raw);
        for (String key : BOOLEANS) {
            if (raw.containsKey(key)) {
                Object v = raw.get(key);
                if (v == null) {
                    out.remove(key);
                } else if (!(v instanceof Boolean)) {
                    throw invalid(key, "oui ou non attendu");
                }
            }
        }
        integer(raw, out, MIN_LEASE_MONTHS, 1, 120);
        integer(raw, out, DEPOSIT_MONTHS, 0, 12);
        if (raw.containsKey(MONTHLY_CHARGES)) {
            Object v = raw.get(MONTHLY_CHARGES);
            if (v == null) {
                out.remove(MONTHLY_CHARGES);
            } else if (v instanceof Number n && n.doubleValue() >= 0 && n.doubleValue() < 1e9) {
                out.put(MONTHLY_CHARGES, v);
            } else {
                throw invalid(MONTHLY_CHARGES, "montant positif attendu");
            }
        }
        if (raw.containsKey(AVAILABLE_FROM)) {
            Object v = raw.get(AVAILABLE_FROM);
            if (v == null || (v instanceof String s && s.isBlank())) {
                out.remove(AVAILABLE_FROM);
            } else if (v instanceof String s) {
                try {
                    out.put(AVAILABLE_FROM, LocalDate.parse(s.trim()).toString());
                } catch (DateTimeParseException e) {
                    throw invalid(AVAILABLE_FROM, "date AAAA-MM-JJ attendue");
                }
            } else {
                throw invalid(AVAILABLE_FROM, "date AAAA-MM-JJ attendue");
            }
        }
        return out;
    }

    private static void integer(
            Map<String, Object> raw, Map<String, Object> out, String key, int min, int max) {
        if (!raw.containsKey(key)) {
            return;
        }
        Object v = raw.get(key);
        if (v == null) {
            out.remove(key);
            return;
        }
        if (v instanceof Number n
                && n.doubleValue() == Math.rint(n.doubleValue())
                && n.intValue() >= min
                && n.intValue() <= max) {
            out.put(key, n.intValue());
            return;
        }
        throw invalid(key, "entier entre " + min + " et " + max + " attendu");
    }

    private static ResponseStatusException invalid(String key, String why) {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "CONDITIONS_INVALID: « " + key + " » : " + why);
    }

    /**
     * Seules les conditions connues et bien formées, prêtes à afficher ; vide si rien n'est précisé
     * ou si le type d'annonce n'est pas une location.
     */
    public static Map<String, Object> displayable(AnnonceType type, Map<String, Object> rules) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!appliesTo(type) || rules == null) {
            return out;
        }
        for (String key : BOOLEANS) {
            if (rules.get(key) instanceof Boolean b) {
                out.put(key, b);
            }
        }
        for (String key : java.util.List.of(MIN_LEASE_MONTHS, DEPOSIT_MONTHS)) {
            if (rules.get(key) instanceof Number n) {
                out.put(key, n.intValue());
            }
        }
        if (rules.get(MONTHLY_CHARGES) instanceof Number n && n.doubleValue() >= 0) {
            out.put(MONTHLY_CHARGES, new BigDecimal(n.toString()));
        }
        if (rules.get(AVAILABLE_FROM) instanceof String s) {
            try {
                out.put(AVAILABLE_FROM, LocalDate.parse(s).toString());
            } catch (DateTimeParseException ignored) {
                // date illisible : non affichée
            }
        }
        return out;
    }

    /** Phrases françaises pour la fiche imprimable, dans un ordre stable. */
    public static java.util.List<String> sentences(AnnonceType type, Map<String, Object> rules) {
        Map<String, Object> c = displayable(type, rules);
        java.util.List<String> out = new java.util.ArrayList<>();
        if (c.get(PETS_ALLOWED) instanceof Boolean b) {
            out.add(b ? "Animaux acceptés" : "Animaux non acceptés");
        }
        if (c.get(SMOKING_ALLOWED) instanceof Boolean b) {
            out.add(b ? "Fumeurs acceptés" : "Non-fumeur");
        }
        if (c.get(MIN_LEASE_MONTHS) instanceof Integer n) {
            out.add("Durée minimale : " + n + " mois");
        }
        if (c.get(DEPOSIT_MONTHS) instanceof Integer n) {
            out.add(n == 0 ? "Pas de dépôt de garantie" : "Dépôt de garantie : " + n + " mois");
        }
        if (c.get(GUARANTOR_REQUIRED) instanceof Boolean b) {
            out.add(b ? "Garant exigé" : "Pas de garant exigé");
        }
        if (c.get(CHARGES_INCLUDED) instanceof Boolean b) {
            out.add(b ? "Charges comprises" : "Charges en sus");
        }
        if (c.get(MONTHLY_CHARGES) instanceof BigDecimal m) {
            out.add("Charges mensuelles : " + m.stripTrailingZeros().toPlainString());
        }
        if (c.get(AVAILABLE_FROM) instanceof String d) {
            out.add("Disponible à partir du " + d);
        }
        return out;
    }
}
