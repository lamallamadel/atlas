package com.example.backend.dossierfinance;

import com.example.backend.entity.AuditEventEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AuditAction;
import com.example.backend.entity.enums.AuditEntityType;
import com.example.backend.repository.AuditEventRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.ActivityService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierStatusCodes;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Financement d'un acquéreur et solvabilité d'un locataire (SF-03 EX-CRM-064 à 069).
 *
 * <p>Données personnelles financières (R-CRM-17 à 19) : seuls l'agent du dossier, les managers et
 * l'administrateur de l'agence les lisent et les écrivent ; chaque lecture des montants laisse une
 * trace ; l'historique et l'audit disent qui a fait quoi, jamais un montant. Rien ne sort de ce
 * paquet : ni la liste, ni les exports, ni l'API publique, ni les webhooks, ni MCP, ni l'assistant,
 * ni l'espace client.
 *
 * <p>Les ratios (part de l'apport, taux d'effort) se calculent ici, à la lecture, sur le budget ou
 * le loyer maximum du projet du client : un seul chiffre, quel que soit l'écran.
 */
@Service
public class DossierFinanceService {

    public static final String KIND_FINANCING = "FINANCING";
    public static final String KIND_SOLVENCY = "SOLVENCY";

    public static final Set<String> BANK_AGREEMENTS = Set.of("NONE", "IN_PROGRESS", "OBTAINED");
    public static final Set<String> EMPLOYMENT_STATUSES =
            Set.of(
                    "PERMANENT",
                    "FIXED_TERM",
                    "CIVIL_SERVANT",
                    "SELF_EMPLOYED",
                    "BUSINESS_OWNER",
                    "RETIRED",
                    "STUDENT",
                    "UNEMPLOYED",
                    "OTHER");

    private static final String LEAD_BUY = "CRM_LEAD_BUY";
    private static final String LEAD_RENT = "CRM_LEAD_RENT";
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999.99");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int OCCUPATION_MAX = 80;

    /**
     * Ce que la fiche sait sans lire un montant, et sans laisser de trace.
     *
     * @param kind {@code FINANCING} pour un achat, {@code SOLVENCY} pour une location ; absent pour
     *     les autres types, qui n'ont pas cette carte
     * @param canView l'utilisateur est l'agent du dossier, un manager ou l'administrateur
     * @param filled des données sont enregistrées ; toujours faux pour qui ne peut pas les lire
     */
    public record State(
            Long dossierId,
            String kind,
            boolean canView,
            boolean filled,
            LocalDateTime updatedAt,
            String updatedBy) {}

    /**
     * @param capacity apport plus crédit envisagé
     * @param budget budget maximum du projet de l'acquéreur ; absent tant qu'il n'est pas décrit
     * @param downPaymentShare part de l'apport dans le budget, en pourcentage à une décimale
     * @param coversBudget apport et crédit atteignent le budget ; absent si l'un des deux manque
     * @param shortfall ce qui manque pour atteindre le budget, quand il n'est pas couvert
     */
    public record Financing(
            BigDecimal downPayment,
            BigDecimal loanAmount,
            String bankAgreement,
            BigDecimal capacity,
            BigDecimal budget,
            BigDecimal downPaymentShare,
            Boolean coversBudget,
            BigDecimal shortfall) {}

    /**
     * @param rent loyer maximum du projet du locataire ; absent tant qu'il n'est pas décrit
     * @param effortRate loyer sur revenu net, en pourcentage à une décimale ; absent sans loyer ou
     *     sans revenu
     * @param thresholdPercent seuil de l'agence (33 % par défaut)
     * @param aboveThreshold le taux d'effort dépasse le seuil ; absent sans taux d'effort
     */
    public record Solvency(
            String employmentStatus,
            String occupation,
            BigDecimal monthlyNetIncome,
            BigDecimal rent,
            BigDecimal effortRate,
            int thresholdPercent,
            Boolean aboveThreshold) {}

    /** Une seule des deux parties est renseignée, selon le type du dossier. */
    public record Finance(
            Long dossierId,
            String kind,
            boolean filled,
            Financing financing,
            Solvency solvency,
            LocalDateTime updatedAt,
            String updatedBy) {}

    /** Corps de {@code PUT /api/v1/dossiers/{id}/finance} : un champ absent est vidé. */
    public record Request(
            BigDecimal downPayment,
            BigDecimal loanAmount,
            String bankAgreement,
            String employmentStatus,
            String occupation,
            BigDecimal monthlyNetIncome) {}

