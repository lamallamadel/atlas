package com.example.backend.service;

import com.example.backend.entity.ApiKeyEntity;
import com.example.backend.entity.ApiUsageEntity;
import com.example.backend.repository.ApiUsageRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Utilisation de l'API publique par une agence (Paramètres → Accès API) : totaux, un point par
 * jour, routes les plus appelées et détail par clé. Tout vient de {@code api_usage}, compté à
 * chaque appel par {@code ApiKeyAuthenticationFilter} ; {@code api_usage} n'a pas de filtre
 * d'agence, la lecture passe toujours par l'agence.
 */
@Service
public class ApiUsageStatsService {

    public static final Set<Integer> PERIODS = Set.of(7, 30, 90);
    static final int TOP_ROUTES = 10;

    private final ApiUsageRepository usages;
    private final ApiKeyService apiKeys;

    public ApiUsageStatsService(ApiUsageRepository usages, ApiKeyService apiKeys) {
        this.usages = usages;
        this.apiKeys = apiKeys;
    }

    /**
     * @param avgResponseMs moyenne pondérée par le nombre d'appels ; null sans appel
     */
    public record Totals(long requests, long errors, long rateLimited, Double avgResponseMs) {}

    public record Day(LocalDate date, long requests, long errors, long rateLimited) {}

    public record Route(String endpoint, long requests, long errors, Double avgResponseMs) {}

    public record Key(
            Long id,
            String name,
            String prefix,
            String tier,
            String status,
            int limitPerMinute,
            long requests,
            long errors,
            long rateLimited,
            LocalDateTime lastUsedAt) {}

    public record Stats(
            int days,
            LocalDate from,
            LocalDate to,
            Totals totals,
            List<Day> daily,
            List<Route> endpoints,
            List<Key> keys) {}

    @Transactional(readOnly = true)
    public Stats forOrg(String orgId, int days) {
        if (!PERIODS.contains(days)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Période : 7, 30 ou 90 jours.");
        }
        LocalDate to = LocalDate.now();
        LocalDate from = to.minusDays(days - 1L);
        List<ApiUsageEntity> rows = usages.findByOrgIdAndDateRange(orgId, from, to);

        Acc total = new Acc();
        Map<LocalDate, Acc> byDay = new LinkedHashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            byDay.put(d, new Acc());
        }
        Map<String, Acc> byRoute = new LinkedHashMap<>();
        Map<Long, Acc> byKey = new LinkedHashMap<>();
        for (ApiUsageEntity u : rows) {
            total.add(u);
            byDay.computeIfAbsent(u.getUsageDate(), d -> new Acc()).add(u);
            byRoute.computeIfAbsent(u.getEndpoint(), e -> new Acc()).add(u);
            if (u.getApiKeyId() != null) { // appels d'application : comptés par application
                byKey.computeIfAbsent(u.getApiKeyId(), k -> new Acc()).add(u);
            }
        }

        List<Day> daily = new ArrayList<>();
        byDay.forEach((d, a) -> daily.add(new Day(d, a.requests, a.errors, a.rateLimited)));

        List<Route> routes =
                byRoute.entrySet().stream()
                        .sorted(
                                Comparator.comparingLong(
                                                (Map.Entry<String, Acc> e) -> e.getValue().requests)
                                        .reversed()
                                        .thenComparing(Map.Entry::getKey))
                        .limit(TOP_ROUTES)
                        .map(
                                e ->
                                        new Route(
                                                e.getKey(),
                                                e.getValue().requests,
                                                e.getValue().errors,
                                                e.getValue().avg()))
                        .toList();

        List<Key> keys = new ArrayList<>();
        for (ApiKeyEntity k : apiKeys.getApiKeysByOrg(orgId)) {
            Acc a = byKey.getOrDefault(k.getId(), new Acc());
            ApiKeyEntity.ApiTier tier =
                    k.getTier() == null ? ApiKeyEntity.ApiTier.FREE : k.getTier();
            keys.add(
                    new Key(
                            k.getId(),
                            k.getName(),
                            k.getKeyPrefix(),
                            tier.name(),
                            k.getStatus() == null ? null : k.getStatus().name(),
                            com.example.backend.publicapi.ApiKeyLimits.effective(k),
                            a.requests,
                            a.errors,
                            a.rateLimited,
                            k.getLastUsedAt()));
        }
        keys.sort(Comparator.comparingLong(Key::requests).reversed().thenComparing(Key::name));

        return new Stats(
                days,
                from,
                to,
                new Totals(total.requests, total.errors, total.rateLimited, total.avg()),
                daily,
                routes,
                keys);
    }

    private static final class Acc {
        long requests;
        long errors;
        long rateLimited;
        double weightedMs;

        void add(ApiUsageEntity u) {
            long n = u.getRequestCount() == null ? 0 : u.getRequestCount();
            requests += n;
            errors += u.getErrorCount() == null ? 0 : u.getErrorCount();
            rateLimited += u.getRateLimitedCount() == null ? 0 : u.getRateLimitedCount();
            weightedMs += n * (u.getAvgResponseTimeMs() == null ? 0 : u.getAvgResponseTimeMs());
        }

        Double avg() {
            return requests == 0 ? null : Math.round(weightedMs / requests * 10) / 10.0;
        }
    }
}
