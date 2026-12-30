package com.example.backend.whatsapptemplates;

/**
 * Partie variable d'un modèle WhatsApp, choisie dans une liste quand l'agence écrit le texte et
 * remplie par Atlas à l'envoi. Dans le texte écrit, elle apparaît sous la forme {@code
 * {{CLIENT_FIRST_NAME}}} ; Meta, lui, reçoit {@code {{1}}}, {@code {{2}}}…
 *
 * <p>Les valeurs {@code offered = false} ne servent qu'aux messages automatiques : aucun dossier ne
 * permet de les remplir à la main.
 */
public enum TemplateField {
    CLIENT_FIRST_NAME("Prénom du client", "Yasmine", "ياسمين", true),
    CLIENT_NAME("Nom complet du client", "Yasmine Alaoui", "ياسمين العلوي", true),
    PROJECT("Bien ou projet du client", "Appartement 3 pièces à Tanger", "شقة من ثلاث غرف في طنجة", true),
    PROPERTY_TITLE("Titre du bien", "Appartement 3 pièces avec terrasse", "شقة من ثلاث غرف مع شرفة", true),
    PROPERTY_CITY("Ville du bien", "Tanger", "طنجة", true),
    PROPERTY_PRICE("Prix du bien", "1 250 000 MAD", "1 250 000 درهم", true),
    PROPERTY_LINK("Lien de l'annonce", "{atlas}/annonces/1", "{atlas}/annonces/1", true),
    VISIT_DATE("Date du prochain rendez-vous", "lundi 11 janvier", "الاثنين 11 يناير", true),
    VISIT_TIME("Heure du prochain rendez-vous", "10:00", "10:00", true),
    VISIT_PLACE("Lieu du prochain rendez-vous", "12 rue de la Plage, Tanger", "12 زنقة الشاطئ، طنجة", true),
    LAST_VISIT_PROPERTY("Bien de la dernière visite", "Appartement 3 pièces à Tanger", "شقة من ثلاث غرف في طنجة", true),
    LAST_VISIT_DATE("Date de la dernière visite", "lundi 11 janvier", "الاثنين 11 يناير", true),
    AGENT_NAME("Nom de l'agent", "Karim", "كريم", true),
    AGENCY_NAME("Nom de l'agence", "Agence du Détroit", "Agence du Détroit", true),
    AGENCY_PHONE("Téléphone de l'agence", "+212 5 39 00 00 00", "+212 5 39 00 00 00", true),

    BOOKING_WHEN("Date et heure de la visite réservée", "lundi 11 janvier à 10h00", "الاثنين 11 يناير، 10:00", false),
    BOOKING_LINK("Lien d'annulation de la visite", "{atlas}/visite/exemple", "{atlas}/visite/exemple", false),
    CLOSING_STEP("Étape attendue avant la signature", "Obtention du prêt immobilier", "الحصول على القرض العقاري", false),
    CLOSING_DATE("Échéance de cette étape", "9 décembre 2026", "9 دجنبر 2026", false),
    MEMBER_NAME("Prénom du membre", "Nadia", "نادية", false),
    PAGE_TITLE("Page préparée par Atlas IA", "votre brief du matin", "ملخص الصباح", false),
    PAGE_SUMMARY("Résumé de la page", "3 relances et 2 visites aujourd'hui", "3 متابعات وزيارتان اليوم", false),
    PAGE_LINK("Lien vers la page", "{atlas}/pro/assistant", "{atlas}/pro/assistant", false);

    private static final String BASE = "{atlas}";

    private final String label;
    private final String exampleFr;
    private final String exampleAr;
    private final boolean offered;

    TemplateField(String label, String exampleFr, String exampleAr, boolean offered) {
        this.label = label;
        this.exampleFr = exampleFr;
        this.exampleAr = exampleAr;
        this.offered = offered;
    }

    public String label() {
        return label;
    }

    public boolean offered() {
        return offered;
    }

    /** Exemple montré dans l'aperçu et joint à l'envoi : Meta refuse un modèle sans exemples. */
    public String example(String language, String publicBaseUrl) {
        return ("ar".equals(language) ? exampleAr : exampleFr).replace(BASE, publicBaseUrl);
    }
}