    private final DossierRepository dossiers;
    private final DossierFinanceRepository finances;
    private final DossierFinanceSettingsService settings;
    private final ActivityService activities;
    private final AuditEventRepository audit;

    public DossierFinanceService(
            DossierRepository dossiers,
            DossierFinanceRepository finances,
            DossierFinanceSettingsService settings,
            ActivityService activities,
            AuditEventRepository audit) {
        this.dossiers = dossiers;
        this.finances = finances;
        this.settings = settings;
        this.activities = activities;
        this.audit = audit;
    }

    /** État de la carte, sans montant : aucune trace de lecture. */
    @Transactional(readOnly = true)
    public State state(Long dossierId) {
        String orgId = orgId();
        Dossier dossier = dossier(orgId, dossierId);
        String kind = kind(dossier);
        boolean canView =
                kind != null && AccessPolicy.canSeeDossierFinance(dossier.getAssignedTo());
        DossierFinanceEntity entity =
                canView ? finances.findByDossierId(dossierId).orElse(null) : null;
        boolean filled = entity != null && filled(kind, entity);
        return new State(
                dossierId,
                kind,
                canView,
                filled,
                filled ? entity.getUpdatedAt() : null,
                filled ? entity.getUpdatedByName() : null);
    }

    /** Lecture des montants : tracée dès qu'il y a quelque chose à lire (R-CRM-18). */
    @Transactional
    public Finance read(Long dossierId) {
        String orgId = orgId();
        Dossier dossier = dossier(orgId, dossierId);
        String kind = requireKind(dossier);
        requireAccess(dossier);
        DossierFinanceEntity entity = finances.findByDossierId(dossierId).orElse(null);
        Finance finance = finance(orgId, dossier, kind, entity);
        if (finance.filled()) {
            audit(orgId, dossierId, AuditAction.VIEWED, kind, label(kind) + " consulté", null);
        }
        return finance;
    }

    /**
     * Enregistre le financement ou la solvabilité. Tout vide : les données sont effacées. Rejouée,
     * la demande n'écrit rien de plus.
     */
    @Transactional
    public Finance save(Long dossierId, Request request) {
        String orgId = orgId();
        Dossier dossier = dossier(orgId, dossierId);
        String kind = requireKind(dossier);
        requireAccess(dossier);
        Request values = validate(kind, request);
        DossierFinanceEntity entity = finances.findByDossierId(dossierId).orElse(null);
        if (empty(values)) {
            erase(orgId, dossierId, kind, entity);
            return finance(orgId, dossier, kind, null);
        }
        List<String> changed = changed(entity, values);
        if (changed.isEmpty()) {
            return finance(orgId, dossier, kind, entity);
        }
        boolean created = entity == null;
        if (created) {
            entity = new DossierFinanceEntity(orgId, dossierId);
        }
        entity.setDownPayment(values.downPayment());
        entity.setLoanAmount(values.loanAmount());
        entity.setBankAgreement(values.bankAgreement());
        entity.setEmploymentStatus(values.employmentStatus());
        entity.setOccupation(values.occupation());
        entity.setMonthlyNetIncome(values.monthlyNetIncome());
        String actor = CurrentUser.displayName().orElse("Système");
        entity.setUpdatedByName(actor);
        entity = finances.saveAndFlush(entity);
        // Ni l'historique ni l'audit ne portent de montant : ils sont lus bien au-delà du dossier.
        activities.logActivity(
                dossierId,
                ActivityType.FINANCE_UPDATED,
                actor + " a mis à jour " + article(kind),
                Map.of("section", kind));
        audit(
                orgId,
                dossierId,
                created ? AuditAction.CREATED : AuditAction.UPDATED,
                kind,
                label(kind) + (created ? " renseigné" : " mis à jour"),
                changed);
        return finance(orgId, dossier, kind, entity);
    }

    /** Efface le financement ou la solvabilité du dossier. Sans donnée, la demande n'écrit rien. */
    @Transactional
    public State erase(Long dossierId) {
        String orgId = orgId();
        Dossier dossier = dossier(orgId, dossierId);
        String kind = requireKind(dossier);
        requireAccess(dossier);
        erase(orgId, dossierId, kind, finances.findByDossierId(dossierId).orElse(null));
        return new State(dossierId, kind, true, false, null, null);
    }

    private void erase(String orgId, Long dossierId, String kind, DossierFinanceEntity entity) {
        if (entity == null) {
            return;
        }
        finances.delete(entity);
        finances.flush();
        String actor = CurrentUser.displayName().orElse("Système");
        activities.logActivity(
                dossierId,
                ActivityType.FINANCE_ERASED,
                actor + " a effacé " + article(kind),
                Map.of("section", kind));
        audit(orgId, dossierId, AuditAction.DELETED, kind, label(kind) + " effacé", null);
    }

