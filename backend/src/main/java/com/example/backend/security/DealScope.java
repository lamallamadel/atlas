package com.example.backend.security;

/**
 * Périmètre « mes dossiers » des personnes, clients, affaires et comptes (ADR 0015) : ils n'ont pas
 * de {@code dossier_id}, on remonte donc au dossier par le lead ou par l'opportunité. Un élément
 * est visible s'il touche au moins un dossier visible, ou aucun dossier. Mêmes conditions pour le
 * filtre Hibernate et pour le chargement par identifiant ({@link DossierScopeGuard}).
 */
public final class DealScope {

    private static final String VISIBLE =
            " AND (dsf.assigned_to = :dsUserId OR dsf.assigned_to IS NULL)";

    private static final String BY_OPPORTUNITY =
            "SELECT 1 FROM dossier dsf WHERE dsf.opportunity_id";

    private static final String BY_LEAD = "SELECT 1 FROM dossier dsf WHERE dsf.lead_id";

    public static final String LEAD =
            "(EXISTS ("
                    + BY_LEAD
                    + " = {alias}.id"
                    + VISIBLE
                    + ") OR NOT EXISTS ("
                    + BY_LEAD
                    + " = {alias}.id))";

    public static final String OPPORTUNITY =
            "(EXISTS ("
                    + BY_OPPORTUNITY
                    + " = {alias}.id"
                    + VISIBLE
                    + ") OR NOT EXISTS ("
                    + BY_OPPORTUNITY
                    + " = {alias}.id))";

    /** Compte et rôle d'un contact : portent {@code opportunity_id}. */
    public static final String OPPORTUNITY_CHILD =
            "(EXISTS ("
                    + BY_OPPORTUNITY
                    + " = {alias}.opportunity_id"
                    + VISIBLE
                    + ") OR NOT EXISTS ("
                    + BY_OPPORTUNITY
                    + " = {alias}.opportunity_id))";

    private static final String CONTACT_LEADS =
            "SELECT 1 FROM dossier dsf JOIN lead dsl ON dsl.id = dsf.lead_id WHERE dsl.contact_id ="
                    + " {alias}.id";

    private static final String CONTACT_DEALS =
            "SELECT 1 FROM dossier dsf JOIN contact_opportunity dsc ON dsc.opportunity_id ="
                    + " dsf.opportunity_id WHERE dsc.contact_id = {alias}.id";

    /** Propriétaire d'un mandat, connu avant que l'affaire existe. */
    private static final String CONTACT_MANDATES =
            "SELECT 1 FROM dossier dsf WHERE dsf.contact_id = {alias}.id";

    /** Personne ajoutée à un dossier, même avant sa qualification. */
    private static final String CONTACT_PARTIES =
            "SELECT 1 FROM dossier dsf JOIN partie_prenante dsp ON dsp.dossier_id = dsf.id WHERE"
                    + " dsp.contact_id = {alias}.id";

    public static final String CONTACT =
            "(EXISTS ("
                    + CONTACT_LEADS
                    + VISIBLE
                    + ") OR EXISTS ("
                    + CONTACT_DEALS
                    + VISIBLE
                    + ") OR EXISTS ("
                    + CONTACT_MANDATES
                    + VISIBLE
                    + ") OR EXISTS ("
                    + CONTACT_PARTIES
                    + VISIBLE
                    + ") OR (NOT EXISTS ("
                    + CONTACT_LEADS
                    + ") AND NOT EXISTS ("
                    + CONTACT_DEALS
                    + ") AND NOT EXISTS ("
                    + CONTACT_MANDATES
                    + ") AND NOT EXISTS ("
                    + CONTACT_PARTIES
                    + ")))";

    private static final String CUSTOMER_DEALS =
            "SELECT 1 FROM dossier dsf JOIN account dsa ON dsa.opportunity_id = dsf.opportunity_id"
                    + " WHERE dsa.customer_id";

    public static final String CUSTOMER =
            "(EXISTS ("
                    + CUSTOMER_DEALS
                    + " = {alias}.id"
                    + VISIBLE
                    + ") OR NOT EXISTS ("
                    + CUSTOMER_DEALS
                    + " = {alias}.id))";

    /** Contact d'un client : porte {@code customer_id}. */
    public static final String CUSTOMER_CHILD =
            "(EXISTS ("
                    + CUSTOMER_DEALS
                    + " = {alias}.customer_id"
                    + VISIBLE
                    + ") OR NOT EXISTS ("
                    + CUSTOMER_DEALS
                    + " = {alias}.customer_id))";

    /**
     * Consentement : visible avec son dossier, ou parce qu'il vient d'une personne qui a un dossier
     * visible. Un refus donné chez un collègue doit bloquer l'envoi, même pour un agent restreint.
     */
    public static final String CONSENT =
            "(EXISTS (SELECT 1 FROM dossier dsf WHERE dsf.id = {alias}.dossier_id"
                    + VISIBLE
                    + ") OR EXISTS (SELECT 1 FROM dossier dsf WHERE dsf.contact_id ="
                    + " {alias}.contact_id"
                    + VISIBLE
                    + ") OR EXISTS (SELECT 1 FROM dossier dsf JOIN lead dsl ON dsl.id = dsf.lead_id"
                    + " WHERE dsl.contact_id = {alias}.contact_id"
                    + VISIBLE
                    + ") OR EXISTS (SELECT 1 FROM dossier dsf JOIN contact_opportunity dsc ON"
                    + " dsc.opportunity_id = dsf.opportunity_id WHERE dsc.contact_id ="
                    + " {alias}.contact_id"
                    + VISIBLE
                    + "))";

    private DealScope() {}
}
