package com.example.backend.service;

import com.example.backend.dto.*;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MessageEntity;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.learning.DossierOutcomeEntity;
import com.example.backend.learning.DossierOutcomeRepository;
import com.example.backend.repository.AnnonceAnalyticsRepository;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MessageRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportingService {

    private final DossierRepository dossierRepository;
    private final AppointmentRepository appointmentRepository;
    private final MessageRepository messageRepository;
    private final AnnonceAnalyticsRepository annonceAnalyticsRepository;
    private final DossierOutcomeRepository outcomeRepository;

    public ReportingService(
            DossierRepository dossierRepository,
            AppointmentRepository appointmentRepository,
            MessageRepository messageRepository,
            AnnonceAnalyticsRepository annonceAnalyticsRepository,
            DossierOutcomeRepository outcomeRepository) {
        this.dossierRepository = dossierRepository;
        this.appointmentRepository = appointmentRepository;
        this.messageRepository = messageRepository;
        this.annonceAnalyticsRepository = annonceAnalyticsRepository;
        this.outcomeRepository = outcomeRepository;
    }

    @Transactional(readOnly = true)
    public KpiReportResponse generateKpiReport(LocalDateTime from, LocalDateTime to, String orgId) {
        KpiReportResponse response = new KpiReportResponse();

        response.setConversionRateBySource(calculateConversionRateBySource(from, to, orgId));
        response.setAverageResponseTimeHours(calculateAverageResponseTime(from, to, orgId));
        response.setAppointmentShowRate(calculateAppointmentShowRate(from, to, orgId));
        response.setPipelineVelocityDays(calculatePipelineVelocity(from, to, orgId));
        response.setDossierCreationTimeSeries(calculateDossierCreationTimeSeries(from, to, orgId));
        response.setConversionTimeSeries(calculateConversionTimeSeries(from, to, orgId));

        return response;
    }

    @Cacheable(
            value = "pipelineSummary",
            key = "#orgId",
            condition = "!T(com.example.backend.security.DossierScope).isRestricted()")
    @Transactional(readOnly = true)
    public PipelineSummaryResponse generatePipelineSummary(String orgId) {
        PipelineSummaryResponse response = new PipelineSummaryResponse();

        List<Dossier> allDossiers = dossierRepository.findAll();
        long totalDossiers = allDossiers.size();

        Map<DossierStatus, Long> statusCounts =
                allDossiers.stream()
                        .collect(Collectors.groupingBy(Dossier::getStatus, Collectors.counting()));

        List<PipelineStageMetricsDto> stageMetrics = new ArrayList<>();
        for (DossierStatus status : DossierStatus.values()) {
            Long count = statusCounts.getOrDefault(status, 0L);
            Double percentage = totalDossiers > 0 ? (count * 100.0 / totalDossiers) : 0.0;
            stageMetrics.add(new PipelineStageMetricsDto(status.name(), count, percentage));
        }

        response.setStageMetrics(stageMetrics);
        response.setTotalDossiers(totalDossiers);

        long wonCount = statusCounts.getOrDefault(DossierStatus.WON, 0L);
        Double overallConversionRate = totalDossiers > 0 ? (wonCount * 100.0 / totalDossiers) : 0.0;
        response.setOverallConversionRate(overallConversionRate);

        return response;
    }

    @Cacheable(
            value = "funnelAnalysis",
            key = "#orgId + '_' + #from + '_' + #to",
            condition = "!T(com.example.backend.security.DossierScope).isRestricted()")
    @Transactional(readOnly = true)
    public FunnelAnalysisResponse generateFunnelAnalysis(
            LocalDateTime from, LocalDateTime to, String orgId) {
        FunnelAnalysisResponse response = new FunnelAnalysisResponse();

        response.setConversionRateBySource(calculateConversionRateBySource(from, to, orgId));

        FunnelAnalysisResponse.FunnelStageMetrics funnelMetrics =
                calculateFunnelStageMetrics(from, to, orgId);
        response.setOverallFunnelMetrics(funnelMetrics);

        return response;
    }

    @Cacheable(
            value = "conversionFunnelBySource",
            key = "#orgId + '_' + #from + '_' + #to",
            condition = "!T(com.example.backend.security.DossierScope).isRestricted()")
    @Transactional(readOnly = true)
    public Map<String, FunnelAnalysisResponse.FunnelStageMetrics> generateConversionFunnelBySource(
            LocalDateTime from, LocalDateTime to, String orgId) {

        Specification<Dossier> spec = buildDateRangeSpec(from, to);
        List<Dossier> dossiers = dossierRepository.findAll(spec);

        Map<String, List<Dossier>> dossiersBySource =
                dossiers.stream()
                        .collect(
                                Collectors.groupingBy(
                                        d ->
                                                d.getSource() != null
                                                        ? d.getSource().name()
                                                        : "UNKNOWN"));

        Map<String, FunnelAnalysisResponse.FunnelStageMetrics> funnelBySource = new HashMap<>();

        for (Map.Entry<String, List<Dossier>> entry : dossiersBySource.entrySet()) {
            String source = entry.getKey();
            List<Dossier> sourceDossiers = entry.getValue();

            FunnelAnalysisResponse.FunnelStageMetrics metrics =
                    calculateFunnelMetricsForDossiers(sourceDossiers);
            funnelBySource.put(source, metrics);
        }

        return funnelBySource;
    }

    @Cacheable(
            value = "conversionFunnelByPeriod",
            key = "#orgId + '_' + #from + '_' + #to + '_' + #periodType",
            condition = "!T(com.example.backend.security.DossierScope).isRestricted()")
    @Transactional(readOnly = true)
    public Map<String, FunnelAnalysisResponse.FunnelStageMetrics>
            generateConversionFunnelByTimePeriod(
                    LocalDateTime from, LocalDateTime to, String orgId, String periodType) {

        Specification<Dossier> spec = buildDateRangeSpec(from, to);
        List<Dossier> dossiers = dossierRepository.findAll(spec);

        Map<String, List<Dossier>> dossiersByPeriod = new HashMap<>();

        for (Dossier dossier : dossiers) {
            String periodKey = getPeriodKey(dossier.getCreatedAt(), periodType);
            dossiersByPeriod.computeIfAbsent(periodKey, k -> new ArrayList<>()).add(dossier);
        }

        Map<String, FunnelAnalysisResponse.FunnelStageMetrics> funnelByPeriod = new HashMap<>();

        for (Map.Entry<String, List<Dossier>> entry : dossiersByPeriod.entrySet()) {
            String period = entry.getKey();
            List<Dossier> periodDossiers = entry.getValue();

            FunnelAnalysisResponse.FunnelStageMetrics metrics =
                    calculateFunnelMetricsForDossiers(periodDossiers);
            funnelByPeriod.put(period, metrics);
        }

        return funnelByPeriod;
    }

    @Cacheable(
            value = "agentPerformance",
            key = "#orgId + '_' + #from + '_' + #to",
            condition = "!T(com.example.backend.security.DossierScope).isRestricted()")
    @Transactional(readOnly = true)
    public AgentPerformanceResponse generateAgentPerformance(
            LocalDateTime from, LocalDateTime to, String orgId) {
        AgentPerformanceResponse response = new AgentPerformanceResponse();

        Specification<Dossier> spec = buildDateRangeSpec(from, to);
        List<Dossier> dossiers = dossierRepository.findAll(spec);

        // Agent en charge du dossier ; les dossiers sans agent forment une ligne à part (clé vide).
        Map<String, List<Dossier>> dossiersByAgent =
                dossiers.stream()
                        .collect(
                                Collectors.groupingBy(
                                        d ->
                                                d.getAssignedTo() == null
                                                                || d.getAssignedTo().isBlank()
                                                        ? ""
                                                        : d.getAssignedTo()));

        List<AgentPerformanceResponse.AgentMetrics> agentMetrics = new ArrayList<>();
        dossiersByAgent.forEach(
                (agentId, agentDossiers) ->
                        agentMetrics.add(
                                agentMetrics(agentId.isEmpty() ? null : agentId, agentDossiers)));
        agentMetrics.sort(
                Comparator.comparing(
                                (AgentPerformanceResponse.AgentMetrics m) -> m.getAgentId() == null)
                        .thenComparing(
                                AgentPerformanceResponse.AgentMetrics::getDossiersAssigned,
                                Comparator.reverseOrder()));

        response.setAgentMetrics(agentMetrics);

        AgentPerformanceResponse.AggregateMetrics aggregateMetrics =
                calculateAggregateMetrics(agentMetrics);
        response.setAggregateMetrics(aggregateMetrics);

        return response;
    }

    @Cacheable(
            value = "agentMetricsDetailed",
            key = "#agentId + '_' + #from + '_' + #to + '_' + #orgId",
            condition = "!T(com.example.backend.security.DossierScope).isRestricted()")
    @Transactional(readOnly = true)
    public AgentPerformanceResponse.AgentMetrics generateDetailedAgentMetrics(
            String agentId, LocalDateTime from, LocalDateTime to, String orgId) {

        Specification<Dossier> spec =
                (root, query, cb) -> {
                    List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();

                    if (from != null) {
                        predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
                    }
                    if (to != null) {
                        predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
                    }
                    predicates.add(cb.equal(root.get("assignedTo"), agentId));

                    return cb.and(
                            predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
                };

        List<Dossier> agentDossiers = dossierRepository.findAll(spec);

        return agentMetrics(agentId, agentDossiers);
    }

    private AgentPerformanceResponse.AgentMetrics agentMetrics(
            String agentId, List<Dossier> dossiers) {
        AgentPerformanceResponse.AgentMetrics metrics =
                new AgentPerformanceResponse.AgentMetrics(
                        agentId,
                        averageFirstResponseHours(dossiers),
                        countAgentMessagesSent(dossiers),
                        countAgentAppointmentsScheduled(dossiers),
                        (long) dossiers.size(),
                        dossiers.stream().filter(d -> d.getStatus() == DossierStatus.WON).count());
        if (agentId != null) {
            metrics.setAgentName(
                    dossiers.stream()
                            .map(Dossier::getAssignedToName)
                            .filter(n -> n != null && !n.isBlank())
                            .findFirst()
                            .orElse(agentId));
        }
        return metrics;
    }

    @Cacheable(
            value = "revenueForecast",
            key = "#orgId",
            condition = "!T(com.example.backend.security.DossierScope).isRestricted()")
    @Transactional(readOnly = true)
    public RevenueForecastResponse generateRevenueForecast(String orgId) {
        RevenueForecastResponse response = new RevenueForecastResponse();

        BigDecimal totalPipelineValue = annonceAnalyticsRepository.getTotalPipelineValue(orgId);
        response.setTotalPipelineValue(
                totalPipelineValue != null ? totalPipelineValue : BigDecimal.ZERO);

        Long activeOpportunities = annonceAnalyticsRepository.getActiveOpportunitiesCount(orgId);
        response.setTotalOpportunities(
                activeOpportunities != null ? activeOpportunities.intValue() : 0);

        LocalDateTime sixMonthsAgo = LocalDateTime.now().minusMonths(6);
        List<Object[]> conversionData =
                annonceAnalyticsRepository.getConversionRatesBySource(orgId, sixMonthsAgo);

        Map<String, Double> conversionRatesBySource = new HashMap<>();
        double totalWon = 0;
        double totalDossiers = 0;

        for (Object[] row : conversionData) {
            String source = row[0] != null ? row[0].toString() : "UNKNOWN";
            Long total = ((Number) row[1]).longValue();
            Long won = ((Number) row[2]).longValue();
            double rate = total > 0 ? (won * 100.0 / total) : 0.0;
            conversionRatesBySource.put(source, rate);
            totalWon += won;
            totalDossiers += total;
        }

        double avgConversionRate = totalDossiers > 0 ? (totalWon * 100.0 / totalDossiers) : 0.0;
        response.setAverageConversionRate(avgConversionRate);

        List<Object[]> pipelineData = annonceAnalyticsRepository.getPipelineMetricsByStage(orgId);
        List<RevenueForecastResponse.PipelineStageValue> pipelineByStage = new ArrayList<>();

        BigDecimal totalWeightedValue = BigDecimal.ZERO;

        for (Object[] row : pipelineData) {
            String status = row[0].toString();
            Long count = ((Number) row[1]).longValue();
            BigDecimal totalValue = (BigDecimal) row[2];

            Double weight = getStageWeight(status);
            RevenueForecastResponse.PipelineStageValue stageValue =
                    new RevenueForecastResponse.PipelineStageValue(
                            status, count, totalValue, weight);
            pipelineByStage.add(stageValue);
            totalWeightedValue = totalWeightedValue.add(stageValue.getWeightedValue());
        }

        response.setPipelineByStage(pipelineByStage);

        List<Object[]> sourceData = annonceAnalyticsRepository.getPipelineValueBySource(orgId);
        List<RevenueForecastResponse.SourceForecast> forecastBySource = new ArrayList<>();

        for (Object[] row : sourceData) {
            String source = row[0] != null ? row[0].toString() : "UNKNOWN";
            BigDecimal totalValue = (BigDecimal) row[1];
            Long count = ((Number) row[2]).longValue();

            Double historicalRate = conversionRatesBySource.getOrDefault(source, avgConversionRate);

            forecastBySource.add(
                    new RevenueForecastResponse.SourceForecast(
                            source, count, totalValue, historicalRate));
        }

        response.setForecastBySource(forecastBySource);

        response.setForecastedRevenue(totalWeightedValue.setScale(2, RoundingMode.HALF_UP));

        return response;
    }

    @Cacheable(
            value = "revenueProjections",
            key = "#orgId",
            condition = "!T(com.example.backend.security.DossierScope).isRestricted()")
    @Transactional(readOnly = true)
    public RevenueForecastResponse generateRevenueForecastWithProjections(String orgId) {
        RevenueForecastResponse response = generateRevenueForecast(orgId);

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime threeMonthsAgo = now.minusMonths(3);

        List<Object[]> historicalWonDeals =
                annonceAnalyticsRepository.getConversionRatesBySource(orgId, threeMonthsAgo);

        double avgConversionRate = response.getAverageConversionRate();
        BigDecimal avgPipelineValue = response.getTotalPipelineValue();
        int totalOpportunities = response.getTotalOpportunities();

        response.setProjection30Days(
                calculateRevenueProjection(
                        30, avgConversionRate, avgPipelineValue, totalOpportunities));
        response.setProjection60Days(
                calculateRevenueProjection(
                        60, avgConversionRate, avgPipelineValue, totalOpportunities));
        response.setProjection90Days(
                calculateRevenueProjection(
                        90, avgConversionRate, avgPipelineValue, totalOpportunities));

        return response;
    }

    private RevenueForecastResponse.RevenueForecastProjection calculateRevenueProjection(
            int days,
            double avgConversionRate,
            BigDecimal totalPipelineValue,
            int totalOpportunities) {

        double timeFactor = days / 90.0;
        double adjustedConversionRate = avgConversionRate * timeFactor;

        BigDecimal estimatedRevenue =
                totalPipelineValue
                        .multiply(BigDecimal.valueOf(adjustedConversionRate / 100.0))
                        .setScale(2, RoundingMode.HALF_UP);

        BigDecimal conservativeRevenue =
                estimatedRevenue
                        .multiply(BigDecimal.valueOf(0.7))
                        .setScale(2, RoundingMode.HALF_UP);

        BigDecimal optimisticRevenue =
                estimatedRevenue
                        .multiply(BigDecimal.valueOf(1.3))
                        .setScale(2, RoundingMode.HALF_UP);

        int expectedDeals = (int) Math.round(totalOpportunities * adjustedConversionRate / 100.0);

        return new RevenueForecastResponse.RevenueForecastProjection(
                days, estimatedRevenue, conservativeRevenue, optimisticRevenue, expectedDeals);
    }

    private FunnelAnalysisResponse.FunnelStageMetrics calculateFunnelMetricsForDossiers(
            List<Dossier> dossiers) {
        Map<DossierStatus, Long> statusCounts =
                dossiers.stream()
                        .collect(Collectors.groupingBy(Dossier::getStatus, Collectors.counting()));

        FunnelAnalysisResponse.FunnelStageMetrics metrics =
                new FunnelAnalysisResponse.FunnelStageMetrics();

        Long newCount = statusCounts.getOrDefault(DossierStatus.NEW, 0L);
        Long qualifyingCount = statusCounts.getOrDefault(DossierStatus.QUALIFYING, 0L);
        Long qualifiedCount = statusCounts.getOrDefault(DossierStatus.QUALIFIED, 0L);
        Long appointmentCount = statusCounts.getOrDefault(DossierStatus.APPOINTMENT, 0L);
        Long wonCount = statusCounts.getOrDefault(DossierStatus.WON, 0L);
        Long lostCount = statusCounts.getOrDefault(DossierStatus.LOST, 0L);

        metrics.setNewCount(newCount);
        metrics.setQualifyingCount(qualifyingCount);
        metrics.setQualifiedCount(qualifiedCount);
        metrics.setAppointmentCount(appointmentCount);
        metrics.setWonCount(wonCount);
        metrics.setLostCount(lostCount);

        metrics.setNewToQualifyingRate(newCount > 0 ? (qualifyingCount * 100.0 / newCount) : 0.0);
        metrics.setQualifyingToQualifiedRate(
                qualifyingCount > 0 ? (qualifiedCount * 100.0 / qualifyingCount) : 0.0);
        metrics.setQualifiedToAppointmentRate(
                qualifiedCount > 0 ? (appointmentCount * 100.0 / qualifiedCount) : 0.0);
        metrics.setAppointmentToWonRate(
                appointmentCount > 0 ? (wonCount * 100.0 / appointmentCount) : 0.0);

        Long totalDossiers = (long) dossiers.size();
        metrics.setOverallConversionRate(
                totalDossiers > 0 ? (wonCount * 100.0 / totalDossiers) : 0.0);

        return metrics;
    }

    private String getPeriodKey(LocalDateTime dateTime, String periodType) {
        switch (periodType.toUpperCase()) {
            case "DAILY":
                return dateTime.toLocalDate().toString();
            case "WEEKLY":
                return dateTime.toLocalDate().getYear()
                        + "-W"
                        + ((dateTime.getDayOfYear() - 1) / 7 + 1);
            case "MONTHLY":
                return YearMonth.from(dateTime).toString();
            case "QUARTERLY":
                int quarter = (dateTime.getMonthValue() - 1) / 3 + 1;
                return dateTime.getYear() + "-Q" + quarter;
            case "YEARLY":
                return String.valueOf(dateTime.getYear());
            default:
                return dateTime.toLocalDate().toString();
        }
    }

    private FunnelAnalysisResponse.FunnelStageMetrics calculateFunnelStageMetrics(
            LocalDateTime from, LocalDateTime to, String orgId) {
        Specification<Dossier> spec = buildDateRangeSpec(from, to);
        List<Dossier> dossiers = dossierRepository.findAll(spec);
        return calculateFunnelMetricsForDossiers(dossiers);
    }

    /**
     * Délai moyen, en heures, entre l'arrivée d'un dossier et le premier message envoyé ; {@code
     * null} si aucun dossier n'a reçu de message (un « 0 h » ferait croire à une réponse
     * immédiate).
     */
    private Double averageFirstResponseHours(List<Dossier> dossiers) {
        if (dossiers.isEmpty()) {
            return null;
        }
        Map<Long, LocalDateTime> createdAt =
                dossiers.stream().collect(Collectors.toMap(Dossier::getId, Dossier::getCreatedAt));
        OptionalDouble average =
                messageRepository.findFirstOutbound(createdAt.keySet()).stream()
                        .filter(r -> ((LocalDateTime) r[1]).isAfter(createdAt.get((Long) r[0])))
                        .mapToDouble(
                                r ->
                                        Duration.between(
                                                                createdAt.get((Long) r[0]),
                                                                (LocalDateTime) r[1])
                                                        .toMinutes()
                                                / 60.0)
                        .average();
        return average.isPresent() ? average.getAsDouble() : null;
    }

    private Long countAgentMessagesSent(List<Dossier> dossiers) {
        List<Long> dossierIds = dossiers.stream().map(Dossier::getId).collect(Collectors.toList());

        if (dossierIds.isEmpty()) {
            return 0L;
        }

        Specification<MessageEntity> spec =
                (root, query, cb) -> {
                    return cb.and(
                            root.get("dossier").get("id").in(dossierIds),
                            cb.equal(root.get("direction"), MessageDirection.OUTBOUND));
                };

        return messageRepository.count(spec);
    }

    private Long countAgentAppointmentsScheduled(List<Dossier> dossiers) {
        List<Long> dossierIds = dossiers.stream().map(Dossier::getId).collect(Collectors.toList());

        if (dossierIds.isEmpty()) {
            return 0L;
        }

        Specification<AppointmentEntity> spec =
                (root, query, cb) -> {
                    return root.get("dossier").get("id").in(dossierIds);
                };

        return appointmentRepository.count(spec);
    }

    private AgentPerformanceResponse.AggregateMetrics calculateAggregateMetrics(
            List<AgentPerformanceResponse.AgentMetrics> agentMetrics) {

        AgentPerformanceResponse.AggregateMetrics aggregate =
                new AgentPerformanceResponse.AggregateMetrics();

        if (agentMetrics.isEmpty()) {
            aggregate.setAverageResponseTimeHours(null);
            aggregate.setTotalMessagesSent(0L);
            aggregate.setTotalAppointmentsScheduled(0L);
            aggregate.setTotalDossiersAssigned(0L);
            aggregate.setTotalDossiersWon(0L);
            aggregate.setOverallWinRate(0.0);
            return aggregate;
        }

        OptionalDouble avgResponseTime =
                agentMetrics.stream()
                        .map(AgentPerformanceResponse.AgentMetrics::getAverageResponseTimeHours)
                        .filter(Objects::nonNull)
                        .mapToDouble(Double::doubleValue)
                        .average();

        Long totalMessages =
                agentMetrics.stream()
                        .mapToLong(AgentPerformanceResponse.AgentMetrics::getMessagesSent)
                        .sum();

        Long totalAppointments =
                agentMetrics.stream()
                        .mapToLong(AgentPerformanceResponse.AgentMetrics::getAppointmentsScheduled)
                        .sum();

        Long totalAssigned =
                agentMetrics.stream()
                        .mapToLong(AgentPerformanceResponse.AgentMetrics::getDossiersAssigned)
                        .sum();

        Long totalWon =
                agentMetrics.stream()
                        .mapToLong(AgentPerformanceResponse.AgentMetrics::getDossiersWon)
                        .sum();

        Double overallWinRate = totalAssigned > 0 ? (totalWon * 100.0 / totalAssigned) : 0.0;

        aggregate.setAverageResponseTimeHours(
                avgResponseTime.isPresent() ? avgResponseTime.getAsDouble() : null);
        aggregate.setTotalMessagesSent(totalMessages);
        aggregate.setTotalAppointmentsScheduled(totalAppointments);
        aggregate.setTotalDossiersAssigned(totalAssigned);
        aggregate.setTotalDossiersWon(totalWon);
        aggregate.setOverallWinRate(overallWinRate);

        return aggregate;
    }

    private Double getStageWeight(String status) {
        return switch (status) {
            case "NEW" -> 10.0;
            case "QUALIFYING" -> 25.0;
            case "QUALIFIED" -> 50.0;
            case "APPOINTMENT" -> 75.0;
            case "WON" -> 100.0;
            default -> 0.0;
        };
    }

    private Specification<Dossier> buildDateRangeSpec(LocalDateTime from, LocalDateTime to) {
        return (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();

            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }

            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }

    private List<ConversionRateBySourceDto> calculateConversionRateBySource(
            LocalDateTime from, LocalDateTime to, String orgId) {
        Specification<Dossier> spec = buildDateRangeSpec(from, to);

        List<Dossier> dossiers = dossierRepository.findAll(spec);

        Map<String, Map<String, Long>> sourceStats =
                dossiers.stream()
                        .collect(
                                Collectors.groupingBy(
                                        d ->
                                                d.getSource() != null
                                                        ? d.getSource().name()
                                                        : "UNKNOWN",
                                        Collectors.groupingBy(
                                                d ->
                                                        d.getStatus() == DossierStatus.WON
                                                                ? "won"
                                                                : "other",
                                                Collectors.counting())));

        List<ConversionRateBySourceDto> result = new ArrayList<>();
        for (Map.Entry<String, Map<String, Long>> entry : sourceStats.entrySet()) {
            String source = entry.getKey();
            Long wonCount = entry.getValue().getOrDefault("won", 0L);
            Long otherCount = entry.getValue().getOrDefault("other", 0L);
            Long totalCount = wonCount + otherCount;

            result.add(new ConversionRateBySourceDto(source, totalCount, wonCount));
        }

        return result;
    }

    private Double calculateAverageResponseTime(
            LocalDateTime from, LocalDateTime to, String orgId) {
        return averageFirstResponseHours(dossierRepository.findAll(buildDateRangeSpec(from, to)));
    }

    private Double calculateAppointmentShowRate(
            LocalDateTime from, LocalDateTime to, String orgId) {
        Specification<AppointmentEntity> spec =
                (root, query, cb) -> {
                    List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();

                    if (from != null) {
                        predicates.add(cb.greaterThanOrEqualTo(root.get("startTime"), from));
                    }
                    if (to != null) {
                        predicates.add(cb.lessThanOrEqualTo(root.get("startTime"), to));
                    }

                    predicates.add(
                            root.get("status")
                                    .in(AppointmentStatus.COMPLETED, AppointmentStatus.CANCELLED));

                    return cb.and(
                            predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
                };

        List<AppointmentEntity> appointments = appointmentRepository.findAll(spec);

        if (appointments.isEmpty()) {
            return null;
        }

        long completedCount =
                appointments.stream()
                        .filter(a -> a.getStatus() == AppointmentStatus.COMPLETED)
                        .count();

        return (completedCount * 100.0) / appointments.size();
    }

    private Double calculatePipelineVelocity(LocalDateTime from, LocalDateTime to, String orgId) {
        Specification<Dossier> spec =
                (root, query, cb) -> {
                    List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();

                    if (from != null) {
                        predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
                    }
                    if (to != null) {
                        predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
                    }

                    predicates.add(cb.equal(root.get("status"), DossierStatus.WON));

                    return cb.and(
                            predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
                };

        List<Dossier> wonDossiers = dossierRepository.findAll(spec);

        if (wonDossiers.isEmpty()) {
            return null;
        }

        // De l'arrivée à la clôture enregistrée : la date de modification bouge à chaque retouche.
        OptionalDouble average =
                outcomeRepository
                        .findByDossierIdIn(wonDossiers.stream().map(Dossier::getId).toList())
                        .stream()
                        .map(DossierOutcomeEntity::getDaysToClose)
                        .filter(Objects::nonNull)
                        .mapToInt(Integer::intValue)
                        .average();
        return average.isPresent() ? average.getAsDouble() : null;
    }

    private List<TimeSeriesDataPointDto> calculateDossierCreationTimeSeries(
            LocalDateTime from, LocalDateTime to, String orgId) {
        Specification<Dossier> spec = buildDateRangeSpec(from, to);

        List<Dossier> dossiers = dossierRepository.findAll(spec);

        Map<LocalDate, Long> dailyCounts =
                dossiers.stream()
                        .collect(
                                Collectors.groupingBy(
                                        d -> d.getCreatedAt().toLocalDate(),
                                        Collectors.counting()));

        return dailyCounts.entrySet().stream()
                .map(e -> new TimeSeriesDataPointDto(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(TimeSeriesDataPointDto::getDate))
                .collect(Collectors.toList());
    }

    private List<TimeSeriesDataPointDto> calculateConversionTimeSeries(
            LocalDateTime from, LocalDateTime to, String orgId) {
        Specification<Dossier> spec =
                (root, query, cb) -> {
                    List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();

                    if (from != null) {
                        predicates.add(cb.greaterThanOrEqualTo(root.get("updatedAt"), from));
                    }
                    if (to != null) {
                        predicates.add(cb.lessThanOrEqualTo(root.get("updatedAt"), to));
                    }

                    predicates.add(cb.equal(root.get("status"), DossierStatus.WON));

                    return cb.and(
                            predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
                };

        List<Dossier> wonDossiers = dossierRepository.findAll(spec);

        Map<LocalDate, Long> dailyCounts =
                wonDossiers.stream()
                        .collect(
                                Collectors.groupingBy(
                                        d -> d.getUpdatedAt().toLocalDate(),
                                        Collectors.counting()));

        return dailyCounts.entrySet().stream()
                .map(e -> new TimeSeriesDataPointDto(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(TimeSeriesDataPointDto::getDate))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> generateAnalyticsData(
            LocalDateTime from, LocalDateTime to, String orgId) {
        Map<String, Object> analyticsData = new HashMap<>();

        AgentPerformanceResponse agentPerformance = generateAgentPerformance(from, to, orgId);
        analyticsData.put("agentPerformance", agentPerformance.getAgentMetrics());

        List<Map<String, Object>> leadSources = calculateLeadSourcesData(from, to, orgId);
        analyticsData.put("leadSources", leadSources);

        List<Map<String, Object>> conversionFunnel = calculateConversionFunnelData(from, to, orgId);
        analyticsData.put("conversionFunnel", conversionFunnel);

        Map<String, String> dateRange = new HashMap<>();
        dateRange.put(
                "from",
                from != null
                        ? from.toLocalDate().toString()
                        : LocalDate.now().minusDays(30).toString());
        dateRange.put("to", to != null ? to.toLocalDate().toString() : LocalDate.now().toString());
        analyticsData.put("dateRange", dateRange);

        return analyticsData;
    }

    private List<Map<String, Object>> calculateLeadSourcesData(
            LocalDateTime from, LocalDateTime to, String orgId) {
        Specification<Dossier> spec = buildDateRangeSpec(from, to);
        List<Dossier> dossiers = dossierRepository.findAll(spec);

        Map<String, Long> sourceCounts =
                dossiers.stream()
                        .collect(
                                Collectors.groupingBy(
                                        d ->
                                                d.getLeadSource() != null
                                                        ? d.getLeadSource()
                                                        : "UNKNOWN",
                                        Collectors.counting()));

        Map<String, Long> sourceWonCounts =
                dossiers.stream()
                        .filter(d -> d.getStatus() == DossierStatus.WON)
                        .collect(
                                Collectors.groupingBy(
                                        d ->
                                                d.getLeadSource() != null
                                                        ? d.getLeadSource()
                                                        : "UNKNOWN",
                                        Collectors.counting()));

        long totalDossiers = dossiers.size();

        List<Map<String, Object>> leadSources = new ArrayList<>();
        for (Map.Entry<String, Long> entry : sourceCounts.entrySet()) {
            Map<String, Object> sourceData = new HashMap<>();
            String source = entry.getKey();
            Long count = entry.getValue();
            Long wonCount = sourceWonCounts.getOrDefault(source, 0L);

            sourceData.put("source", source);
            sourceData.put("count", count);
            sourceData.put("won", wonCount);
            sourceData.put("percentage", totalDossiers > 0 ? (count * 100.0 / totalDossiers) : 0.0);
            sourceData.put("conversionRate", count > 0 ? (wonCount * 100.0 / count) : 0.0);
            leadSources.add(sourceData);
        }

        return leadSources.stream()
                .sorted((a, b) -> Long.compare((Long) b.get("count"), (Long) a.get("count")))
                .collect(Collectors.toList());
    }

    private List<Map<String, Object>> calculateConversionFunnelData(
            LocalDateTime from, LocalDateTime to, String orgId) {
        Specification<Dossier> spec = buildDateRangeSpec(from, to);
        List<Dossier> dossiers = dossierRepository.findAll(spec);

        Map<DossierStatus, Long> statusCounts =
                dossiers.stream()
                        .collect(Collectors.groupingBy(Dossier::getStatus, Collectors.counting()));

        // Où en sont les dossiers aujourd'hui : chacun compte une seule fois, à son étape actuelle.
        List<Map<String, Object>> funnelData = new ArrayList<>();
        for (DossierStatus status : DossierStatus.values()) {
            long count = statusCounts.getOrDefault(status, 0L);
            Map<String, Object> stageData = new HashMap<>();
            stageData.put("stage", status.name());
            stageData.put("count", count);
            stageData.put("percentage", dossiers.isEmpty() ? 0.0 : count * 100.0 / dossiers.size());
            funnelData.add(stageData);
        }
        return funnelData;
    }
}
