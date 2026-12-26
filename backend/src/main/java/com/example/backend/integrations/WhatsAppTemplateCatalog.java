package com.example.backend.integrations;

import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.TemplateCategory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Modèles WhatsApp dont Atlas se sert : messages automatiques, et messages que l'agent envoie
 * depuis le dossier quand la fenêtre de 24 h est fermée ({@code DossierWhatsAppTemplateService}).
 * Le nombre et l'ordre des variables sont ceux des envois : Meta refuse un message qui en a une de
 * plus ou de moins. Un texte ne commence ni ne finit par une variable (Meta le refuse aussi).
 */
public final class WhatsAppTemplateCatalog {

    /** Remplacé par l'adresse d'Atlas dans les exemples montrés à Meta. */
    private static final String BASE = "{atlas}";

    public static final String FOLLOW_UP = "client_follow_up";
    public static final String PROPERTY = "property_suggestion";
    public static final String VISIT_FEEDBACK = "visit_feedback";

    public record Entry(
            String name,
            String label,
            String language,
            TemplateCategory category,
            String text,
            List<String> examples) {

        /** Message lié à une demande ou à un dossier en cours (ni relance ni proposition). */
        Entry(String name, String label, String language, String text, List<String> examples) {
            this(name, label, language, TemplateCategory.UTILITY, text, examples);
        }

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
            t.setCategory(category);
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
                            List.of(
                                    "Yasmine",
                                    "Appartement 3 pièces à Tanger",
                                    "Agence du Détroit")),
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
                                    BASE + "/pro/assistant")),
                    new Entry(
                            FOLLOW_UP,
                            "Relance d'un client",
                            "fr",
                            TemplateCategory.MARKETING,
                            "Bonjour {{1}}, vous nous aviez contactés au sujet de « {{2}} ». Votre"
                                    + " projet est-il toujours d'actualité ? Répondez à ce message"
                                    + " et {{3}}, de {{4}}, reprendra contact avec vous. Si vous ne"
                                    + " souhaitez plus être contacté, dites-le-nous simplement.",
                            List.of(
                                    "Yasmine",
                                    "Appartement 3 pièces à Tanger",
                                    "Karim",
                                    "Agence du Détroit")),
                    new Entry(
                            FOLLOW_UP,
                            "Relance d'un client (arabe)",
                            "ar",
                            TemplateCategory.MARKETING,
                            "مرحبا {{1}}، سبق أن تواصلتم معنا بخصوص « {{2}} ». هل ما زال مشروعكم"
                                    + " قائما؟ أجيبوا على هذه الرسالة وسيتواصل معكم {{3}} من {{4}}."
                                    + " إذا كنتم لا ترغبون في تلقي رسائلنا، يكفي أن تخبرونا بذلك.",
                            List.of(
                                    "ياسمين",
                                    "شقة من ثلاث غرف في طنجة",
                                    "كريم",
                                    "Agence du Détroit")),
                    new Entry(
                            PROPERTY,
                            "Proposition d'un bien",
                            "fr",
                            TemplateCategory.MARKETING,
                            "Bonjour {{1}}, un bien peut correspondre à votre recherche : « {{2}}"
                                + " », à {{3}}, au prix de {{4}}. Voir l'annonce : {{5}}\n"
                                + "Souhaitez-vous le visiter ? Répondez à ce message. Si vous ne"
                                + " souhaitez plus recevoir de propositions, dites-le-nous"
                                + " simplement.",
                            List.of(
                                    "Yasmine",
                                    "Appartement 3 pièces avec terrasse",
                                    "Tanger",
                                    "1 250 000 MAD",
                                    BASE + "/annonces/1")),
                    new Entry(
                            PROPERTY,
                            "Proposition d'un bien (arabe)",
                            "ar",
                            TemplateCategory.MARKETING,
                            "مرحبا {{1}}، لدينا عقار قد يناسب بحثكم: « {{2}} » في {{3}} بسعر {{4}}."
                                    + " لمشاهدة الإعلان: {{5}}\n"
                                    + "هل ترغبون في زيارته؟ أجيبوا على هذه الرسالة. إذا كنتم لا"
                                    + " ترغبون في تلقي عروضنا، يكفي أن تخبرونا بذلك.",
                            List.of(
                                    "ياسمين",
                                    "شقة من ثلاث غرف مع شرفة",
                                    "طنجة",
                                    "1 250 000 درهم",
                                    BASE + "/annonces/1")),
                    new Entry(
                            VISIT_FEEDBACK,
                            "Avis après une visite",
                            "fr",
                            "Bonjour {{1}}, vous avez visité « {{2}} » le {{3}} avec {{4}}. Qu'en"
                                + " avez-vous pensé ? Répondez à ce message : ce qui vous a plu, ce"
                                + " qui vous a gêné. Votre retour nous aide à mieux cibler la suite"
                                + " de votre recherche.",
                            List.of(
                                    "Yasmine",
                                    "Appartement 3 pièces à Tanger",
                                    "lundi 11 janvier",
                                    "Agence du Détroit")),
                    new Entry(
                            VISIT_FEEDBACK,
                            "Avis après une visite (arabe)",
                            "ar",
                            "مرحبا {{1}}، لقد زرتم « {{2}} » يوم {{3}} مع {{4}}. ما رأيكم؟ أجيبوا"
                                    + " على هذه الرسالة وأخبرونا بما أعجبكم وما لم يعجبكم. رأيكم"
                                    + " يساعدنا على توجيه بحثكم بشكل أفضل.",
                            List.of(
                                    "ياسمين",
                                    "شقة من ثلاث غرف في طنجة",
                                    "الاثنين 11 يناير",
                                    "Agence du Détroit")));

    private WhatsAppTemplateCatalog() {}

    /** Les versions d'un modèle, une par langue ; vide si Atlas ne s'en sert pas. */
    public static List<Entry> versions(String name) {
        return ENTRIES.stream().filter(e -> e.name().equals(name)).toList();
    }
}
