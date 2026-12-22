package com.example.backend.accounting.connector;

/**
 * Où et comment joindre le logiciel comptable d'une agence. La clé d'API n'est jamais écrite dans
 * un journal ni renvoyée : {@link #toString()} la masque.
 *
 * @param baseUrl adresse du logiciel, sans barre finale
 * @param database base à utiliser (Odoo), vide si le serveur n'en a qu'une
 * @param login identifiant de l'utilisateur technique, exigé par JSON-RPC (Odoo 17 et 18)
 * @param apiKey clé d'API de l'utilisateur technique
 * @param transport transport connu (relecture), ou {@code null} pour le détecter
 * @param remoteUserId identifiant de l'utilisateur dans le logiciel, connu après la connexion
 * @param serverVersion version du logiciel, connue après la connexion (noms de champs)
 */
public record AccountingEndpoint(
        String baseUrl,
        String database,
        String login,
        String apiKey,
        Transport transport,
        Long remoteUserId,
        String serverVersion) {

    /** Manière de parler au logiciel. */
    public enum Transport {
        /** Odoo 19 et plus : {@code POST /json/2/<modèle>/<méthode>}. */
        ODOO_JSON2,
        /** Odoo 17 et 18 : {@code POST /jsonrpc}, {@code execute_kw}. */
        ODOO_JSONRPC
    }

    public AccountingEndpoint withTransport(Transport t, Long uid, String version) {
        return new AccountingEndpoint(baseUrl, database, login, apiKey, t, uid, version);
    }

    @Override
    public String toString() {
        return "AccountingEndpoint[" + baseUrl + ", " + database + ", " + transport + "]";
    }
}
