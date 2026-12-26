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

    private DossierIdentity() {}

    /** Expression pour une requête native où le dossier porte cet alias. */
    public static String of(String expression, String alias) {
        return expression.replaceAll("(?<![.\\w])(lead_id|contact_id|case_type)\\b", alias + ".$1");
    }
}
