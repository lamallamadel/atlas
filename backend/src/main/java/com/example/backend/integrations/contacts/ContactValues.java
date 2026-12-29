package com.example.backend.integrations.contacts;

import com.example.backend.owner.PhoneNumbers;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Ce qu'Atlas retient d'un contact du carnet : un nom, un téléphone, un e-mail. */
public final class ContactValues {

    private static final String EMAIL = "[^@\\s]+@[^@\\s]+\\.\\w+";

    private ContactValues() {}

    /** Premier numéro lisible, au format international (R-QDD-01) ; à défaut le premier. */
    public static String phone(ContactsConnector.Person p) {
        String first = null;
        for (String v : p.phones()) {
            if (v == null || v.isBlank() || v.length() > 50) continue;
            if (PhoneNumbers.isReadable(v)) return PhoneNumbers.canonical(v);
            if (first == null) first = v.strip();
        }
        return first == null ? null : PhoneNumbers.canonical(first);
    }

    /** Premier e-mail bien formé, en minuscules. */
    public static String email(ContactsConnector.Person p) {
        for (String v : p.emails()) {
            if (v != null && v.strip().matches(EMAIL) && v.strip().length() <= 255) {
                return v.strip().toLowerCase(Locale.ROOT);
            }
        }
        return null;
    }

    /** Nom affiché ; à défaut prénom et nom, puis l'e-mail ou le téléphone. */
    public static String name(ContactsConnector.Person p) {
        String n = p.name();
        if (n == null || n.isBlank()) {
            n =
                    Stream.of(p.firstName(), p.lastName())
                            .filter(v -> v != null && !v.isBlank())
                            .collect(Collectors.joining(" "));
        }
        if (n.isBlank()) {
            String e = email(p);
            n = e != null ? e : phone(p) != null ? phone(p) : "";
        }
        return cut(n.strip(), 255);
    }

    public static boolean hasDetails(ContactsConnector.Person p) {
        return phone(p) != null || email(p) != null;
    }

    public static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