    // ------------------------------------------------------------------ lecture

    private Finance finance(String orgId, Dossier dossier, String kind, DossierFinanceEntity e) {
        boolean filled = e != null && filled(kind, e);
        BigDecimal target = budgetMax(dossier);
        Financing financing = null;
        Solvency solvency = null;
        if (KIND_FINANCING.equals(kind)) {
            financing = financing(filled ? e : null, target);
        } else {
            solvency = solvency(filled ? e : null, target, settings.threshold(orgId));
        }
        return new Finance(
                dossier.getId(),
                kind,
                filled,
                financing,
                solvency,
                filled ? e.getUpdatedAt() : null,
                filled ? e.getUpdatedByName() : null);
    }

    static Financing financing(DossierFinanceEntity e, BigDecimal budget) {
        BigDecimal down = e == null ? null : e.getDownPayment();
        BigDecimal loan = e == null ? null : e.getLoanAmount();
        BigDecimal capacity =
                down == null && loan == null
                        ? null
                        : (down == null ? BigDecimal.ZERO : down)
                                .add(loan == null ? BigDecimal.ZERO : loan);
        boolean hasBudget = budget != null && budget.signum() > 0;
        BigDecimal share = down != null && hasBudget ? percent(down, budget) : null;
        Boolean covers = capacity != null && hasBudget ? capacity.compareTo(budget) >= 0 : null;
        BigDecimal shortfall = Boolean.FALSE.equals(covers) ? budget.subtract(capacity) : null;
        return new Financing(
                down,
                loan,
                e == null ? null : e.getBankAgreement(),
                capacity,
                hasBudget ? budget : null,
                share,
                covers,
                shortfall);
    }

    static Solvency solvency(DossierFinanceEntity e, BigDecimal rent, int threshold) {
        BigDecimal income = e == null ? null : e.getMonthlyNetIncome();
        boolean hasRent = rent != null && rent.signum() > 0;
        BigDecimal effort =
                hasRent && income != null && income.signum() > 0 ? percent(rent, income) : null;
        return new Solvency(
                e == null ? null : e.getEmploymentStatus(),
                e == null ? null : e.getOccupation(),
                income,
                hasRent ? rent : null,
                effort,
                threshold,
                effort == null ? null : effort.compareTo(BigDecimal.valueOf(threshold)) > 0);
    }

