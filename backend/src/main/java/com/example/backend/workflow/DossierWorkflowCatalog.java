package com.example.backend.workflow;

import static com.example.backend.workflow.DossierStatusCodes.CRM_CLOSED_LOST;
import static com.example.backend.workflow.DossierStatusCodes.CRM_CLOSED_WON;
import static com.example.backend.workflow.DossierStatusCodes.CRM_NEW;
import static com.example.backend.workflow.DossierStatusCodes.CRM_QUALIFIED;
import static com.example.backend.workflow.DossierStatusCodes.CRM_QUALIFYING;
import static com.example.backend.workflow.DossierStatusCodes.CRM_VISIT_PLANNED;

import com.example.backend.workflow.DossierWorkflow.FunnelStep;
import com.example.backend.workflow.DossierWorkflow.Stage;
import com.example.backend.workflow.DossierWorkflow.State;
import com.example.backend.workflow.DossierWorkflow.Transition;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Modèles de workflow système, utilisés quand une organisation n'a pas publié le sien pour un type
 * de dossier (ADR 0004).
 *
 * <p>Phase A : tous les types de lead partagent le pipeline historique (mêmes transitions que
 * l'enum {@code DossierStatus}), exprimé en codes de nomenclature. Les exigences de clôture (raison
 * de perte ou de gain) sont déclarées via {@code requires} mais ne sont pas encore imposées :
 * l'écran Pro ne les envoie pas.
 *
 * <p>Le mandat de vente et le mandat de location ont chacun leur parcours : ils se séparent après
 * les visites (offre et compromis d'un côté, candidature et bail de l'autre).
 *
 * <p>{@code CRM_LEAD_B2B_DEMO} a son propre pipeline ({@code B2B_*}, spec {@code
 * 08_workflow_b2b_demo.md}) : raison de perte obligatoire, rendez-vous exigé pour planifier la
 * démo, réouverture et nouvelle démo réservées au manager.
 */
public final class DossierWorkflowCatalog {

    public static final Set<String> SYSTEM_CASE_TYPES =
            Set.of(
                    DossierStatusCodes.DEFAULT_CASE_TYPE,
                    "CRM_LEAD_BUY",
                    "CRM_LEAD_RENT",
                    "CRM_LEAD_B2B_DEMO",
                    "CRM_MANDATE_SALE",
                    "CRM_MANDATE_RENT");

    /** Dossiers d'agence nés d'un mandat confié par un propriétaire (cas d'usage n°1, lot B). */
    public static final Set<String> MANDATE_CASE_TYPES =
            Set.of("CRM_MANDATE_SALE", "CRM_MANDATE_RENT");

    public static final String MANDATE_PENDING = "CRM_MANDATE_PENDING";
    public static final String MANDATE_SIGNED = "CRM_MANDATE_SIGNED";
    public static final String LISTED = "CRM_LISTED";
    public static final String VISIT_DONE = "CRM_VISIT_DONE";
    public static final String OFFER_RECEIVED = "CRM_OFFER_RECEIVED";
    public static final String NEGOTIATION = "CRM_NEGOTIATION";
    public static final String COMPROMISE_SIGNED = "CRM_COMPROMISE_SIGNED";

    public static final String RENT_MANDATE = "CRM_MANDATE_RENT";

    /** Parcours du mandat de location après le lancement (SF-03, décision D17). */
    public static final String APPLICATION_RECEIVED = "CRM_APPLICATION_RECEIVED";

    public static final String APPLICATION_COMPLETE = "CRM_APPLICATION_COMPLETE";
    public static final String LANDLORD_APPROVED = "CRM_LANDLORD_APPROVED";
    public static final String LEASE_SIGNED = "CRM_LEASE_SIGNED";

    private static final List<State> MANDATE_STATES =
            List.of(
                    new State(MANDATE_PENDING, Stage.OPEN, FunnelStep.NEW, List.of()),
                    new State(MANDATE_SIGNED, Stage.OPEN, FunnelStep.QUALIFICATION, List.of()),
                    new State(LISTED, Stage.OPEN, FunnelStep.QUALIFICATION, List.of()),
                    new State(CRM_VISIT_PLANNED, Stage.OPEN, FunnelStep.VISIT, List.of()),
                    new State(
                            VISIT_DONE,
                            Stage.OPEN,
                            FunnelStep.VISIT,
                            List.of("completedAppointment")),
                    new State(OFFER_RECEIVED, Stage.OPEN, FunnelStep.OFFER, List.of()),
                    new State(NEGOTIATION, Stage.OPEN, FunnelStep.OFFER, List.of()),
                    new State(COMPROMISE_SIGNED, Stage.OPEN, FunnelStep.CLOSING, List.of()),
                    new State(CRM_CLOSED_WON, Stage.WON, FunnelStep.CLOSING, List.of()),
                    new State(CRM_CLOSED_LOST, Stage.LOST, FunnelStep.CLOSING, List.of()));

