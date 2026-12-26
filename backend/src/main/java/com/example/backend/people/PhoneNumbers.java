package com.example.backend.people;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Écritures d'un même numéro : tel quel, avec et sans « + », et au format marocain (0…, 212…). */
public final class PhoneNumbers {

    private PhoneNumbers() {}

    public static List<String> variants(String phone) {
        if (phone == null || phone.isBlank()) {
            return List.of();
        }
        Set<String> out = new LinkedHashSet<>();
        out.add(phone.strip());
        String digits = key(phone);
        if (!digits.isEmpty()) {
            out.add("+" + digits);
            out.add(digits);
            if (digits.startsWith("212") && digits.length() == 12) {
                out.add("0" + digits.substring(3));
            }
        }
        return List.copyOf(out);
    }

    /** Chiffres seuls, au format international quand le numéro est marocain. */
    public static String key(String phone) {
        String digits = phone == null ? "" : phone.replaceAll("[^0-9]", "");
        if (digits.startsWith("00")) {
            digits = digits.substring(2);
        }
        return digits.length() == 10 && digits.startsWith("0")
                ? "212" + digits.substring(1)
                : digits;
    }
}
