package com.example.backend.visits;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Textes envoyés au visiteur et à l'agent, en français ou en arabe. */
final class VisitMessages {

    private static final DateTimeFormatter FR =
            DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH'h'mm", Locale.FRENCH);
    private static final DateTimeFormatter AR =
            DateTimeFormatter.ofPattern("EEEE d MMMM، HH:mm", Locale.forLanguageTag("ar-MA"));

    private VisitMessages() {}

    static String dateFr(LocalDateTime t) {
        return t.format(FR);
    }

    static String date(LocalDateTime t, String lang) {
        return "ar".equals(lang) ? t.format(AR) : t.format(FR);
    }

    static String firstName(String name) {
        if (name == null || name.isBlank()) {
            return "Madame, Monsieur";
        }
        return name.trim().split("\\s+")[0];
    }

    static String confirmation(
            String lang,
            String firstName,
            String title,
            String when,
            String place,
            String agency,
            String link) {
        if ("ar".equals(lang)) {
            return "مرحبا "
                    + firstName
                    + "، تم تأكيد زيارتكم لـ « "
                    + title
                    + " » يوم "
                    + when
                    + " ("
                    + place
                    + ") مع "
                    + agency
                    + ". لإلغاء الموعد: "
                    + link;
        }
        return "Bonjour "
                + firstName
                + ", votre visite de « "
                + title
                + " » est confirmée le "
                + when
                + " ("
                + place
                + ") avec "
                + agency
                + ". Pour l'annuler : "
                + link;
    }

    static String subject(String lang) {
        return "ar".equals(lang) ? "تأكيد موعد الزيارة" : "Votre visite est confirmée";
    }
}