    /**
     * Spec 13 § 9, mandat de vente : mandat, commercialisation, visites, offre, compromis, issue.
     */
    private static final List<Transition> MANDATE_TRANSITIONS =
            List.of(
                    open(MANDATE_PENDING, MANDATE_SIGNED),
                    open(MANDATE_PENDING, CRM_CLOSED_LOST),
                    open(MANDATE_SIGNED, LISTED),
                    open(MANDATE_SIGNED, CRM_CLOSED_LOST),
                    open(LISTED, CRM_VISIT_PLANNED),
                    open(LISTED, OFFER_RECEIVED),
                    open(LISTED, CRM_CLOSED_LOST),
                    open(CRM_VISIT_PLANNED, VISIT_DONE),
                    open(CRM_VISIT_PLANNED, LISTED),
                    open(CRM_VISIT_PLANNED, CRM_CLOSED_LOST),
                    open(VISIT_DONE, CRM_VISIT_PLANNED),
                    open(VISIT_DONE, OFFER_RECEIVED),
                    open(VISIT_DONE, LISTED),
                    open(VISIT_DONE, CRM_CLOSED_LOST),
                    open(OFFER_RECEIVED, NEGOTIATION),
                    open(OFFER_RECEIVED, COMPROMISE_SIGNED),
                    open(OFFER_RECEIVED, LISTED),
                    open(OFFER_RECEIVED, CRM_CLOSED_LOST),
                    open(NEGOTIATION, COMPROMISE_SIGNED),
                    open(NEGOTIATION, LISTED),
                    open(NEGOTIATION, CRM_CLOSED_LOST),
                    open(COMPROMISE_SIGNED, CRM_CLOSED_WON),
                    open(COMPROMISE_SIGNED, CRM_CLOSED_LOST));

    private static final List<State> RENT_MANDATE_STATES =
            List.of(
                    new State(MANDATE_PENDING, Stage.OPEN, FunnelStep.NEW, List.of()),
                    new State(MANDATE_SIGNED, Stage.OPEN, FunnelStep.QUALIFICATION, List.of()),
                    new State(LISTED, Stage.OPEN, FunnelStep.QUALIFICATION, List.of()),
                    new State(CRM_VISIT_PLANNED, Stage.OPEN, FunnelStep.VISIT, List.of()),
                    new State(
                            VISIT_DONE,
                            Stage.OPEN,
                            FunnelStep.VISIT,
                            List.of("completedAppointment")),
                    new State(APPLICATION_RECEIVED, Stage.OPEN, FunnelStep.OFFER, List.of()),
                    new State(APPLICATION_COMPLETE, Stage.OPEN, FunnelStep.OFFER, List.of()),
                    new State(LANDLORD_APPROVED, Stage.OPEN, FunnelStep.CLOSING, List.of()),
                    new State(LEASE_SIGNED, Stage.OPEN, FunnelStep.CLOSING, List.of()),
                    new State(CRM_CLOSED_WON, Stage.WON, FunnelStep.CLOSING, List.of()),
                    new State(CRM_CLOSED_LOST, Stage.LOST, FunnelStep.CLOSING, List.of()));

    /**
     * SF-03, EX-CRM-076 : jusqu'aux visites, le mandat de vente ; ensuite candidature, dossier
     * complet, accord du bailleur, bail signé. Une candidature écartée ou un bailleur qui refuse
     * ramène le bien en commercialisation ; l'accord se donne sur un dossier complet.
     */
    private static final List<Transition> RENT_MANDATE_TRANSITIONS =
            List.of(
                    open(MANDATE_PENDING, MANDATE_SIGNED),
                    open(MANDATE_PENDING, CRM_CLOSED_LOST),
                    open(MANDATE_SIGNED, LISTED),
                    open(MANDATE_SIGNED, CRM_CLOSED_LOST),
                    open(LISTED, CRM_VISIT_PLANNED),
                    open(LISTED, APPLICATION_RECEIVED),
                    open(LISTED, CRM_CLOSED_LOST),
                    open(CRM_VISIT_PLANNED, VISIT_DONE),
                    open(CRM_VISIT_PLANNED, LISTED),
                    open(CRM_VISIT_PLANNED, CRM_CLOSED_LOST),
                    open(VISIT_DONE, CRM_VISIT_PLANNED),
                    open(VISIT_DONE, APPLICATION_RECEIVED),
                    open(VISIT_DONE, LISTED),
                    open(VISIT_DONE, CRM_CLOSED_LOST),
                    open(APPLICATION_RECEIVED, APPLICATION_COMPLETE),
                    open(APPLICATION_RECEIVED, LISTED),
                    open(APPLICATION_RECEIVED, CRM_CLOSED_LOST),
                    open(APPLICATION_COMPLETE, LANDLORD_APPROVED),
                    open(APPLICATION_COMPLETE, LISTED),
                    open(APPLICATION_COMPLETE, CRM_CLOSED_LOST),
                    open(LANDLORD_APPROVED, LEASE_SIGNED),
                    open(LANDLORD_APPROVED, LISTED),
                    open(LANDLORD_APPROVED, CRM_CLOSED_LOST),
                    open(LEASE_SIGNED, CRM_CLOSED_WON),
                    open(LEASE_SIGNED, CRM_CLOSED_LOST));

