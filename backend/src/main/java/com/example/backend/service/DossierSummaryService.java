package com.example.backend.service;

import com.example.backend.dto.DossierSearchCriteria;
import com.example.backend.dto.DossierSummaryResponse;
import com.example.backend.dto.DossierSummaryResponse.Amount;
import com.example.backend.dto.DossierSummaryResponse.NextStep;
import com.example.backend.dto.DossierSummaryResponse.PieceProgress;
import com.example.backend.dto.DossierSummaryResponse.Subject;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.pieces.DossierPieceService;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierStatusCodes;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Résumé par type des dossiers d'une page de la liste (SF-03 EX-CRM-051).
 *
 * <p>Chaque source est lue une fois pour toute la page : dossiers, annonces, mandats, biens,
 * rendez-vous, tâches. Six requêtes au plus, que la page compte deux dossiers ou cinquante. Les
 * dossiers passent par l'entité {@code Dossier}, donc par ses filtres (agence, « mes dossiers »,
 * archives) : un dossier que l'utilisateur ne voit pas n'a pas de résumé.
 */
@Service
public class DossierSummaryService {

    /** Au-delà, la demande est refusée : une page de la liste n'en compte jamais autant. */
    public static final int MAX_IDS = 100;

    private static final String MANDATE_SALE = "CRM_MANDATE_SALE";
    private static final String MANDATE_RENT = "CRM_MANDATE_RENT";
    private static final String LEAD_BUY = "CRM_LEAD_BUY";
    private static final String LEAD_RENT = "CRM_LEAD_RENT";

    private static final Set<AnnonceType> RENT_TYPES =
            Set.of(AnnonceType.RENT, AnnonceType.RENTAL, AnnonceType.LEASE, AnnonceType.SEASONAL);

    private static final String LISTING =
            "SELECT a.id, a.title, a.category, a.surface, a.rooms, a.bedrooms, a.city,"
                    + " a.district, a.price, a.currency, a.type";

    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;
    private final DossierPieceService pieceService;

    public DossierSummaryService(
            EntityManager entityManager,
            ObjectMapper objectMapper,
            DossierPieceService pieceService) {
        this.pieceService = pieceService;
        this.entityManager = entityManager;
        this.objectMapper = objectMapper;
    }

    private record Row(Long id, String caseType, Long annonceId, Map<String, Object> criteria) {
        boolean mandate() {
            return MANDATE_SALE.equals(caseType) || MANDATE_RENT.equals(caseType);
        }
    }

    /** Un bien, lu sur l'annonce du dossier ou sur le bien du mandat. */
    private record Good(
            String title,
            String category,
            Double surface,
            Integer rooms,
            Integer bedrooms,
            String city,
            String district,
            BigDecimal price,
            String currency,
            boolean rent) {}

    @Transactional(readOnly = true)
    public List<DossierSummaryResponse> summaries(Collection<Long> requested) {
        Set<Long> ids = new LinkedHashSet<>();
        if (requested != null) {
            requested.stream().filter(Objects::nonNull).forEach(ids::add);
        }
        if (ids.size() > MAX_IDS) {
            throw new IllegalArgumentException(
                    "Au plus " + MAX_IDS + " dossiers par demande de résumé.");
        }
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("Indiquez au moins un dossier.");
        }

        Map<Long, Row> rows = dossiers(ids);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, Good> goods = goods(rows.values());
        Map<Long, NextStep> next = nextSteps(rows.keySet(), LocalDateTime.now());
        Map<Long, String> caseTypes = new HashMap<>();
        rows.forEach((id, row) -> caseTypes.put(id, row.caseType()));
        Map<Long, DossierPieceService.Progress> pieces = pieceService.progress(caseTypes);

