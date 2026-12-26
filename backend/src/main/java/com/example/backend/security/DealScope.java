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
                    + " dsk.id";

    private static final String CONTACT_DEALS =
            "SELECT 1 FROM dossier dsf JOIN contact_opportunity dsc ON dsc.opportunity_id ="
                    + " dsf.opportunity_id WHERE dsc.contact_id = dsk.id";

    /** Propriétaire d'un mandat, connu avant que l'affaire existe. */
    private static final String CONTACT_MANDATES =
            "SELECT 1 FROM dossier dsf WHERE dsf.contact_id = dsk.id";

    /** Personne ajoutée à un dossier, même avant sa qualification. */
    private static final String CONTACT_PARTIES =
            "SELECT 1 FROM dossier dsf JOIN partie_prenante dsp ON dsp.dossier_id = dsf.id WHERE"
                    + " dsp.contact_id = dsk.id";

    /** Contact {@code dsk} : un de ses dossiers est visible, ou il n'en a aucun. */
    private static final String CONTACT_VISIBLE =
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

    private static final String CONTACT_BY_ID =
            "EXISTS (SELECT 1 FROM contact dsk WHERE " + CONTACT_VISIBLE + " AND dsk.id = ";

    public static final String CONTACT = CONTACT_BY_ID + "{alias}.id)";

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

    private static final String BY_DOSSIER = "EXISTS (SELECT 1 FROM dossier dsf WHERE dsf.id = ";

    /**
     * Consentement : visible avec son dossier, ou avec la personne qui l'a donné. Un refus donné
     * chez un collègue doit bloquer l'envoi, même pour un agent restreint.
     */
    public static final String CONSENT =
            "("
                    + BY_DOSSIER
                    + "{alias}.dossier_id"
                    + VISIBLE
                    + ") OR "
                    + CONTACT_BY_ID
                    + "{alias}.contact_id))";

    /** Journal d'un consentement : avec son dossier ; sans dossier, avec la personne. */
    public static final String CONSENT_EVENT =
            "("
                    + BY_DOSSIER
                    + "{alias}.dossier_id"
                    + VISIBLE
                    + ") OR ({alias}.dossier_id IS NULL AND EXISTS (SELECT 1 FROM consentement dse"
                    + " WHERE dse.id = {alias}.consentement_id AND "
                    + CONTACT_BY_ID
                    + "dse.contact_id))))";

    private static final String ACCOUNT_VISIBLE =
            "(EXISTS ("
                    + BY_OPPORTUNITY
                    + " = dsa.opportunity_id"
                    + VISIBLE
                    + ") OR NOT EXISTS ("
                    + BY_OPPORTUNITY
                    + " = dsa.opportunity_id))";

    /** Contrat de gestion : porte {@code account_id}. */
    public static final String ACCOUNT_CHILD =
            "EXISTS (SELECT 1 FROM account dsa WHERE dsa.id = {alias}.account_id AND "
                    + ACCOUNT_VISIBLE
                    + ")";

    /** Demande de facture : avec son dossier ; sans dossier, avec son compte. */
    public static final String FEE_REQUEST =
            "("
                    + BY_DOSSIER
                    + "{alias}.dossier_id"
                    + VISIBLE
                    + ") OR ({alias}.dossier_id IS NULL AND EXISTS (SELECT 1 FROM account dsa WHERE"
                    + " dsa.id = {alias}.account_id AND "
                    + ACCOUNT_VISIBLE
                    + ")))";

    /** Ligne ou règlement : porte {@code request_id}. */
    public static final String FEE_CHILD =
            "("
                    + BY_DOSSIER
                    + "{alias}.dossier_id"
                    + VISIBLE
                    + ") OR ({alias}.dossier_id IS NULL AND EXISTS (SELECT 1 FROM"
                    + " fee_invoice_request dsr JOIN account dsa ON dsa.id = dsr.account_id WHERE"
                    + " dsr.id = {alias}.request_id AND "
                    + ACCOUNT_VISIBLE
                    + ")))";

    private DealScope() {}
}