    /**
     * Étapes que le mandat de location suivait avant son propre parcours. Elles ne sont plus
     * proposées, mais restent lisibles : l'historique des dossiers les porte, et une agence qui a
     * publié son workflow avec elles le garde (EX-CRM-079).
     */
    private static final List<State> RENT_MANDATE_RETIRED =
            List.of(
                    new State(OFFER_RECEIVED, Stage.OPEN, FunnelStep.OFFER, List.of()),
                    new State(NEGOTIATION, Stage.OPEN, FunnelStep.OFFER, List.of()),
                    new State(COMPROMISE_SIGNED, Stage.OPEN, FunnelStep.CLOSING, List.of()));

    /**
     * Étape qui remplace une étape retirée (EX-CRM-078). Une négociation redevient une candidature
     * reçue, un compromis un accord du bailleur : la reprise n'affirme ni dossier complet ni bail
     * signé, que personne n'a constatés.
     */
    private static final Map<String, String> RENT_MANDATE_SUCCESSORS =
            Map.of(
                    OFFER_RECEIVED, APPLICATION_RECEIVED,
                    NEGOTIATION, APPLICATION_RECEIVED,
                    COMPROMISE_SIGNED, LANDLORD_APPROVED);

    private static final List<State> LEAD_STATES =
            List.of(
                    new State(CRM_NEW, Stage.OPEN, FunnelStep.NEW, List.of()),
                    new State(CRM_QUALIFYING, Stage.OPEN, FunnelStep.QUALIFICATION, List.of()),
                    new State(CRM_QUALIFIED, Stage.OPEN, FunnelStep.QUALIFICATION, List.of()),
                    new State(CRM_VISIT_PLANNED, Stage.OPEN, FunnelStep.VISIT, List.of()),
                    new State(CRM_CLOSED_WON, Stage.WON, FunnelStep.CLOSING, List.of()),
                    new State(CRM_CLOSED_LOST, Stage.LOST, FunnelStep.CLOSING, List.of()));

    /** Mêmes transitions que {@code DossierStatusTransitionService}. */
    private static final Map<String, List<String>> LEAD_TRANSITIONS =
            Map.of(
                    CRM_NEW,
                    List.of(CRM_QUALIFYING, CRM_QUALIFIED, CRM_VISIT_PLANNED, CRM_CLOSED_LOST),
                    CRM_QUALIFYING,
                    List.of(CRM_QUALIFIED, CRM_CLOSED_LOST),
                    CRM_QUALIFIED,
                    List.of(CRM_VISIT_PLANNED, CRM_CLOSED_LOST),
                    CRM_VISIT_PLANNED,
                    List.of(CRM_CLOSED_WON, CRM_CLOSED_LOST));

    public static final String B2B_CASE_TYPE = "CRM_LEAD_B2B_DEMO";

    public static final String B2B_NEW = "B2B_NEW";
    public static final String B2B_QUALIFIED = "B2B_QUALIFIED";
    public static final String B2B_SCHEDULED = "B2B_SCHEDULED";
    public static final String B2B_DONE = "B2B_DONE";
    public static final String B2B_WON = "B2B_WON";
    public static final String B2B_LOST = "B2B_LOST";

    /** Rôles autorisés pour les retours en arrière du pipeline B2B. */
    private static final List<String> MANAGERS = List.of("MANAGER", "ADMIN", "SUPER_ADMIN");

    private static final List<State> B2B_STATES =
            List.of(
                    new State(B2B_NEW, Stage.OPEN, FunnelStep.NEW, List.of()),
                    new State(B2B_QUALIFIED, Stage.OPEN, FunnelStep.QUALIFICATION, List.of()),
                    new State(B2B_SCHEDULED, Stage.OPEN, FunnelStep.VISIT, List.of("appointment")),
                    // Pas avant l'heure du rendez-vous (EX-DEM-013).
                    new State(
                            B2B_DONE, Stage.OPEN, FunnelStep.OFFER, List.of("startedAppointment")),
                    new State(B2B_WON, Stage.WON, FunnelStep.CLOSING, List.of()),
                    new State(B2B_LOST, Stage.LOST, FunnelStep.CLOSING, List.of("lossReason")));

