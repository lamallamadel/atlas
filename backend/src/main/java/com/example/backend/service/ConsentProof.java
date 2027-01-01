package com.example.backend.service;

import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Preuve d'un consentement (SF-31, EX-QDD-030 et 031) : le texte que la personne a lu, sa version
 * et sa langue, posés par le serveur pour chaque source. Les textes affichés aux visiteurs sont
 * ceux de l'écran, mot pour mot : un changement de formulation change la version, ici et dans
 * l'écran (portail : {@code i18n/portal-messages.ar.ts} ; lien de confirmation : rendu depuis
 * {@link #clientLink}).
 */
public final class ConsentProof {

    public static final String TEXT = "consentText";
    public static final String VERSION = "consentTextVersion";
    public static final String LANGUAGE = "consentLanguage";

    public static final String FR = "fr";
    public static final String AR = "ar";

    /** Case « être recontacté » du portail, de la vitrine et des programmes neufs. */
    public static final String PUBLIC_CONTACT_VERSION = "PUBLIC_CONTACT_V1";

    public static final String PUBLIC_CONTACT_FR =
            "J'accepte d'être recontacté(e) au sujet de ma demande, par téléphone, WhatsApp"
                    + " ou e-mail.";

    /** Traduction affichée par le portail en arabe ({@code PORTAL_AR}), mot pour mot. */
    public static final String PUBLIC_CONTACT_AR =
            "أوافق على أن يُتواصل معي بخصوص طلبي عبر الهاتف أو واتساب أو البريد الإلكتروني.";

    /**
     * Case « être recontacté » de l'assistant du portail (SF-33, EX-AGT-042) : elle nomme
     * l'annonceur. Une agence par son nom ; un particulier sans son nom.
     */
    public static final String ASSISTANT_CONTACT_VERSION = "ASSISTANT_CONTACT_V1";

    private static final String ADVERTISER = "{annonceur}";

    public static final String ASSISTANT_CONTACT_FR =
            "J’accepte d’être recontacté(e) par {annonceur} au sujet de ma demande, par"
                    + " téléphone, WhatsApp ou e-mail.";

    /** Traduction affichée par la fenêtre en arabe ({@code PORTAL_AR}), mot pour mot. */
    public static final String ASSISTANT_CONTACT_AR =
            "أوافق على أن يتواصل معي {annonceur} بخصوص طلبي، عبر الهاتف أو واتساب أو البريد"
                    + " الإلكتروني.";

    public static final String PRIVATE_SELLER_FR = "le particulier qui publie cette annonce";
    public static final String PRIVATE_SELLER_AR = "الشخص الذي نشر هذا الإعلان";

    /** Agence sans fiche publique sur le portail : la fenêtre n'a pas de nom à montrer. */
    public static final String UNNAMED_AGENCY_FR = "l’agence qui publie cette annonce";

    public static final String UNNAMED_AGENCY_AR = "الوكالة التي نشرت هذا الإعلان";

    /** Le texte qu'une case a montré, et sa version : ce que la preuve garde. */
    public record Shown(String text, String version) {}

    /** Page publique du lien de confirmation (double opt-in). */
    public static final String CLIENT_LINK_VERSION = "CLIENT_LINK_V1";

    /** Interrupteurs de l'espace client. */
    public static final String CLIENT_SPACE_VERSION = "CLIENT_SPACE_V1";

    /** Accord noté par un membre de l'agence : le texte décrit ce que l'agent a déclaré. */
    public static final String AGENT_NOTE_VERSION = "AGENT_NOTE_V1";

    /** Texte fourni par l'appelant de l'API publique, sans version déclarée. */
    public static final String API_VERSION = "API";

    /**
     * Clés de la preuve qu'aucune modification d'un consentement ne peut réécrire (R-QDD-09) : un
     * nouvel accord, un refus ou un retrait s'ajoute à l'historique.
     */
    public static final Set<String> FROZEN_KEYS =
            Set.of(
                    TEXT,
                    VERSION,
                    LANGUAGE,
                    "source",
                    "ipAddress",
                    "userAgent",
                    "optInTimestamp",
                    "doubleOptInConfirmed",
                    "grantedAt",
                    "recordedBy",
                    "recordedAt",
                    "recordedByName");

    private ConsentProof() {}

    /** « ar » pour l'arabe, « fr » sinon (langue affichée par le portail). */
    public static String language(String raw) {
        return raw != null && raw.strip().toLowerCase(Locale.ROOT).startsWith(AR) ? AR : FR;
    }

    public static String publicContact(String language) {
        return AR.equals(language) ? PUBLIC_CONTACT_AR : PUBLIC_CONTACT_FR;
    }

    /**
     * Case de l'assistant du portail, telle que la fenêtre l'affiche pour cette annonce.
     *
     * @param agencyName nom public de l'agence ; ignoré pour un particulier
     * @param privateSeller annonce publiée par un particulier
     */
    public static String assistantContact(
            String language, String agencyName, boolean privateSeller) {
        boolean arabic = AR.equals(language);
        String who;
        if (privateSeller) {
            who = arabic ? PRIVATE_SELLER_AR : PRIVATE_SELLER_FR;
        } else if (agencyName == null || agencyName.isBlank()) {
            who = arabic ? UNNAMED_AGENCY_AR : UNNAMED_AGENCY_FR;
        } else {
            who = agencyName.strip();
        }
        return (arabic ? ASSISTANT_CONTACT_AR : ASSISTANT_CONTACT_FR).replace(ADVERTISER, who);
    }

    public static void put(Map<String, Object> meta, String text, String version, String lang) {
        meta.put(TEXT, text);
        meta.put(VERSION, version);
        meta.put(LANGUAGE, lang);
    }

    /**
     * Ce que la page du lien de confirmation affiche, ligne par ligne : la demande, puis les trois
     * précisions. La page montre ce texte tel quel et la réponse l'enregistre.
     */
    public static String clientLink(ConsentementChannel channel, ConsentementType type) {
        return "Votre conseiller immobilier souhaite "
                + purpose(type)
                + " "
                + via(channel)
                + ". Êtes-vous d'accord ?\n"
                + "Vous pouvez retirer votre accord à tout moment, en le disant à votre conseiller"
                + " ou en répondant « STOP ».\n"
                + "Votre réponse est enregistrée avec sa date et l'adresse de connexion, pour en"
                + " garder la preuve.\n"
                + "Vos données sont traitées conformément à la loi 09-08 sur la protection des"
                + " données personnelles.";
    }

    /** Libellé et explication de l'interrupteur de l'espace client, puis le canal. */
    public static String clientSpace(ConsentementChannel channel, ConsentementType type) {
        String use =
                type == ConsentementType.MARKETING
                        ? "Nouveaux biens et offres : des biens qui correspondent à votre"
                                + " recherche."
                        : "Suivi de mon dossier : rendez-vous, réponses de votre conseiller,"
                                + " documents.";
        String v = via(channel);
        return use + " " + Character.toUpperCase(v.charAt(0)) + v.substring(1) + ".";
    }

    public static final String IMPORT_DECLARATION_V1 = "IMPORT_DECLARATION_V1";

    /**
     * Déclaration du responsable pour tout un fichier importé (SF-03, EX-CRM-042) : l'accord a été
     * recueilli ailleurs, il dit où.
     */
    public static String importDeclaration(
            String filename, String origin, ConsentementType type, ConsentementChannel channel) {
        String use =
                type == ConsentementType.MARKETING
                        ? "recevoir des propositions de biens"
                        : "être contactées au sujet de leur demande";
        return "Déclaration de l'agence à l'import du fichier « "
                + filename
                + " » : les personnes de ce fichier ont donné leur accord pour "
                + use
                + " "
                + via(channel)
                + ". Origine de l'accord : "
                + origin
                + ".";
    }

    /** Ce que l'agent a déclaré en notant l'accord. */
    public static String agentNote(
            ConsentementChannel channel,
            ConsentementType type,
            ConsentementStatus status,
            Object method) {
        String answer =
                switch (status == null ? ConsentementStatus.GRANTED : status) {
                    case GRANTED -> "a donné son accord";
                    case DENIED -> "a refusé";
                    case REVOKED -> "a retiré son accord";
                    case EXPIRED -> "a un accord expiré";
                    case PENDING -> "n'a pas encore répondu";
                };
        String how =
                switch (method == null ? "" : String.valueOf(method)) {
                    case "PHONE_CALL" -> " au téléphone";
                    case "IN_PERSON" -> " en agence ou en visite";
                    case "WRITTEN" -> " par écrit (document signé)";
                    case "MESSAGE" -> " par message";
                    default -> "";
                };
        String use =
                type == ConsentementType.MARKETING
                        ? "recevoir des propositions de biens"
                        : "être contacté au sujet de son dossier";
        return "Déclaration de l'agent : le client "
                + answer
                + how
                + " pour "
                + use
                + " "
                + via(channel)
                + ".";
    }

    private static String purpose(ConsentementType type) {
        return type == ConsentementType.MARKETING
                ? "vous envoyer des propositions de biens immobiliers qui correspondent à votre"
                        + " recherche"
                : "vous écrire au sujet de votre dossier (réponses, visites, documents)";
    }

    private static String via(ConsentementChannel channel) {
        if (channel == null) {
            return "par téléphone";
        }
        return switch (channel) {
            case WHATSAPP -> "par WhatsApp";
            case SMS -> "par SMS";
            case EMAIL -> "par e-mail";
            case PHONE -> "par téléphone";
            case POSTAL_MAIL -> "par courrier";
            case IN_PERSON -> "en personne";
        };
    }
}
