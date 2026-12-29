package com.example.backend.integrations.mail;

import com.example.backend.integrations.connections.IntegrationConnector;
import com.example.backend.integrations.connections.IntegrationProduct;
import java.time.Instant;
import java.util.List;

/**
 * Boîte Gmail ou Outlook d'un membre (SF-17). La connexion et les jetons sont ceux du socle (SF-15)
 * ; le connecteur lit les en-têtes de la boîte, puis le contenu des seuls e-mails qu'Atlas garde.
 * Il n'efface, ne déplace et ne marque comme lu aucun e-mail (R-MEL-03) : seulement des lectures.
 */
public interface MailConnector extends IntegrationConnector {

    /**
     * En-tête d'un e-mail, sans son contenu. {@code key} : Message-ID (sinon l'identifiant de
     * l'éditeur) ; {@code references} : Message-ID des e-mails auxquels il répond ; {@code
     * confidential} : marqué privé ou confidentiel chez l'éditeur (R-MEL-02).
     */
    record Header(
            String id,
            String threadId,
            String key,
            String from,
            List<String> to,
            List<String> cc,
            String subject,
            Instant at,
            List<String> references,
            boolean draft,
            boolean confidential,
            boolean sent) {}

    /** Pièce jointe listée sur l'e-mail ; jamais copiée sans le geste d'un membre (R-MEL-07). */
    record Attachment(String id, String name, String type, long size) {}

    /** Contenu d'un e-mail gardé : texte seul, jamais de HTML ni d'image distante. */
    record Body(String text, List<Attachment> attachments) {}

    /**
     * Un passage de lecture. {@code cursor} : où reprendre au prochain passage ; {@code done} :
     * plus rien à lire pour l'instant ; {@code estimate} : nombre d'e-mails annoncé par l'éditeur
     * pour la lecture initiale, nul s'il ne le dit pas ; {@code expired} : le curseur n'est plus
     * reconnu, la lecture doit reprendre depuis une date.
     */
    record Batch(
            List<Header> headers, String cursor, boolean done, Integer estimate, boolean expired) {

        static Batch expiredCursor() {
            return new Batch(List.of(), null, true, null, true);
        }
    }

    @Override
    default IntegrationProduct product() {
        return IntegrationProduct.MAIL;
    }

    /**
     * Lecture initiale : e-mails reçus ou envoyés depuis {@code since}, page après page ({@code
     * page} nul pour la première).
     */
    Batch initial(String accessToken, Instant since, String page, int max);

    /** Curseur des changements à partir de maintenant, pris avant la lecture initiale. */
    String liveCursor(String accessToken);

    /** Nouveaux e-mails depuis {@code cursor}. */
    Batch changes(String accessToken, String cursor, int max);

    Body body(String accessToken, String id);

    /** Recherche dans la boîte (EX-MEL-006), au plus {@code max} résultats ; rien n'est gardé. */
    List<Header> search(String accessToken, String query, int max);

    /** E-mails d'une conversation de la boîte. */
    List<Header> thread(String accessToken, String threadId);
}