        List<DossierSummaryResponse> summaries = new ArrayList<>();
        for (Long id : ids) {
            Row row = rows.get(id);
            if (row == null) {
                continue;
            }
            Good good = goods.get(id);
            DossierSearchCriteria criteria = row.mandate() ? null : criteria(row.criteria());
            summaries.add(
                    new DossierSummaryResponse(
                            id,
                            row.caseType(),
                            row.mandate() ? property(good) : search(criteria),
                            row.mandate() ? price(row, good) : budget(row, criteria),
                            next.get(id),
                            pieces(pieces.get(id))));
        }
        return summaries;
    }

    /** Les dossiers demandés que l'utilisateur a le droit de voir. */
    private Map<Long, Row> dossiers(Set<Long> ids) {
        Map<Long, Row> rows = new HashMap<>();
        List<Object[]> found =
                entityManager
                        .createQuery(
                                "SELECT d.id, d.caseType, d.annonceId, d.searchCriteria"
                                        + " FROM Dossier d WHERE d.id IN :ids",
                                Object[].class)
                        .setParameter("ids", ids)
                        .getResultList();
        for (Object[] r : found) {
            @SuppressWarnings("unchecked")
            Map<String, Object> criteria = (Map<String, Object>) r[3];
            rows.put(
                    (Long) r[0],
                    new Row(
                            (Long) r[0],
                            DossierStatusCodes.effectiveCaseType((String) r[1]),
                            (Long) r[2],
                            criteria));
        }
        return rows;
    }

    /**
     * Bien confié de chaque mandat : l'annonce du dossier d'abord (le prix affiché), sinon le bien
     * du mandat signé sur Atlas (le prix attendu par le propriétaire), sinon le bien de l'affaire
     * quand l'agence l'a saisi elle-même (mandat papier, accord verbal), tel que son annonce le
     * montre aujourd'hui.
     */
    private Map<Long, Good> goods(Collection<Row> rows) {
        Map<Long, Good> goods = new HashMap<>();
        List<Row> mandates = rows.stream().filter(Row::mandate).toList();
        if (mandates.isEmpty()) {
            return goods;
        }

        Set<Long> annonceIds = new LinkedHashSet<>();
        mandates.stream().map(Row::annonceId).filter(Objects::nonNull).forEach(annonceIds::add);
        Map<Long, Good> byAnnonce = new HashMap<>();
        if (!annonceIds.isEmpty()) {
            List<Object[]> found =
                    entityManager
                            .createQuery(
                                    LISTING + " FROM Annonce a WHERE a.id IN :ids", Object[].class)
                            .setParameter("ids", annonceIds)
                            .getResultList();
            for (Object[] a : found) {
                byAnnonce.put((Long) a[0], listing(a));
            }
        }

        Set<Long> withoutAnnonce = new LinkedHashSet<>();
        for (Row row : mandates) {
            Good good = row.annonceId() == null ? null : byAnnonce.get(row.annonceId());
            if (good != null) {
                goods.put(row.id(), good);
            } else {
                withoutAnnonce.add(row.id());
            }
        }
        if (withoutAnnonce.isEmpty()) {
            return goods;
        }

        // Le dossier d'un mandat est toujours celui de son agence (clé étrangère
        // fk_mandate_dossier) : partir des dossiers visibles suffit à rester dans l'agence.
        Map<Long, Long> propertyOfDossier = new HashMap<>();
        List<Object[]> signed =
                entityManager
                        .createQuery(
                                "SELECT m.dossierId, m.propertyId FROM MandateEntity m"
                                        + " WHERE m.dossierId IN :ids",
                                Object[].class)
                        .setParameter("ids", withoutAnnonce)
                        .getResultList();
        for (Object[] m : signed) {
            propertyOfDossier.put((Long) m[0], (Long) m[1]);
        }

        // Bien confié hors d'Atlas (mandat papier, accord verbal) : aucun mandat signé, le bien
        // est celui de l'affaire du dossier. Il ne se lit que si cette agence l'a saisi.
        Map<Long, Long> entrustedOfDossier = new HashMap<>();
        Set<Long> unsigned = new LinkedHashSet<>(withoutAnnonce);
        unsigned.removeAll(propertyOfDossier.keySet());
        if (!unsigned.isEmpty()) {
            List<Object[]> entrusted =
                    entityManager
                            .createQuery(
                                    "SELECT d.id, o.propertyId FROM Dossier d, OpportunityEntity o"
                                            + " WHERE d.id IN :ids AND o.id = d.opportunityId"
                                            + " AND o.orgId = d.orgId AND o.propertyId IS NOT NULL",
                                    Object[].class)
                            .setParameter("ids", unsigned)
                            .getResultList();
            for (Object[] e : entrusted) {
                entrustedOfDossier.put((Long) e[0], (Long) e[1]);
            }
        }
        if (propertyOfDossier.isEmpty() && entrustedOfDossier.isEmpty()) {
            return goods;
        }

        Set<Long> propertyIds = new LinkedHashSet<>(propertyOfDossier.values());
        propertyIds.addAll(entrustedOfDossier.values());
        Map<Long, Good> byProperty = new HashMap<>();
        Map<Long, String> enteredBy = new HashMap<>();
        List<Object[]> properties =
                entityManager
                        .createQuery(
                                "SELECT p.id, p.title, p.propertyType, p.surface, p.rooms,"
                                        + " p.city, p.district, p.expectedPrice, p.currency,"
                                        + " p.transactionType, p.enteredByOrgId"
                                        + " FROM PropertyEntity p WHERE p.id IN :ids",
                                Object[].class)
                        .setParameter("ids", propertyIds)
                        .getResultList();
        for (Object[] p : properties) {
            enteredBy.put((Long) p[0], (String) p[10]);
            byProperty.put(
                    (Long) p[0],
                    new Good(
                            (String) p[1],
                            (String) p[2],
                            (Double) p[3],
                            (Integer) p[4],
                            null,
                            (String) p[5],
                            (String) p[6],
                            (BigDecimal) p[7],
                            (String) p[8],
                            "RENT".equals(p[9])));
        }
        propertyOfDossier.forEach(
                (dossierId, propertyId) -> {
                    Good good = byProperty.get(propertyId);
                    if (good != null) {
                        goods.put(dossierId, good);
                    }
                });
        String orgId = TenantContext.getOrgId();
        // Le bien a été copié de l'annonce une fois : c'est elle qui suit le prix et le titre.
        Map<Long, Good> listed = listed(orgId, entrustedOfDossier.values());
        entrustedOfDossier.forEach(
                (dossierId, propertyId) -> {
                    Good good = listed.getOrDefault(propertyId, byProperty.get(propertyId));
                    if (good != null && orgId != null && orgId.equals(enteredBy.get(propertyId))) {
                        goods.put(dossierId, good);
                    }
                });
        return goods;
    }

    private static Good listing(Object[] a) {
        return new Good(
                (String) a[1],
                (String) a[2],
                (Double) a[3],
                (Integer) a[4],
                (Integer) a[5],
                (String) a[6],
                (String) a[7],
                (BigDecimal) a[8],
                (String) a[9],
                a[10] != null && RENT_TYPES.contains((AnnonceType) a[10]));
    }

    /** L'annonce de l'agence pour chaque bien, celle en ligne d'abord ; jamais une archivée. */
    private Map<Long, Good> listed(String orgId, Collection<Long> propertyIds) {
        Map<Long, Good> goods = new HashMap<>();
        if (orgId == null || propertyIds.isEmpty()) {
            return goods;
        }
        List<Object[]> found =
                entityManager
                        .createQuery(
                                LISTING
                                        + ", a.propertyId, a.status FROM Annonce a"
                                        + " WHERE a.propertyId IN :ids AND a.orgId = :orgId"
                                        + " AND a.status <> :archived"
                                        + " ORDER BY a.id",
                                Object[].class)
                        .setParameter("ids", new LinkedHashSet<>(propertyIds))
                        .setParameter("orgId", orgId)
                        .setParameter("archived", AnnonceStatus.ARCHIVED)
                        .getResultList();
        found.sort(Comparator.comparingInt(a -> rank((AnnonceStatus) a[12])));
        for (Object[] a : found) {
            goods.putIfAbsent((Long) a[11], listing(a));
        }
        return goods;
    }

    /** Ordre des annonces d'un même bien : en ligne d'abord. */
    static int rank(AnnonceStatus status) {
        return AnnonceStatus.normalize(status) == AnnonceStatus.PUBLISHED ? 0 : 1;
    }

    /**
     * Prochaine échéance de chaque dossier : la plus proche entre ses rendez-vous à venir et ses
     * tâches ouvertes. Une tâche dont l'échéance est passée vient donc en premier, en retard. Sans
     * rien de daté, une tâche ouverte sans échéance.
     */
    private Map<Long, NextStep> nextSteps(Set<Long> ids, LocalDateTime now) {
        Map<Long, NextStep> next = new HashMap<>();

        List<Object[]> appointments =
                entityManager
                        .createQuery(
                                "SELECT a.dossier.id, a.id, a.startTime, a.location"
                                        + " FROM AppointmentEntity a"
                                        + " WHERE a.dossier.id IN :ids AND a.status IN :planned"
                                        + " AND a.startTime >= :now",
                                Object[].class)
                        .setParameter("ids", ids)
                        .setParameter("planned", AppointmentStatus.PLANNED)
                        .setParameter("now", now)
                        .getResultList();
        for (Object[] a : appointments) {
            keepEarliest(
                    next,
                    (Long) a[0],
                    new NextStep(
                            DossierSummaryResponse.NEXT_APPOINTMENT,
                            (Long) a[1],
                            null,
                            blankToNull((String) a[3]),
                            (LocalDateTime) a[2],
                            false));
        }

        List<Object[]> tasks =
                entityManager
                        .createQuery(
                                "SELECT t.dossierId, t.id, t.title, t.dueDate FROM TaskEntity t"
                                        + " WHERE t.dossierId IN :ids AND t.status IN :open",
                                Object[].class)
                        .setParameter("ids", ids)
                        .setParameter("open", Set.of(TaskStatus.TODO, TaskStatus.IN_PROGRESS))
                        .getResultList();
        for (Object[] t : tasks) {
            LocalDateTime due = (LocalDateTime) t[3];
            keepEarliest(
                    next,
                    (Long) t[0],
                    new NextStep(
                            DossierSummaryResponse.NEXT_TASK,
                            (Long) t[1],
                            (String) t[2],
                            null,
                            due,
                            due != null && due.isBefore(now)));
        }
        return next;
    }

    /** Garde la plus proche ; ce qui n'a pas de date passe après tout ce qui en a une. */
    private static PieceProgress pieces(DossierPieceService.Progress progress) {
        return progress == null ? null : new PieceProgress(progress.received(), progress.total());
    }

    private static void keepEarliest(Map<Long, NextStep> next, Long dossierId, NextStep candidate) {
        NextStep kept = next.get(dossierId);
        if (kept == null || before(candidate, kept)) {
            next.put(dossierId, candidate);
        }
    }

    private static boolean before(NextStep a, NextStep b) {
        if (a.at() == null || b.at() == null) {
            // Entre deux tâches sans échéance, la plus ancienne.
            return a.at() != null || (b.at() == null && a.id() < b.id());
        }
        int byDate = a.at().compareTo(b.at());
        return byDate < 0 || (byDate == 0 && a.id() < b.id());
    }

    private DossierSearchCriteria criteria(Map<String, Object> stored) {
        if (stored == null || stored.isEmpty()) {
            return null;
        }
        DossierSearchCriteria criteria =
                objectMapper.convertValue(stored, DossierSearchCriteria.class);
        return criteria.isEmpty() ? null : criteria;
    }

    private static Subject search(DossierSearchCriteria c) {
        if (c == null) {
            return null;
        }
        List<String> categories = orEmpty(c.categories());
        List<String> cities = orEmpty(c.cities());
        List<String> districts = orEmpty(c.districts());
        if (categories.isEmpty()
                && cities.isEmpty()
                && districts.isEmpty()
                && c.surfaceMin() == null
                && c.roomsMin() == null
                && c.bedroomsMin() == null) {
            // Un budget seul est un chiffre clé, pas une recherche à décrire.
            return null;
        }
        return new Subject(
                DossierSummaryResponse.SUBJECT_SEARCH,
                null,
                categories,
                c.surfaceMin(),
                c.roomsMin(),
                c.bedroomsMin(),
                cities,
                districts);
    }

    private static Subject property(Good g) {
        if (g == null) {
            return null;
        }
        return new Subject(
                DossierSummaryResponse.SUBJECT_PROPERTY,
                blankToNull(g.title()),
                g.category() == null || g.category().isBlank() ? List.of() : List.of(g.category()),
                g.surface(),
                g.rooms(),
                g.bedrooms(),
                g.city() == null || g.city().isBlank() ? List.of() : List.of(g.city()),
                g.district() == null || g.district().isBlank() ? List.of() : List.of(g.district()));
    }

    /** Budget ou loyer maximum ; un prospect sans projet arrêté n'a pas de chiffre clé. */
    private static Amount budget(Row row, DossierSearchCriteria c) {
        if (c == null || c.budgetMax() == null) {
            return null;
        }
        if (LEAD_BUY.equals(row.caseType())) {
            return new Amount(c.budgetMax(), null, DossierSummaryResponse.AMOUNT_BUDGET_MAX);
        }
        if (LEAD_RENT.equals(row.caseType())) {
            return new Amount(c.budgetMax(), null, DossierSummaryResponse.AMOUNT_RENT_MAX);
        }
        return null;
    }

    /** Prix affiché d'un mandat de vente, loyer demandé d'un mandat de location. */
    private static Amount price(Row row, Good g) {
        if (g == null || g.price() == null) {
            return null;
        }
        return new Amount(
                g.price(),
                blankToNull(g.currency()),
                MANDATE_RENT.equals(row.caseType())
                        ? DossierSummaryResponse.AMOUNT_ASKED_RENT
                        : DossierSummaryResponse.AMOUNT_LISTED_PRICE);
    }

    private static List<String> orEmpty(List<String> values) {
        return values == null ? List.of() : values;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
