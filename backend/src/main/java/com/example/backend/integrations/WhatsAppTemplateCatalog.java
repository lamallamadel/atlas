package com.example.backend.integrations;

import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.TemplateCategory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Modèles WhatsApp dont Atlas se sert dans ses messages automatiques. Le nombre et l'ordre des
 * variables sont ceux des envois : Meta refuse un message qui en a une de plus ou de moins. Un
 * texte ne commence ni ne finit par une variable (Meta le refuse aussi).
 */
public final class WhatsAppTemplateCatalog {

    /** Remplacé par l'adresse d'Atlas dans les exemples montrés à Meta. */
    private static final String BASE = "{atlas}";

    public record Entry(
            String name, String label, String language, String text, List<String> examples) {

        /** Brouillon prêt à enregistrer. */
        public WhatsAppTemplate draft(String publicBaseUrl) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("type", "BODY");
            body.put("text", text);
            body.put(
                    "example",
                    Map.of(
                            "body_text",
                            List.of(
                                    examples.stream()
                                            .map(e -> e.replace(BASE, publicBaseUrl))
                                            .toList())));
            WhatsAppTemplate t = new WhatsAppTemplate();
            t.setName(name);
            t.setLanguage(language);
            t.setCategory(TemplateCategory.UTILITY);
            t.setDescription(label);
            t.setComponents(new ArrayList<>(List.of(body)));
            return t;
        }
    }

    public static final List<Entry> ENTRIES =
            List.of(
                    new Entry(
                            "lead_acknowledgement",
                            "Accusé de réception d'un contact",
                            "fr",
                            "Bonjour {{1}}, votre demande concernant « {{2}} » est bien arrivée"
                                    + " chez {{3}}. Un conseiller vous recontacte rapidement.",
                            List.of("Yasmine", "Appartement 3 pièces à Tanger", "Agence du Détroit")),
                    new Entry(
                            "visit_booking_confirmation",
                            "Confirmation de visite réservée",
                            "fr",
                            "Bonjour {{1}}, votre visite de « {{2}} » est confirmée le {{3}} avec"
                                    + " {{4}}. Pour l'annuler : {{5}} (lien personnel).",
                            List.of(
                                    "Yasmine",
                                    "Appartement 3 pièces à Tanger",
                                    "lundi 11 janvier à 10h00",
                                    "Agence du Détroit",
                                    BASE + "/visite/exemple")),
                    new Entry(
                            "visit_booking_confirmation",
                            "Confirmation de visite réservée (arabe)",
                            "ar",
                            "مرحبا {{1}}، تم تأكيد زيارتكم لـ « {{2}} » يوم {{3}} مع {{4}}. لإلغاء"
                                    + " الموعد: {{5}} (رابط شخصي).",
                            List.of(
                                    "ياسمين",
                                    "شقة من ثلاث غرف في طنجة",
                                    "الاثنين 11 يناير، 10:00",
                                    "Agence du Détroit",
                                    BASE + "/visite/exemple")),
                    new Entry(
                            "closing_condition_reminder",
                            "Rappel avant une échéance de signature",
                            "fr",
                            "Bonjour {{1}}, rappel : « {{2}} » est attendu pour le {{3}}. Si c'est"
                                    + " déjà fait, répondez simplement à ce message. L'équipe de"
                                    + " {{4}} vous remercie.",
                            List.of(
                                    "Karim",
                                    "Obtention du prêt immobilier",
                                    "9 décembre 2026",
                                    "Agence du Détroit")),
                    new Entry(
                            "atlas_ia_page",
                            "Atlas IA : brief, visites et relances par WhatsApp",
                            "fr",
                            "Bonjour {{1}}, {{2}} est prêt dans Atlas IA : {{3}}. Ouvrir : {{4}} ou"
                                    + " répondez à ce message pour le recevoir ici.",
                            List.of(
                                    "Nadia",
                                    "votre brief du matin",
                                    "3 relances et 2 visites aujourd'hui",
                                    BASE + "/pro/assistant")));

    private WhatsAppTemplateCatalog() {}

    /** Les versions d'un modèle, une par langue ; vide si Atlas ne s'en sert pas. */
    public static List<Entry> versions(String name) {
        return ENTRIES.stream().filter(e -> e.name().equals(name)).toList();
    }
}
