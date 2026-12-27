package com.example.backend.service;

import com.example.backend.dto.TrendData;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.TenantContext;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Indicateurs du tableau de bord Pro. Chaque chiffre compte une seule chose, nommée à l'écran :
 *
 * <ul>
 *   <li>{@code annoncesPubliees} : annonces publiées maintenant (stock, la période ne compte pas) ;
 *   <li>{@code dossiersATraiter} : dossiers au statut Nouveau, pas encore pris en charge (stock) ;
 *   <li>{@code nouveauxDossiers} : dossiers arrivés sur la période, comparés à la période
 *       précédente de même longueur (aujourd'hui jusqu'à maintenant contre hier jusqu'à la même
 *       heure). Sans dossier sur la période précédente, pas de pourcentage.
 * </ul>
 *
 * Chaque carte porte aussi une courbe de sept valeurs ({@link #POINTS}), sur la période ou au moins
 * sur sept jours : dossiers arrivés pour « Nouveaux dossiers », et pour les deux stocks, la date
 * d'arrivée de ce qui y est encore (annonces publiées, dossiers encore nouveaux).
 *
 * <p>Les requêtes passent par les filtres Hibernate : un agent limité à ses dossiers ne voit que
 * les siens.
 */
@Service
public class DashboardKpiService {

    /** Statut des dossiers « à traiter » : nouveaux, pas encore pris en charge. */
    public static final DossierStatus A_TRAITER = DossierStatus.NEW;

    /** Nombre de points de la courbe de chaque carte. */
    static final int POINTS = 7;

    private final AnnonceRepository annonceRepository;
    private final DossierRepository dossierRepository;

    public DashboardKpiService(
            AnnonceRepository annonceRepository, DossierRepository dossierRepository) {
        this.annonceRepository = annonceRepository;
        this.dossierRepository = dossierRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, TrendData> getTrends(String period) {
        String orgId = TenantContext.getOrgId();
        Map<String, TrendData> trends = new LinkedHashMap<>();

        long publiees = nz(annonceRepository.countByStatusAndOrgId(AnnonceStatus.PUBLISHED, orgId));
        LocalDateTime now = LocalDateTime.now();
        List<LocalDateTime> edges = edges(period, now);
        trends.put(
                "annoncesPubliees",
                withSeries(
                        new TrendData(publiees, publiees, null),
                        edges,
                        (from, to) ->
                                annonceRepository.countByStatusCreatedBetween(
                                        AnnonceStatus.PUBLISHED, orgId, from, to)));

        long aTraiter = nz(dossierRepository.countByStatusInAndOrgId(List.of(A_TRAITER), orgId));
        trends.put(
                "dossiersATraiter",
                withSeries(
                        new TrendData(aTraiter, aTraiter, null),
                        edges,
                        (from, to) ->
                                dossierRepository.countCreatedBetweenWithStatus(
                                        orgId, List.of(A_TRAITER), from, to)));

        LocalDateTime start = startOf(period, now);
        Duration length = lengthOf(period);
        long current = dossierRepository.countCreatedBetween(orgId, start, now);
        long previous =
                dossierRepository.countCreatedBetween(
                        orgId, start.minus(length), now.minus(length));
        trends.put(
                "nouveauxDossiers",
                withSeries(
                        new TrendData(current, previous, percentageChange(current, previous)),
                        edges,
                        (from, to) -> dossierRepository.countCreatedBetween(orgId, from, to)));
        return trends;
    }

    /**
     * Bornes des {@link #POINTS} tranches de la courbe : la période, ou sept jours au moins (une
     * courbe d'aujourd'hui seul n'aurait qu'un point utile), découpée en parts égales jusqu'à
     * maintenant.
     */
    static List<LocalDateTime> edges(String period, LocalDateTime now) {
        Duration window =
                lengthOf(period).compareTo(Duration.ofDays(7)) < 0
                        ? Duration.ofDays(7)
                        : lengthOf(period);
        Duration step = window.dividedBy(POINTS);
        List<LocalDateTime> edges = new java.util.ArrayList<>(POINTS + 1);
        for (int i = POINTS; i >= 0; i--) {
            edges.add(now.minus(step.multipliedBy(i)));
        }
        return edges;
    }

    private static TrendData withSeries(
            TrendData data,
            List<LocalDateTime> edges,
            java.util.function.BiFunction<LocalDateTime, LocalDateTime, Long> count) {
        List<Long> series = new java.util.ArrayList<>(edges.size() - 1);
        for (int i = 0; i + 1 < edges.size(); i++) {
            series.add(nz(count.apply(edges.get(i), edges.get(i + 1))));
        }
        data.setSeries(series);
        return data;
    }

    private static long nz(Long value) {
        return value != null ? value : 0L;
    }

    /** Période inconnue ou absente : 30 derniers jours. */
    private static String normalize(String period) {
        if ("TODAY".equals(period) || "LAST_7_DAYS".equals(period)) {
            return period;
        }
        return "LAST_30_DAYS";
    }

    private static LocalDateTime startOf(String period, LocalDateTime now) {
        return switch (normalize(period)) {
            case "TODAY" -> now.toLocalDate().atStartOfDay();
            case "LAST_7_DAYS" -> now.minusDays(7);
            default -> now.minusDays(30);
        };
    }

    private static Duration lengthOf(String period) {
        return switch (normalize(period)) {
            case "TODAY" -> Duration.ofDays(1);
            case "LAST_7_DAYS" -> Duration.ofDays(7);
            default -> Duration.ofDays(30);
        };
    }

    /** Évolution en %, ou {@code null} quand la période précédente est vide (pas de « +100 % »). */
    static Double percentageChange(long current, long previous) {
        if (previous == 0) {
            return null;
        }
        return ((double) (current - previous) / previous) * 100;
    }
}
