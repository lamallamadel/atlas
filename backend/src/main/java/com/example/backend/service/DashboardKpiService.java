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
 * Les requêtes passent par les filtres Hibernate : un agent limité à ses dossiers ne voit que les
 * siens.
 */
@Service
public class DashboardKpiService {

    /** Statut des dossiers « à traiter » : nouveaux, pas encore pris en charge. */
    public static final DossierStatus A_TRAITER = DossierStatus.NEW;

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
        trends.put("annoncesPubliees", new TrendData(publiees, publiees, null));

        long aTraiter = nz(dossierRepository.countByStatusInAndOrgId(List.of(A_TRAITER), orgId));
        trends.put("dossiersATraiter", new TrendData(aTraiter, aTraiter, null));

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime start = startOf(period, now);
        Duration length = lengthOf(period);
        long current = dossierRepository.countCreatedBetween(orgId, start, now);
        long previous =
                dossierRepository.countCreatedBetween(
                        orgId, start.minus(length), now.minus(length));
        trends.put(
                "nouveauxDossiers",
                new TrendData(current, previous, percentageChange(current, previous)));
        return trends;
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
