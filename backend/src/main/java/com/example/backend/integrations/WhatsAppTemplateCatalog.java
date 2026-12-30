package com.example.backend.integrations;

import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateSource;
import com.example.backend.whatsapptemplates.TemplateField;
import com.example.backend.whatsapptemplates.TemplateText;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Bibliothèque de modèles WhatsApp fournie par Atlas : messages automatiques, et messages que
 * l'agent envoie depuis le dossier. L'agence les relit, les adapte et les envoie à Meta.
 *
 * <p>Un modèle {@link #AUTOMATIC} part tout seul avec des valeurs calculées par son envoi : l'agence
 * retouche le texte, mais ses parties variables restent les mêmes, dans le même ordre.
 */
public final class WhatsAppTemplateCatalog {

    public static final String FOLLOW_UP = "client_follow_up";
    public static final String PROPERTY = "property_suggestion";
    public static final String VISIT_FEEDBACK = "visit_feedback";
    public static final String REMINDER = "appointment_reminder";

    public static final Set<String> AUTOMATIC =
            Set.of(
                    "lead_acknowledgement",
                    "visit_booking_confirmation",
                    "closing_condition_reminder",
                    "atlas_ia_page",
                    REMINDER);

    /**
     * @param label titre lisible, le même dans chaque langue
     * @param source texte avec ses parties nommées
     */
    public record Entry(
            String name, String label, String language, TemplateCategory category, String source) {

        public List<TemplateField> fields() {
            return TemplateText.parse(source).fields();
        }

        /** Texte numéroté, celui que Meta reçoit. */
        public String text() {
            return TemplateText.parse(source).body();
        }

        /** Brouillon prêt à enregistrer. */
        public WhatsAppTemplate draft(String publicBaseUrl) {
            TemplateText text = TemplateText.parse(source);
            WhatsAppTemplate t = new WhatsAppTemplate();
            t.setName(name);
            t.setTitle(label);
            t.setSource(TemplateSource.ATLAS);
            t.setLanguage(language);
            t.setCategory(category);
            t.setComponents(text.components(language, publicBaseUrl));
            t.setVariables(text.codes());
            return t;
        }
    }

    public static final List<Entry> ENTRIES =
            List.of(
                    new Entry(
                            "client_follow_up",
                            "Relance d'un client",
                            "fr",
                            TemplateCategory.MARKETING,
                            "Bonjour {{CLIENT_FIRST_NAME}}, vous nous aviez contactés au sujet de « "
                                    + "{{PROJECT}} ». Votre projet est-il toujours d'actualité ? Répondez à ce "
                                    + "message et {{AGENT_NAME}}, de {{AGENCY_NAME}}, reprendra contact avec vous. "
                                    + "Si vous ne souhaitez plus être contacté, dites-le-nous simplement."),
                    new Entry(
                            "client_follow_up",
                            "Relance d'un client",
                            "ar",
                            TemplateCategory.MARKETING,
                            "مرحبا {{CLIENT_FIRST_NAME}}، سبق أن تواصلتم معنا بخصوص « {{PROJECT}} ». هل "
                                    + "ما زال مشروعكم قائما؟ أجيبوا على هذه الرسالة وسيتواصل معكم {{AGENT_NAME}} "
                                    + "من {{AGENCY_NAME}}. إذا كنتم لا ترغبون في تلقي رسائلنا، يكفي أن تخبرونا "
                                    + "بذلك."),
                    new Entry(
                            "property_suggestion",
                            "Proposition d'un bien",
                            "fr",
                            TemplateCategory.MARKETING,
                            "Bonjour {{CLIENT_FIRST_NAME}}, un bien peut correspondre à votre recherche "
                                    + ": « {{PROPERTY_TITLE}} », à {{PROPERTY_CITY}}, au prix de "
                                    + "{{PROPERTY_PRICE}}. Voir l'annonce : {{PROPERTY_LINK}}\nSouhaitez-vous le "
                                    + "visiter ? Répondez à ce message. Si vous ne souhaitez plus recevoir de "
                                    + "propositions, dites-le-nous simplement."),
                    new Entry(
                            "property_suggestion",
                            "Proposition d'un bien",
                            "ar",
                            TemplateCategory.MARKETING,
                            "مرحبا {{CLIENT_FIRST_NAME}}، لدينا عقار قد يناسب بحثكم: « "
                                    + "{{PROPERTY_TITLE}} » في {{PROPERTY_CITY}} بسعر {{PROPERTY_PRICE}}. لمشاهدة "
                                    + "الإعلان: {{PROPERTY_LINK}}\nهل ترغبون في زيارته؟ أجيبوا على هذه الرسالة. "
                                    + "إذا كنتم لا ترغبون في تلقي عروضنا، يكفي أن تخبرونا بذلك."),
                    new Entry(
                            "visit_feedback",
                            "Avis après une visite",
                            "fr",
                            TemplateCategory.UTILITY,
                            "Bonjour {{CLIENT_FIRST_NAME}}, vous avez visité « {{LAST_VISIT_PROPERTY}} » "
                                    + "le {{LAST_VISIT_DATE}} avec {{AGENCY_NAME}}. Qu'en avez-vous pensé ? "
                                    + "Répondez à ce message : ce qui vous a plu, ce qui vous a gêné. Votre retour "
                                    + "nous aide à mieux cibler la suite de votre recherche."),
                    new Entry(
                            "visit_feedback",
                            "Avis après une visite",
                            "ar",
                            TemplateCategory.UTILITY,
                            "مرحبا {{CLIENT_FIRST_NAME}}، لقد زرتم « {{LAST_VISIT_PROPERTY}} » يوم "
                                    + "{{LAST_VISIT_DATE}} مع {{AGENCY_NAME}}. ما رأيكم؟ أجيبوا على هذه الرسالة "
                                    + "وأخبرونا بما أعجبكم وما لم يعجبكم. رأيكم يساعدنا على توجيه بحثكم بشكل أفضل."),
                    new Entry(
                            "client_greeting",
                            "Premier contact",
                            "fr",
                            TemplateCategory.UTILITY,
                            "Bonjour {{CLIENT_FIRST_NAME}}, je suis {{AGENT_NAME}}, de {{AGENCY_NAME}}. "
                                    + "J'ai bien reçu votre demande au sujet de « {{PROJECT}} ». Quand puis-je "
                                    + "vous appeler ? Répondez simplement à ce message."),
                    new Entry(
                            "client_greeting",
                            "Premier contact",
                            "ar",
                            TemplateCategory.UTILITY,
                            "مرحبا {{CLIENT_FIRST_NAME}}، أنا {{AGENT_NAME}} من {{AGENCY_NAME}}. توصلت "
                                    + "بطلبكم بخصوص « {{PROJECT}} ». متى يمكنني الاتصال بكم؟ أجيبوا على هذه "
                                    + "الرسالة."),
                    new Entry(
                            "appointment_confirmation",
                            "Confirmation de rendez-vous",
                            "fr",
                            TemplateCategory.UTILITY,
                            "Bonjour {{CLIENT_FIRST_NAME}}, votre rendez-vous avec {{AGENCY_NAME}} est "
                                    + "fixé le {{VISIT_DATE}} à {{VISIT_TIME}}. Lieu : {{VISIT_PLACE}}. Si vous "
                                    + "avez un empêchement, répondez à ce message."),
                    new Entry(
                            "appointment_confirmation",
                            "Confirmation de rendez-vous",
                            "ar",
                            TemplateCategory.UTILITY,
                            "مرحبا {{CLIENT_FIRST_NAME}}، تم تحديد موعدكم مع {{AGENCY_NAME}} يوم "
                                    + "{{VISIT_DATE}} على الساعة {{VISIT_TIME}}. المكان: {{VISIT_PLACE}}. إذا تعذر "
                                    + "عليكم الحضور، أجيبوا على هذه الرسالة."),
                    new Entry(
                            "case_follow_up",
                            "Suivi du dossier",
                            "fr",
                            TemplateCategory.UTILITY,
                            "Bonjour {{CLIENT_FIRST_NAME}}, je reviens vers vous au sujet de votre "
                                    + "demande pour « {{PROJECT}} ». Avez-vous des questions ou un changement à me "
                                    + "signaler ? {{AGENT_NAME}}, de {{AGENCY_NAME}}, reste à votre disposition."),
                    new Entry(
                            "case_follow_up",
                            "Suivi du dossier",
                            "ar",
                            TemplateCategory.UTILITY,
                            "مرحبا {{CLIENT_FIRST_NAME}}، أعود إليكم بخصوص طلبكم حول « {{PROJECT}} ». هل "
                                    + "لديكم أسئلة أو أي تغيير؟ {{AGENT_NAME}} من {{AGENCY_NAME}} رهن إشارتكم."),
                    new Entry(
                            "documents_request",
                            "Demande de documents",
                            "fr",
                            TemplateCategory.UTILITY,
                            "Bonjour {{CLIENT_FIRST_NAME}}, pour avancer sur votre dossier « {{PROJECT}} "
                                    + "», il nous manque des documents. Répondez à ce message : {{AGENT_NAME}}, de "
                                    + "{{AGENCY_NAME}}, vous dira lesquels envoyer."),
                    new Entry(
                            "documents_request",
                            "Demande de documents",
                            "ar",
                            TemplateCategory.UTILITY,
                            "مرحبا {{CLIENT_FIRST_NAME}}، لمتابعة ملفكم « {{PROJECT}} » تنقصنا بعض "
                                    + "الوثائق. أجيبوا على هذه الرسالة وسيخبركم {{AGENT_NAME}} من {{AGENCY_NAME}} "
                                    + "بالوثائق المطلوبة."),
                    new Entry(
                            "appointment_reminder",
                            "Rappel de rendez-vous",
                            "fr",
                            TemplateCategory.UTILITY,
                            "Bonjour {{CLIENT_FIRST_NAME}}, nous vous rappelons votre rendez-vous du "
                                    + "{{VISIT_DATE}} à {{VISIT_TIME}}. Lieu : {{VISIT_PLACE}}. {{AGENT_NAME}} "
                                    + "vous y attend. Répondez OUI pour confirmer, REPORTER ou ANNULER."),
                    new Entry(
                            "appointment_reminder",
                            "Rappel de rendez-vous",
                            "ar",
                            TemplateCategory.UTILITY,
                            "مرحبا {{CLIENT_FIRST_NAME}}، نذكركم بموعدكم يوم {{VISIT_DATE}} على الساعة "
                                    + "{{VISIT_TIME}}. المكان: {{VISIT_PLACE}}. {{AGENT_NAME}} في انتظاركم. أجيبوا "
                                    + "OUI للتأكيد أو REPORTER للتأجيل أو ANNULER للإلغاء."),
                    new Entry(
                            "lead_acknowledgement",
                            "Accusé de réception d'une demande",
                            "fr",
                            TemplateCategory.UTILITY,
                            "Bonjour {{CLIENT_FIRST_NAME}}, votre demande concernant « {{PROJECT}} » est "
                                    + "bien arrivée chez {{AGENCY_NAME}}. Un conseiller vous recontacte rapidement."),
                    new Entry(
                            "visit_booking_confirmation",
                            "Confirmation de visite réservée en ligne",
                            "fr",
                            TemplateCategory.UTILITY,
                            "Bonjour {{CLIENT_FIRST_NAME}}, votre visite de « {{PROPERTY_TITLE}} » est "
                                    + "confirmée le {{BOOKING_WHEN}} avec {{AGENCY_NAME}}. Pour l'annuler : "
                                    + "{{BOOKING_LINK}} (lien personnel)."),
                    new Entry(
                            "visit_booking_confirmation",
                            "Confirmation de visite réservée en ligne",
                            "ar",
                            TemplateCategory.UTILITY,
                            "مرحبا {{CLIENT_FIRST_NAME}}، تم تأكيد زيارتكم لـ « {{PROPERTY_TITLE}} » يوم "
                                    + "{{BOOKING_WHEN}} مع {{AGENCY_NAME}}. لإلغاء الموعد: {{BOOKING_LINK}} (رابط "
                                    + "شخصي)."),
                    new Entry(
                            "closing_condition_reminder",
                            "Rappel avant une échéance de signature",
                            "fr",
                            TemplateCategory.UTILITY,
                            "Bonjour {{CLIENT_FIRST_NAME}}, rappel : « {{CLOSING_STEP}} » est attendu "
                                    + "pour le {{CLOSING_DATE}}. Si c'est déjà fait, répondez simplement à ce "
                                    + "message. L'équipe de {{AGENCY_NAME}} vous remercie."),
                    new Entry(
                            "atlas_ia_page",
                            "Atlas IA : brief, visites et relances de l'équipe",
                            "fr",
                            TemplateCategory.UTILITY,
                            "Bonjour {{MEMBER_NAME}}, {{PAGE_TITLE}} est prêt dans Atlas IA : "
                                    + "{{PAGE_SUMMARY}}. Ouvrir : {{PAGE_LINK}} ou répondez à ce message pour le "
                                    + "recevoir ici."));

    private WhatsAppTemplateCatalog() {}

    /** Les versions d'un modèle, une par langue ; vide si Atlas ne le fournit pas. */
    public static List<Entry> versions(String name) {
        return ENTRIES.stream().filter(e -> e.name().equals(name)).toList();
    }

    public static Optional<Entry> find(String name, String language) {
        return ENTRIES.stream()
                .filter(e -> e.name().equals(name) && e.language().equals(language))
                .findFirst();
    }
}