    private static final List<Transition> B2B_TRANSITIONS =
            List.of(
                    open(B2B_NEW, B2B_QUALIFIED),
                    open(B2B_QUALIFIED, B2B_SCHEDULED),
                    open(B2B_SCHEDULED, B2B_DONE),
                    open(B2B_DONE, B2B_WON),
                    open(B2B_NEW, B2B_LOST),
                    open(B2B_QUALIFIED, B2B_LOST),
                    open(B2B_SCHEDULED, B2B_LOST),
                    open(B2B_DONE, B2B_LOST),
                    new Transition(B2B_QUALIFIED, B2B_NEW, List.of(), MANAGERS),
                    new Transition(B2B_DONE, B2B_SCHEDULED, List.of(), MANAGERS));

    private DossierWorkflowCatalog() {}

    private static Transition open(String from, String to) {
        return new Transition(from, to, List.of(), List.of());
    }

    /** Catégorie de référentiel des raisons de perte pour ce type de dossier. */
    public static String lossReasonCategory(String caseType) {
        return B2B_CASE_TYPE.equals(caseType) ? "B2B_LOST_REASON" : "LOSS_REASON";
    }

    /** Dossier d'acheteur ou de locataire : sa conclusion porte un bien, un prix et une date. */
    public static boolean isBuyer(String caseType) {
        String type = DossierStatusCodes.effectiveCaseType(caseType);
        return type.startsWith("CRM_LEAD") && !B2B_CASE_TYPE.equals(type);
    }

    public static boolean isMandate(String caseType) {
        return MANDATE_CASE_TYPES.contains(DossierStatusCodes.effectiveCaseType(caseType));
    }

    /** « Gagné » demande le prix final et la date : acheteur, locataire, vendeur ou bailleur. */
    public static boolean concludesWithPrice(String caseType) {
        return isBuyer(caseType) || isMandate(caseType);
    }

    /** Étape retirée du parcours standard de ce type de dossier, avec son ancienne place. */
    public static Optional<State> retiredState(String caseType, String code) {
        if (code == null || !RENT_MANDATE.equals(DossierStatusCodes.effectiveCaseType(caseType))) {
            return Optional.empty();
        }
        return RENT_MANDATE_RETIRED.stream().filter(s -> s.code().equals(code)).findFirst();
    }

    /** Étape du parcours standard qui a remplacé celle-ci ; vide si elle n'a pas été retirée. */
    public static Optional<String> successor(String caseType, String code) {
        return retiredState(caseType, code).map(s -> RENT_MANDATE_SUCCESSORS.get(s.code()));
    }

    /** Étape du parcours standard du type, ou étape qu'il a portée : un workflow peut la nommer. */
    public static boolean knows(String caseType, String code) {
        return systemWorkflow(DossierStatusCodes.effectiveCaseType(caseType))
                        .map(w -> w.hasState(code))
                        .orElse(false)
                || retiredState(caseType, code).isPresent();
    }

    public static Optional<DossierWorkflow> systemWorkflow(String caseType) {
        if (caseType == null || !SYSTEM_CASE_TYPES.contains(caseType)) {
            return Optional.empty();
        }
        if (RENT_MANDATE.equals(caseType)) {
            return Optional.of(
                    new DossierWorkflow(
                            caseType,
                            DossierWorkflow.SOURCE_SYSTEM,
                            null,
                            MANDATE_PENDING,
                            RENT_MANDATE_STATES,
                            RENT_MANDATE_TRANSITIONS));
        }
        if (MANDATE_CASE_TYPES.contains(caseType)) {
            return Optional.of(
                    new DossierWorkflow(
                            caseType,
                            DossierWorkflow.SOURCE_SYSTEM,
                            null,
                            MANDATE_PENDING,
                            MANDATE_STATES,
                            MANDATE_TRANSITIONS));
        }
        if (B2B_CASE_TYPE.equals(caseType)) {
            return Optional.of(
                    new DossierWorkflow(
                            caseType,
                            DossierWorkflow.SOURCE_SYSTEM,
                            null,
                            B2B_NEW,
                            B2B_STATES,
                            B2B_TRANSITIONS));
        }
        List<Transition> transitions =
                LEAD_TRANSITIONS.entrySet().stream()
                        .flatMap(
                                e ->
                                        e.getValue().stream()
                                                .map(
                                                        to ->
                                                                new Transition(
                                                                        e.getKey(),
                                                                        to,
                                                                        List.of(),
                                                                        List.of())))
                        .toList();
        return Optional.of(
                new DossierWorkflow(
                        caseType,
                        DossierWorkflow.SOURCE_SYSTEM,
                        null,
                        CRM_NEW,
                        LEAD_STATES,
                        transitions));
    }
}
