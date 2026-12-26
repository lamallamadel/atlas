package com.example.backend.deals;

/**
 * Identité d'un dossier (ADR 0015) : celle de son lead ou, pour un mandat, celle du contact de son
 * propriétaire. Un propriétaire anonyme ou confidentiel n'est jamais nommé ici.
 *
 * <p>Seule définition de cette lecture : champs calculés de {@code Dossier} (les colonnes sans
 * alias sont celles du dossier) et SQL natif, par {@link #of}.
 */
public final class DossierIdentity {

    private static final String UNNAMED = "'Bien confié à l''agence'";

    private static final String LEAD = "(CASE WHEN lead_id IS NOT NULL THEN (SELECT l.";
    private static final String FROM_LEAD =
            " FROM lead l WHERE l.id = lead_id) WHEN contact_id IS NOT NULL THEN (SELECT CASE WHEN"
                    + " c.confidential THEN ";
    private static final String FROM_CONTACT = " END FROM contact c WHERE c.id = contact_id)";

    public static final String NAME =
            LEAD
                    + "name"
                    + FROM_LEAD
                    + UNNAMED
                    + " ELSE c.display_name"
                    + FROM_CONTACT
                    + " WHEN case_type IN ('CRM_MANDATE_SALE', 'CRM_MANDATE_RENT') THEN "
                    + UNNAMED
                    + " END)";

    public static final String PHONE =
            LEAD + "phone" + FROM_LEAD + "NULL ELSE c.phone" + FROM_CONTACT + " END)";

    public static final String EMAIL =
            LEAD + "email" + FROM_LEAD + "NULL ELSE c.email" + FROM_CONTACT + " END)";

    public static final String DETAILS = "(SELECT l.details FROM lead l WHERE l.id = lead_id)";

    private static final String PARTY =
            "(CASE WHEN contact_id IS NOT NULL THEN (SELECT CASE WHEN c.confidential THEN ";
    private static final String OF_LEAD =
            " END FROM contact c WHERE c.id = contact_id) ELSE (SELECT l.";
    private static final String BY_DOSSIER =
            " FROM lead l WHERE l.id = (SELECT pd.lead_id FROM dossier pd WHERE pd.id ="
                    + " dossier_id)) END)";

    /** Personne d'une partie prenante : son contact, ou celle du dossier tant qu'il n'en a pas. */
    public static final String PARTY_NAME =
            PARTY
                    + "'Propriétaire confidentiel' ELSE c.display_name"
                    + OF_LEAD
                    + "name"
                    + BY_DOSSIER;

    public static final String PARTY_FIRST_NAME =
            PARTY + "NULL ELSE c.first_name" + OF_LEAD + "first_name" + BY_DOSSIER;
    public static final String PARTY_LAST_NAME =
            PARTY + "NULL ELSE c.last_name" + OF_LEAD + "last_name" + BY_DOSSIER;
    public static final String PARTY_PHONE =
            PARTY + "NULL ELSE c.phone" + OF_LEAD + "phone" + BY_DOSSIER;
    public static final String PARTY_EMAIL =
            PARTY + "NULL ELSE c.email" + OF_LEAD + "email" + BY_DOSSIER;
    public static final String PARTY_ADDRESS =
            PARTY + "NULL ELSE c.address" + OF_LEAD + "address" + BY_DOSSIER;

    private DossierIdentity() {}

    /** Expression pour une requête native où le dossier porte cet alias. */
    public static String of(String expression, String alias) {
        return expression.replaceAll(
                "(?<![.\\w])(lead_id|contact_id|case_type|dossier_id)\\b", alias + ".$1");
    }
}
