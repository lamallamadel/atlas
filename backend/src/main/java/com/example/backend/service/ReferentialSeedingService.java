package com.example.backend.service;

import com.example.backend.entity.ReferentialEntity;
import com.example.backend.repository.ReferentialRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReferentialSeedingService {

    /** Organisation fictive des référentiels système renvoyés par {@link #findSystemDefault}. */
    public static final String SYSTEM_ORG = "SYSTEM";

    private static final Logger log = LoggerFactory.getLogger(ReferentialSeedingService.class);

    private final ReferentialRepository referentialRepository;

    public ReferentialSeedingService(ReferentialRepository referentialRepository) {
        this.referentialRepository = referentialRepository;
    }

    @Transactional
    public void seedDefaultReferentialsForOrg(String orgId) {
        if (referentialRepository.findByCategoryOrderByDisplayOrderAsc("CASE_TYPE").stream()
                .anyMatch(r -> r.getOrgId().equals(orgId))) {
            log.info("Referentials already exist for organization: {}", orgId);
            return;
        }

        log.info("Seeding default referentials for organization: {}", orgId);

        List<ReferentialEntity> referentials = new ArrayList<>();

        referentials.addAll(createCaseTypeReferentials(orgId));
        referentials.addAll(createCaseStatusReferentials(orgId));
        referentials.addAll(createLeadSourceReferentials(orgId));
        referentials.addAll(createLossReasonReferentials(orgId));
        referentials.addAll(createWonReasonReferentials(orgId));
        referentials.addAll(createB2bLostReasonReferentials(orgId));

        referentialRepository.saveAll(referentials);

        log.info("Seeded {} referentials for organization: {}", referentials.size(), orgId);
    }

    /** Codes système actifs d'une catégorie, dans l'ordre d'affichage (non persistés). */
    public List<ReferentialEntity> systemDefaults(String category) {
        if (category == null) {
            return List.of();
        }
        return switch (category) {
            case "CASE_STATUS" -> createCaseStatusReferentials(SYSTEM_ORG);
            case "LOSS_REASON" -> createLossReasonReferentials(SYSTEM_ORG);
            case "WON_REASON" -> createWonReasonReferentials(SYSTEM_ORG);
            case "B2B_LOST_REASON" -> createB2bLostReasonReferentials(SYSTEM_ORG);
            default -> List.of();
        };
    }

    /**
     * Référentiel système par défaut pour une catégorie et un code, sans dépendre d'un semis pour
     * l'organisation (ADR 0004). L'entité renvoyée n'est pas persistée.
     */
    public Optional<ReferentialEntity> findSystemDefault(String category, String code) {
        if (category == null || code == null) {
            return Optional.empty();
        }
        List<ReferentialEntity> defaults =
                switch (category) {
                    case "CASE_TYPE" -> createCaseTypeReferentials(SYSTEM_ORG);
                    case "CASE_STATUS" -> createCaseStatusReferentials(SYSTEM_ORG);
                    case "LEAD_SOURCE" -> createLeadSourceReferentials(SYSTEM_ORG);
                    case "LOSS_REASON" -> createLossReasonReferentials(SYSTEM_ORG);
                    case "WON_REASON" -> createWonReasonReferentials(SYSTEM_ORG);
                    case "B2B_LOST_REASON" -> createB2bLostReasonReferentials(SYSTEM_ORG);
                    default -> List.of();
                };
        return defaults.stream().filter(r -> code.equals(r.getCode())).findFirst();
    }

    private List<ReferentialEntity> createCaseTypeReferentials(String orgId) {
        List<ReferentialEntity> referentials = new ArrayList<>();

        referentials.add(
                createReferential(
                        orgId,
                        "CASE_TYPE",
                        "CRM_LEAD_BUY",
                        "Prospect Achat",
                        "Lead for property purchase",
                        1,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_TYPE",
                        "CRM_LEAD_RENT",
                        "Prospect Location",
                        "Lead for property rental",
                        2,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_TYPE",
                        "CRM_OWNER_LEAD",
                        "Prospect Propriétaire",
                        "Owner lead (sell/rent)",
                        3,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_TYPE",
                        "CRM_SALE_TRANSACTION",
                        "Transaction Vente",
                        "Sale transaction",
                        4,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_TYPE",
                        "CRM_RENTAL_TRANSACTION",
                        "Transaction Location",
                        "Rental transaction",
                        5,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_TYPE",
                        "CRM_LEAD",
                        "Prospect",
                        "Generic lead (default case type, ADR 0004)",
                        0,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_TYPE",
                        "CRM_LEAD_B2B_DEMO",
                        "Demande de démo (B2B)",
                        "Demo request from the corporate site",
                        6,
                        true,
                        true));
        // Cas d'usage n°1, lot B : dossiers d'agence nés d'un mandat de la bourse.
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_TYPE",
                        "CRM_MANDATE_SALE",
                        "Mandat de vente",
                        "Sale mandate from the owner marketplace",
                        7,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_TYPE",
                        "CRM_MANDATE_RENT",
                        "Mandat de location",
                        "Rental mandate from the owner marketplace",
                        8,
                        true,
                        true));

        return referentials;
    }

    private List<ReferentialEntity> createCaseStatusReferentials(String orgId) {
        List<ReferentialEntity> referentials = new ArrayList<>();

        referentials.add(
                createReferential(
                        orgId, "CASE_STATUS", "CRM_NEW", "Nouveau", "New case", 1, true, true));
        referentials.add(
                createReferential(
                        orgId, "CASE_STATUS", "CRM_TRIAGED", "Trié", "Triaged", 2, true, true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_CONTACTED",
                        "Contacté",
                        "Contacted",
                        3,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_UNREACHABLE",
                        "Injoignable",
                        "Unreachable",
                        4,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_QUALIFIED",
                        "Qualifié",
                        "Qualified",
                        5,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_QUALIFYING",
                        "En qualification",
                        "Qualification in progress",
                        5,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_DISQUALIFIED",
                        "Disqualifié",
                        "Disqualified",
                        6,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_ON_HOLD",
                        "En attente",
                        "On hold",
                        7,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_VISIT_PLANNED",
                        "Visite planifiée",
                        "Visit planned",
                        8,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_VISIT_DONE",
                        "Visite effectuée",
                        "Visit done",
                        9,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId, "CASE_STATUS", "CRM_NO_SHOW", "Absent", "No show", 10, true, true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_FOLLOW_UP",
                        "Relance",
                        "Follow up",
                        11,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_OFFER_REQUESTED",
                        "Offre demandée",
                        "Offer requested",
                        12,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_OFFER_RECEIVED",
                        "Offre reçue",
                        "Offer received",
                        13,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_NEGOTIATION",
                        "Négociation",
                        "Negotiation",
                        14,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_SIGNING_SCHEDULED",
                        "Signature planifiée",
                        "Signing scheduled",
                        15,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_CLOSED_WON",
                        "Gagné",
                        "Closed won",
                        16,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_CLOSED_LOST",
                        "Perdu",
                        "Closed lost",
                        17,
                        true,
                        true));
        // Cas d'usage n°1, lot B : pipeline du mandat (spec 13 § 9).
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_MANDATE_PENDING",
                        "Mandat à signer",
                        "Mandate awaiting signature",
                        40,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_MANDATE_SIGNED",
                        "Mandat signé",
                        "Mandate signed",
                        41,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_LISTED",
                        "En commercialisation",
                        "Listed",
                        42,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_COMPROMISE_SIGNED",
                        "Compromis signé",
                        "Preliminary contract signed",
                        43,
                        true,
                        true));
        // Parcours du mandat de location après le lancement (SF-03, décision D17).
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_APPLICATION_RECEIVED",
                        "Candidature reçue",
                        "Rental application received",
                        44,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_APPLICATION_COMPLETE",
                        "Dossier complet",
                        "Rental application complete",
                        45,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_LANDLORD_APPROVED",
                        "Accord du bailleur",
                        "Approved by the landlord",
                        46,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "CRM_LEASE_SIGNED",
                        "Bail signé",
                        "Lease signed",
                        47,
                        true,
                        true));

        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "NEW",
                        "Nouveau (Legacy)",
                        "Legacy NEW status",
                        18,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "QUALIFYING",
                        "Qualification (Legacy)",
                        "Legacy QUALIFYING status",
                        19,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "QUALIFIED",
                        "Qualifié (Legacy)",
                        "Legacy QUALIFIED status",
                        20,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "APPOINTMENT",
                        "Rendez-vous (Legacy)",
                        "Legacy APPOINTMENT status",
                        21,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "WON",
                        "Gagné (Legacy)",
                        "Legacy WON status",
                        22,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "LOST",
                        "Perdu (Legacy)",
                        "Legacy LOST status",
                        23,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "CASE_STATUS",
                        "DRAFT",
                        "Brouillon (Legacy)",
                        "Legacy DRAFT status",
                        24,
                        true,
                        true));

        // Pipeline B2B de démo (CRM_LEAD_B2B_DEMO, spec 08_workflow_b2b_demo.md).
        String[][] b2b = {
            {"B2B_NEW", "Nouvelle demande", "Demo request received"},
            {"B2B_QUALIFIED", "Qualifiée", "Qualified"},
            {"B2B_SCHEDULED", "Démo planifiée", "Demo scheduled"},
            {"B2B_DONE", "Démo réalisée", "Demo done"},
            {"B2B_WON", "Gagnée", "Won"},
            {"B2B_LOST", "Perdue", "Lost"}
        };
        for (int i = 0; i < b2b.length; i++) {
            referentials.add(
                    createReferential(
                            orgId,
                            "CASE_STATUS",
                            b2b[i][0],
                            b2b[i][1],
                            b2b[i][2],
                            30 + i,
                            true,
                            true));
        }

        return referentials;
    }

    private List<ReferentialEntity> createB2bLostReasonReferentials(String orgId) {
        String[][] reasons = {
            {"B2B_LOST_NO_RESPONSE", "Sans réponse", "No response"},
            {"B2B_LOST_NO_BUDGET", "Pas de budget", "No budget"},
            {"B2B_LOST_NOT_FIT", "Ne correspond pas", "Not a fit"},
            {"B2B_LOST_COMPETITOR", "Concurrent choisi", "Chose a competitor"},
            {"B2B_LOST_TIMING", "Pas le bon moment", "Bad timing"},
            {"B2B_LOST_OTHER", "Autre", "Other"}
        };
        List<ReferentialEntity> referentials = new ArrayList<>();
        for (int i = 0; i < reasons.length; i++) {
            referentials.add(
                    createReferential(
                            orgId,
                            "B2B_LOST_REASON",
                            reasons[i][0],
                            reasons[i][1],
                            reasons[i][2],
                            i + 1,
                            true,
                            true));
        }
        return referentials;
    }

    private List<ReferentialEntity> createLeadSourceReferentials(String orgId) {
        List<ReferentialEntity> referentials = new ArrayList<>();

        referentials.add(
                createReferential(
                        orgId,
                        "LEAD_SOURCE",
                        "WHATSAPP",
                        "WhatsApp",
                        "Lead from WhatsApp",
                        1,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LEAD_SOURCE",
                        "PHONE_CALL",
                        "Appel téléphonique",
                        "Lead from phone call",
                        2,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId, "LEAD_SOURCE", "SMS", "SMS", "Lead from SMS", 3, true, true));
        referentials.add(
                createReferential(
                        orgId, "LEAD_SOURCE", "EMAIL", "Email", "Lead from email", 4, true, true));
        referentials.add(
                createReferential(
                        orgId,
                        "LEAD_SOURCE",
                        "FACEBOOK",
                        "Facebook",
                        "Lead from Facebook",
                        5,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LEAD_SOURCE",
                        "INSTAGRAM",
                        "Instagram",
                        "Lead from Instagram",
                        6,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId, "LEAD_SOURCE", "AVITO", "Avito", "Lead from Avito", 7, true, true));
        referentials.add(
                createReferential(
                        orgId,
                        "LEAD_SOURCE",
                        "MUBAWAB",
                        "Mubawab",
                        "Lead from Mubawab",
                        8,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LEAD_SOURCE",
                        "WEBSITE",
                        "Site web",
                        "Lead from website",
                        9,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LEAD_SOURCE",
                        "WALK_IN",
                        "Visite directe",
                        "Walk-in lead",
                        10,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LEAD_SOURCE",
                        "REFERRAL",
                        "Recommandation",
                        "Lead from referral",
                        11,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LEAD_SOURCE",
                        "PARTNER",
                        "Partenaire",
                        "Lead from partner",
                        12,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LEAD_SOURCE",
                        "OTHER",
                        "Autre",
                        "Other lead source",
                        13,
                        true,
                        true));

        return referentials;
    }

    private List<ReferentialEntity> createLossReasonReferentials(String orgId) {
        List<ReferentialEntity> referentials = new ArrayList<>();

        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "PRICE_TOO_HIGH",
                        "Prix trop élevé",
                        "Price too high",
                        1,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "NOT_INTERESTED",
                        "Pas intéressé",
                        "Not interested",
                        2,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "COMPETITOR",
                        "Concurrence",
                        "Competitor",
                        3,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "NO_RESPONSE",
                        "Sans réponse",
                        "No response",
                        4,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "FINANCING_ISSUE",
                        "Problème de financement",
                        "Financing issue",
                        5,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "DOCS_INCOMPLETE",
                        "Documents incomplets",
                        "Documents incomplete",
                        6,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "OWNER_CHANGED_MIND",
                        "Propriétaire a changé d'avis",
                        "Owner changed mind",
                        7,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "PROPERTY_UNAVAILABLE",
                        "Bien indisponible",
                        "Property unavailable",
                        8,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "REQUIREMENTS_MISMATCH",
                        "Besoin non correspondant",
                        "Requirements mismatch",
                        9,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "TIMELINE_TOO_LONG",
                        "Délai trop long",
                        "Timeline too long",
                        10,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId,
                        "LOSS_REASON",
                        "FRAUD_RISK",
                        "Risque de fraude",
                        "Fraud risk",
                        11,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId, "LOSS_REASON", "OTHER", "Autre", "Other reason", 12, true, true));

        return referentials;
    }

    private List<ReferentialEntity> createWonReasonReferentials(String orgId) {
        List<ReferentialEntity> referentials = new ArrayList<>();

        referentials.add(
                createReferential(orgId, "WON_REASON", "SIGNED", "Signé", "Signed", 1, true, true));
        referentials.add(
                createReferential(
                        orgId, "WON_REASON", "RESERVED", "Réservé", "Reserved", 2, true, true));
        referentials.add(
                createReferential(
                        orgId,
                        "WON_REASON",
                        "DEPOSIT_PAID",
                        "Acompte versé",
                        "Deposit paid",
                        3,
                        true,
                        true));
        referentials.add(
                createReferential(orgId, "WON_REASON", "SOLD", "Vendu", "Sold", 4, true, true));
        referentials.add(
                createReferential(orgId, "WON_REASON", "RENTED", "Loué", "Rented", 5, true, true));
        referentials.add(
                createReferential(
                        orgId,
                        "WON_REASON",
                        "PROJECT_DELIVERED",
                        "Projet livré",
                        "Project delivered",
                        6,
                        true,
                        true));
        referentials.add(
                createReferential(
                        orgId, "WON_REASON", "OTHER", "Autre", "Other reason", 7, true, true));

        return referentials;
    }

    private ReferentialEntity createReferential(
            String orgId,
            String category,
            String code,
            String label,
            String description,
            int displayOrder,
            boolean isActive,
            boolean isSystem) {
        ReferentialEntity referential = new ReferentialEntity();
        referential.setOrgId(orgId);
        referential.setCategory(category);
        referential.setCode(code);
        referential.setLabel(label);
        referential.setDescription(description);
        referential.setDisplayOrder(displayOrder);
        referential.setIsActive(isActive);
        referential.setIsSystem(isSystem);
        referential.setVersion(1L);
        referential.setLastChangeType("CREATED");
        return referential;
    }
}