    /** {@code part} sur {@code whole}, en pourcentage à une décimale. */
    static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return part.multiply(HUNDRED).divide(whole, 1, RoundingMode.HALF_UP);
    }

    /** Budget maximum (achat) ou loyer maximum (location) du projet du client. */
    private static BigDecimal budgetMax(Dossier dossier) {
        Map<String, Object> criteria = dossier.getSearchCriteria();
        Object value = criteria == null ? null : criteria.get("budgetMax");
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value.toString());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean filled(String kind, DossierFinanceEntity e) {
        return KIND_FINANCING.equals(kind)
                ? e.getDownPayment() != null
                        || e.getLoanAmount() != null
                        || e.getBankAgreement() != null
                : e.getEmploymentStatus() != null
                        || e.getOccupation() != null
                        || e.getMonthlyNetIncome() != null;
    }

    // ------------------------------------------------------------------ écriture

    private static Request validate(String kind, Request r) {
        if (r == null) {
            throw new IllegalArgumentException("Aucune donnée à enregistrer.");
        }
        String occupation =
                r.occupation() == null || r.occupation().isBlank() ? null : r.occupation().trim();
        String agreement = blankToNull(r.bankAgreement());
        String status = blankToNull(r.employmentStatus());
        if (KIND_FINANCING.equals(kind)) {
            if (status != null || occupation != null || r.monthlyNetIncome() != null) {
                throw new IllegalArgumentException(
                        "Un dossier d'achat porte un financement, pas une solvabilité.");
            }
            if (agreement != null && !BANK_AGREEMENTS.contains(agreement)) {
                throw new IllegalArgumentException("Accord de principe inconnu : " + agreement);
            }
            return new Request(
                    amount("L'apport", r.downPayment()),
                    amount("Le crédit envisagé", r.loanAmount()),
                    agreement,
                    null,
                    null,
                    null);
        }
        if (r.downPayment() != null || r.loanAmount() != null || agreement != null) {
            throw new IllegalArgumentException(
                    "Un dossier de location porte une solvabilité, pas un financement.");
        }
        if (status != null && !EMPLOYMENT_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Situation professionnelle inconnue : " + status);
        }
        if (occupation != null && occupation.length() > OCCUPATION_MAX) {
            throw new IllegalArgumentException(
                    "La profession tient en " + OCCUPATION_MAX + " caractères.");
        }
        return new Request(
                null,
                null,
                null,
                status,
                occupation,
                amount("Le revenu mensuel net", r.monthlyNetIncome()));
    }

    private static BigDecimal amount(String name, BigDecimal value) {
        if (value == null) {
            return null;
        }
        if (value.signum() < 0) {
            throw new IllegalArgumentException(name + " ne peut pas être négatif.");
        }
        BigDecimal rounded = value.setScale(2, RoundingMode.HALF_UP);
        if (rounded.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException(name + " dépasse le montant accepté.");
        }
        return rounded;
    }

    private static boolean empty(Request r) {
        return r.downPayment() == null
                && r.loanAmount() == null
                && r.bankAgreement() == null
                && r.employmentStatus() == null
                && r.occupation() == null
                && r.monthlyNetIncome() == null;
    }

    /** Noms des champs que la demande change ; jamais leurs valeurs. */
    private static List<String> changed(DossierFinanceEntity e, Request r) {
        List<String> fields = new ArrayList<>();
        if (!same(e == null ? null : e.getDownPayment(), r.downPayment())) {
            fields.add("downPayment");
        }
        if (!same(e == null ? null : e.getLoanAmount(), r.loanAmount())) {
            fields.add("loanAmount");
        }
        if (!Objects.equals(e == null ? null : e.getBankAgreement(), r.bankAgreement())) {
            fields.add("bankAgreement");
        }
        if (!Objects.equals(e == null ? null : e.getEmploymentStatus(), r.employmentStatus())) {
            fields.add("employmentStatus");
        }
        if (!Objects.equals(e == null ? null : e.getOccupation(), r.occupation())) {
            fields.add("occupation");
        }
        if (!same(e == null ? null : e.getMonthlyNetIncome(), r.monthlyNetIncome())) {
            fields.add("monthlyNetIncome");
        }
        return fields;
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    // ------------------------------------------------------------------ droits et trace

    private static void requireAccess(Dossier dossier) {
        if (!AccessPolicy.canSeeDossierFinance(dossier.getAssignedTo())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "FINANCE_RESTRICTED: le financement et la solvabilité sont réservés à l'agent"
                            + " du dossier et aux managers.");
        }
    }

    private static String requireKind(Dossier dossier) {
        String kind = kind(dossier);
        if (kind == null) {
            throw new IllegalArgumentException(
                    "Ce type de dossier n'a ni financement ni solvabilité.");
        }
        return kind;
    }

    private static String kind(Dossier dossier) {
        String caseType = DossierStatusCodes.effectiveCaseType(dossier.getCaseType());
        if (LEAD_BUY.equals(caseType)) {
            return KIND_FINANCING;
        }
        return LEAD_RENT.equals(caseType) ? KIND_SOLVENCY : null;
    }

    private static String label(String kind) {
        return KIND_FINANCING.equals(kind) ? "Financement" : "Solvabilité";
    }

    private static String article(String kind) {
        return KIND_FINANCING.equals(kind) ? "le financement" : "la solvabilité";
    }

    /** Qui, quand, quel dossier, quelle action, quels champs ; jamais un montant. */
    private void audit(
            String orgId,
            Long dossierId,
            AuditAction action,
            String kind,
            String details,
            List<String> fields) {
        AuditEventEntity event = new AuditEventEntity();
        event.setEntityType(AuditEntityType.DOSSIER);
        event.setEntityId(dossierId);
        event.setAction(action);
        event.setUserId(CurrentUser.id().orElse(null));
        event.setOrgId(orgId);
        Map<String, Object> diff = new LinkedHashMap<>();
        diff.put("section", kind);
        diff.put("details", details);
        if (fields != null) {
            diff.put("fields", fields);
        }
        event.setDiff(diff);
        LocalDateTime now = LocalDateTime.now();
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        audit.save(event);
    }

    private Dossier dossier(String orgId, Long dossierId) {
        return dossiers.findByIdWithRelations(dossierId)
                .filter(d -> orgId.equals(d.getOrgId()))
                .orElseThrow(
                        () ->
                                new EntityNotFoundException(
                                        "Dossier not found with id: " + dossierId));
    }

    private static String orgId() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return orgId;
    }
}
